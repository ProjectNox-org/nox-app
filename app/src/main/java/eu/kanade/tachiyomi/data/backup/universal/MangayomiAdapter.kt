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
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import tachiyomi.domain.merge.model.ContentType

/**
 * Adapter for Mangayomi `.backup` JSON / GZIP exports, mapping `itemType` (0 = Manga, 1 = Anime,
 * 2 = Novel), categories, chapters/episodes, and watch/read history cleanly.
 */
class MangayomiAdapter : UniversalBackupAdapter {
    override val format = BackupSourceFormat.MANGAYOMI
    private val json = Json { ignoreUnknownKeys = true }

    override fun convert(
        rawBytes: ByteArray,
        fileName: String?,
        sourceResolver: BackupSourceResolver,
    ): UniversalImportPreview {
        val isGzip = rawBytes.size >= 2 && rawBytes[0] == 0x1F.toByte() && rawBytes[1] == 0x8B.toByte()
        val payload = if (isGzip) BackupSecurityLimits.gunzipBounded(rawBytes) else rawBytes
        val root = json.parseToJsonElement(payload.decodeToString()).jsonObject

        val catsRaw = (root["categories"] as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()
        val catIdToOrder = linkedMapOf<Long, Long>()
        val categories = catsRaw.mapIndexedNotNull { idx, cat ->
            val name = cat["name"]?.jsonPrimitive?.contentOrNull ?: return@mapIndexedNotNull null
            val rawId = cat["id"]?.jsonPrimitive?.longOrNull ?: idx.toLong()
            val order = idx.toLong()
            catIdToOrder[rawId] = order
            BackupCategory(name = name, order = order, id = rawId)
        }

        val itemsRaw = buildList {
            (root["manga"] as? JsonArray)?.mapNotNullTo(this) { it as? JsonObject }
            (root["anime"] as? JsonArray)?.mapNotNullTo(this) { it as? JsonObject }
        }
        val chaptersByMangaId = (root["chapters"] as? JsonArray)
            ?.mapNotNull { it as? JsonObject }
            ?.groupBy { it["mangaId"]?.jsonPrimitive?.longOrNull ?: -1L }
            .orEmpty()
        val historyByMangaId = (root["history"] as? JsonArray)
            ?.mapNotNull { it as? JsonObject }
            ?.groupBy { it["mangaId"]?.jsonPrimitive?.longOrNull ?: -1L }
            .orEmpty()

        val backupSources = linkedMapOf<Long, BackupSource>()
        val dedupedEntries = linkedMapOf<Pair<Long, String>, BackupManga>()
        val mediaTypes = mutableListOf<BackupEntryMediaType>()

        for (item in itemsRaw) {
            val id = item["id"]?.jsonPrimitive?.longOrNull ?: continue
            val url = item["link"]?.jsonPrimitive?.contentOrNull ?: item["url"]?.jsonPrimitive?.contentOrNull ?: "item-$id"
            val title = item["name"]?.jsonPrimitive?.contentOrNull ?: item["title"]?.jsonPrimitive?.contentOrNull ?: url
            val sourceName = item["source"]?.jsonPrimitive?.contentOrNull ?: "Mangayomi"
            val (sourceId, resolvedName) = sourceResolver.resolveSourceId(
                rawSourceId = item["sourceId"]?.jsonPrimitive?.longOrNull,
                rawSourceKey = sourceName,
                rawSourceName = sourceName,
            )
            backupSources[sourceId] = BackupSource(name = resolvedName, sourceId = sourceId)

            val contentType = when (item["itemType"]?.jsonPrimitive?.intOrNull) {
                1 -> ContentType.ANIME
                2 -> ContentType.NOVEL
                else -> ContentType.MANGA
            }

            val chList = chaptersByMangaId[id].orEmpty().mapIndexed { idx, ch ->
                val chUrl = ch["url"]?.jsonPrimitive?.contentOrNull ?: "ch-$idx"
                BackupChapter(
                    url = chUrl,
                    name = ch["name"]?.jsonPrimitive?.contentOrNull ?: "Chapter ${idx + 1}",
                    scanlator = ch["scanlator"]?.jsonPrimitive?.contentOrNull,
                    read = ch["isRead"]?.jsonPrimitive?.booleanOrNull == true ||
                        ch["read"]?.jsonPrimitive?.booleanOrNull == true,
                    bookmark = ch["isBookmarked"]?.jsonPrimitive?.booleanOrNull == true ||
                        ch["bookmark"]?.jsonPrimitive?.booleanOrNull == true,
                    lastPageRead = ch["lastPageRead"]?.jsonPrimitive?.contentOrNull?.toLongOrNull()
                        ?: ch["lastPageRead"]?.jsonPrimitive?.longOrNull
                        ?: 0L,
                    dateUpload = ch["dateUpload"]?.jsonPrimitive?.contentOrNull?.toLongOrNull()
                        ?: ch["dateUpload"]?.jsonPrimitive?.longOrNull
                        ?: 0L,
                    chapterNumber = ch["chapterNumber"]?.jsonPrimitive?.floatOrNull ?: (idx + 1).toFloat(),
                    sourceOrder = idx.toLong(),
                )
            }

            val histList = historyByMangaId[id].orEmpty().mapNotNull { h ->
                val chId = h["chapterId"]?.jsonPrimitive?.longOrNull
                val chUrl = chaptersByMangaId[id].orEmpty()
                    .firstOrNull { it["id"]?.jsonPrimitive?.longOrNull == chId }
                    ?.get("url")?.jsonPrimitive?.contentOrNull
                    ?: h["url"]?.jsonPrimitive?.contentOrNull
                    ?: return@mapNotNull null
                val dateMs = h["date"]?.jsonPrimitive?.contentOrNull?.toLongOrNull()
                    ?: h["date"]?.jsonPrimitive?.longOrNull
                    ?: 0L
                BackupHistory(url = chUrl, lastRead = dateMs)
            }

            val catOrders = (item["categories"] as? JsonArray)?.mapNotNull { el ->
                el.jsonPrimitive.longOrNull?.let { catIdToOrder[it] }
            }.orEmpty()

            val candidate = BackupManga(
                source = sourceId,
                url = url,
                title = title,
                author = item["author"]?.jsonPrimitive?.contentOrNull,
                artist = item["artist"]?.jsonPrimitive?.contentOrNull,
                description = item["description"]?.jsonPrimitive?.contentOrNull,
                genre = (item["genre"] as? JsonArray)?.mapNotNull { it.jsonPrimitive.contentOrNull }.orEmpty(),
                status = item["status"]?.jsonPrimitive?.intOrNull ?: 0,
                thumbnailUrl = item["imageUrl"]?.jsonPrimitive?.contentOrNull,
                dateAdded = item["dateAdded"]?.jsonPrimitive?.longOrNull ?: 0L,
                chapters = chList,
                categories = catOrders,
                favorite = item["favorite"]?.jsonPrimitive?.booleanOrNull != false,
                history = histList,
            )
            dedupedEntries.putIfAbsent(sourceId to url, candidate)
            mediaTypes.add(BackupEntryMediaType(sourceId, url, contentType.id))
        }

        val backup = Backup(
            backupManga = dedupedEntries.values.toList(),
            backupCategories = categories,
            backupSources = backupSources.values.toList(),
            backupEntryMediaTypes = mediaTypes.distinctBy { it.source to it.url },
        )
        return TachibkDirectAdapter.buildPreview(
            detected = FormatDetectionResult(BackupSourceFormat.MANGAYOMI, DetectionConfidence.HIGH, "Mangayomi (.backup)", fileName),
            effective = format,
            backup = backup,
        )
    }
}
