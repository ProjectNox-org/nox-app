package eu.kanade.tachiyomi.data.backup.universal

import eu.kanade.tachiyomi.data.backup.models.Backup
import eu.kanade.tachiyomi.data.backup.models.BackupCategory
import eu.kanade.tachiyomi.data.backup.models.BackupChapter
import eu.kanade.tachiyomi.data.backup.models.BackupEntryMediaType
import eu.kanade.tachiyomi.data.backup.models.BackupHistory
import eu.kanade.tachiyomi.data.backup.models.BackupManga
import eu.kanade.tachiyomi.data.backup.models.BackupSource
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import tachiyomi.domain.merge.model.ContentType

/**
 * Adapter for Kotatsu / Usagi `.zip` or JSON backups containing `categories`, `favourites`,
 * `history`, `bookmarks`, and `manga` metadata.
 */
class KotatsuAdapter : UniversalBackupAdapter {
    override val format = BackupSourceFormat.KOTATSU
    private val json = Json { ignoreUnknownKeys = true }

    override fun convert(
        rawBytes: ByteArray,
        fileName: String?,
        sourceResolver: BackupSourceResolver,
    ): UniversalImportPreview {
        val isZip = rawBytes.size >= 4 && rawBytes[0] == 0x50.toByte() && rawBytes[1] == 0x4B.toByte()
        val sections = linkedMapOf<String, kotlinx.serialization.json.JsonElement>()
        if (isZip) {
            val entries = BackupSecurityLimits.readZipEntriesBounded(rawBytes)
            entries.forEach { (name, bytes) ->
                val base = name.substringAfterLast('/').removeSuffix(".json").lowercase()
                runCatching { json.parseToJsonElement(bytes.decodeToString()) }.getOrNull()?.let { el ->
                    sections[base] = el
                }
            }
        } else {
            val isGzip = rawBytes.size >= 2 && rawBytes[0] == 0x1F.toByte() && rawBytes[1] == 0x8B.toByte()
            val payload = if (isGzip) BackupSecurityLimits.gunzipBounded(rawBytes) else rawBytes
            val el = json.parseToJsonElement(payload.decodeToString())
            when (el) {
                is JsonObject -> el.forEach { (k, v) -> sections[k.lowercase()] = v }
                is JsonArray -> sections["favourites"] = el
                else -> throw IllegalArgumentException("Formato JSON Kotatsu inválido")
            }
        }

        val catsRaw = (sections["categories"] as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()
        val catIdToOrder = linkedMapOf<Long, Long>()
        val categories = catsRaw.mapIndexedNotNull { idx, c ->
            val title = c["title"]?.jsonPrimitive?.contentOrNull ?: c["name"]?.jsonPrimitive?.contentOrNull ?: return@mapIndexedNotNull null
            val cid = c["category_id"]?.jsonPrimitive?.longOrNull ?: c["id"]?.jsonPrimitive?.longOrNull ?: idx.toLong()
            val order = idx.toLong()
            catIdToOrder[cid] = order
            BackupCategory(name = title, order = order, id = cid)
        }

        val mangaById = (sections["manga"] as? JsonArray)?.mapNotNull { it as? JsonObject }
            ?.associateBy { it["manga_id"]?.jsonPrimitive?.longOrNull ?: it["id"]?.jsonPrimitive?.longOrNull ?: -1L }
            .orEmpty()

        val historyByMangaId = (sections["history"] as? JsonArray)?.mapNotNull { it as? JsonObject }
            ?.groupBy { it["manga_id"]?.jsonPrimitive?.longOrNull ?: -1L }
            .orEmpty()

        val bookmarksByMangaId = (sections["bookmarks"] as? JsonArray)?.mapNotNull { it as? JsonObject }
            ?.groupBy { it["manga_id"]?.jsonPrimitive?.longOrNull ?: -1L }
            .orEmpty()

        val favsRaw = (sections["favourites"] as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()
        val categoriesByMangaId = linkedMapOf<Long, MutableList<Long>>()
        val favItems = mutableListOf<JsonObject>()
        favsRaw.forEach { fav ->
            val mId = fav["manga_id"]?.jsonPrimitive?.longOrNull
            val catId = fav["category_id"]?.jsonPrimitive?.longOrNull
            if (mId != null && catId != null) {
                catIdToOrder[catId]?.let { order ->
                    categoriesByMangaId.getOrPut(mId) { mutableListOf() }.add(order)
                }
            }
            if (fav.containsKey("manga") || fav.containsKey("title") || fav.containsKey("url")) {
                favItems.add(fav)
            }
        }

        val backupSources = linkedMapOf<Long, BackupSource>()
        val dedupedEntries = linkedMapOf<Pair<Long, String>, BackupManga>()
        val mediaTypes = mutableListOf<BackupEntryMediaType>()

        val targets: List<JsonObject> = if (favItems.isNotEmpty()) favItems else mangaById.values.toList()
        for (entry in targets) {
            val mObj = (entry["manga"] as? JsonObject) ?: mangaById[entry["manga_id"]?.jsonPrimitive?.longOrNull] ?: entry
            val mId = mObj["manga_id"]?.jsonPrimitive?.longOrNull ?: mObj["id"]?.jsonPrimitive?.longOrNull ?: -1L
            val url = mObj["url"]?.jsonPrimitive?.contentOrNull ?: mObj["public_url"]?.jsonPrimitive?.contentOrNull ?: continue
            val title = mObj["title"]?.jsonPrimitive?.contentOrNull ?: url
            val sourceKey = mObj["source"]?.jsonPrimitive?.contentOrNull ?: "KOTATSU"

            val (sourceId, sourceName) = sourceResolver.resolveSourceId(
                rawSourceKey = sourceKey,
                rawSourceName = sourceKey,
            )
            backupSources[sourceId] = BackupSource(name = sourceName, sourceId = sourceId)

            val histItems = historyByMangaId[mId].orEmpty()
            val bmItems = bookmarksByMangaId[mId].orEmpty()

            val chList = mutableListOf<BackupChapter>()
            histItems.forEachIndexed { idx, h ->
                val chId = h["chapter_id"]?.jsonPrimitive?.contentOrNull ?: "hist-$idx"
                val page = h["page"]?.jsonPrimitive?.longOrNull ?: 0L
                chList.add(
                    BackupChapter(
                        url = chId,
                        name = "Chapter ${idx + 1}",
                        lastPageRead = page,
                        chapterNumber = (idx + 1).toFloat(),
                        sourceOrder = idx.toLong(),
                    ),
                )
            }
            bmItems.forEachIndexed { idx, bm ->
                val chId = bm["chapter_id"]?.jsonPrimitive?.contentOrNull ?: "bm-$idx"
                if (chList.none { it.url == chId }) {
                    chList.add(
                        BackupChapter(
                            url = chId,
                            name = "Bookmarked chapter",
                            bookmark = true,
                            lastPageRead = bm["page"]?.jsonPrimitive?.longOrNull ?: 0L,
                            sourceOrder = (chList.size + idx).toLong(),
                        ),
                    )
                }
            }

            val histMapped = histItems.mapNotNull { h ->
                val chId = h["chapter_id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                BackupHistory(
                    url = chId,
                    lastRead = h["updated_at"]?.jsonPrimitive?.longOrNull ?: h["created_at"]?.jsonPrimitive?.longOrNull ?: 0L,
                )
            }

            val catOrders = buildList {
                categoriesByMangaId[mId]?.let(::addAll)
                (entry["categories"] as? JsonArray)?.forEach { c ->
                    c.jsonPrimitive.longOrNull?.let { cid -> catIdToOrder[cid]?.let(::add) }
                }
            }.distinct()

            val candidate = BackupManga(
                source = sourceId,
                url = url,
                title = title,
                author = mObj["author"]?.jsonPrimitive?.contentOrNull,
                description = mObj["description"]?.jsonPrimitive?.contentOrNull,
                thumbnailUrl = mObj["cover_url"]?.jsonPrimitive?.contentOrNull ?: mObj["large_cover_url"]?.jsonPrimitive?.contentOrNull,
                chapters = chList,
                categories = catOrders,
                favorite = true,
                history = histMapped,
            )
            dedupedEntries.putIfAbsent(sourceId to url, candidate)
            mediaTypes.add(BackupEntryMediaType(sourceId, url, ContentType.MANGA.id))
        }

        val backup = Backup(
            backupManga = dedupedEntries.values.toList(),
            backupCategories = categories,
            backupSources = backupSources.values.toList(),
            backupEntryMediaTypes = mediaTypes.distinctBy { it.source to it.url },
        )
        return TachibkDirectAdapter.buildPreview(
            detected = FormatDetectionResult(BackupSourceFormat.KOTATSU, DetectionConfidence.HIGH, "Kotatsu / Usagi", fileName),
            effective = format,
            backup = backup,
        )
    }
}
