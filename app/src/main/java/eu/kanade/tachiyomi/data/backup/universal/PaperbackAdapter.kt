package eu.kanade.tachiyomi.data.backup.universal

import eu.kanade.tachiyomi.data.backup.models.Backup
import eu.kanade.tachiyomi.data.backup.models.BackupCategory
import eu.kanade.tachiyomi.data.backup.models.BackupChapter
import eu.kanade.tachiyomi.data.backup.models.BackupEntryMediaType
import eu.kanade.tachiyomi.data.backup.models.BackupManga
import eu.kanade.tachiyomi.data.backup.models.BackupSource
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import tachiyomi.domain.merge.model.ContentType

/**
 * Adapter for Paperback `.pas4` backups (ZIP container or JSON snapshot containing tabs, sourceMangas,
 * mangaInfo, and chapter progress).
 */
class PaperbackAdapter : UniversalBackupAdapter {
    override val format = BackupSourceFormat.PAPERBACK
    private val json = Json { ignoreUnknownKeys = true }

    override fun convert(
        rawBytes: ByteArray,
        fileName: String?,
        sourceResolver: BackupSourceResolver,
    ): UniversalImportPreview {
        val isZip = rawBytes.size >= 4 && rawBytes[0] == 0x50.toByte() && rawBytes[1] == 0x4B.toByte()
        val combinedRoot: JsonObject = if (isZip) {
            val entries = BackupSecurityLimits.readZipEntriesBounded(rawBytes)
            val merged = linkedMapOf<String, kotlinx.serialization.json.JsonElement>()
            entries.forEach { (name, data) ->
                if (name.lowercase().endsWith(".json")) {
                    val el = runCatching { json.parseToJsonElement(data.decodeToString()) }.getOrNull()
                    if (el is JsonObject) {
                        el.forEach { (k, v) -> merged[k] = v }
                        val keyBase = name.substringAfterLast('/').removeSuffix(".json")
                        merged[keyBase] = el
                    } else if (el is JsonArray) {
                        merged[name.substringAfterLast('/').removeSuffix(".json")] = el
                    }
                }
            }
            JsonObject(merged)
        } else {
            val isGzip = rawBytes.size >= 2 && rawBytes[0] == 0x1F.toByte() && rawBytes[1] == 0x8B.toByte()
            val payload = if (isGzip) BackupSecurityLimits.gunzipBounded(rawBytes) else rawBytes
            json.parseToJsonElement(payload.decodeToString()).jsonObject
        }

        val tabsRaw = (combinedRoot["tabs"] as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()
        val categories = tabsRaw.mapIndexedNotNull { idx, tab ->
            val name = tab["name"]?.jsonPrimitive?.contentOrNull ?: return@mapIndexedNotNull null
            BackupCategory(name = name, order = idx.toLong(), id = idx.toLong() + 1L)
        }
        val catOrderById = tabsRaw.mapIndexedNotNull { idx, tab ->
            tab["id"]?.jsonPrimitive?.contentOrNull?.let { it to idx.toLong() }
        }.toMap()

        val mangaInfosById = (combinedRoot["mangaInfo"] as? JsonArray)
            ?.mapNotNull { it as? JsonObject }
            ?.associateBy { it["id"]?.jsonPrimitive?.contentOrNull.orEmpty() }
            .orEmpty()

        val sourceMangas = (combinedRoot["sourceMangas"] as? JsonArray)
            ?.mapNotNull { it as? JsonObject }
            ?: (combinedRoot["library"] as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()

        val chaptersRaw = (combinedRoot["chapters"] as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()
        val progressRaw = (combinedRoot["chapterProgress"] as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()
        val progressByChapterId = progressRaw.associateBy {
            it["chapterId"]?.jsonPrimitive?.contentOrNull.orEmpty()
        }
        val chaptersByMangaId = chaptersRaw.groupBy {
            it["mangaId"]?.jsonPrimitive?.contentOrNull.orEmpty()
        }

        val backupSources = linkedMapOf<Long, BackupSource>()
        val dedupedEntries = linkedMapOf<Pair<Long, String>, BackupManga>()
        val mediaTypes = mutableListOf<BackupEntryMediaType>()

        for (sm in sourceMangas) {
            val rawSourceId = sm["sourceId"]?.jsonPrimitive?.contentOrNull ?: "paperback"
            val mangaKey = sm["mangaId"]?.jsonPrimitive?.contentOrNull ?: sm["id"]?.jsonPrimitive?.contentOrNull ?: continue
            val infoRef = sm["mangaInfo"]?.jsonPrimitive?.contentOrNull ?: mangaKey
            val info = mangaInfosById[infoRef] ?: sm

            val title = (info["titles"] as? JsonArray)?.firstOrNull()?.jsonPrimitive?.contentOrNull
                ?: info["title"]?.jsonPrimitive?.contentOrNull
                ?: mangaKey
            val url = sm["slug"]?.jsonPrimitive?.contentOrNull
                ?: info["url"]?.jsonPrimitive?.contentOrNull
                ?: mangaKey

            val (sourceId, sourceName) = sourceResolver.resolveSourceId(
                rawSourceKey = rawSourceId,
                rawSourceName = rawSourceId,
            )
            backupSources[sourceId] = BackupSource(name = sourceName, sourceId = sourceId)

            val mappedChapters = chaptersByMangaId[mangaKey].orEmpty().mapIndexed { idx, ch ->
                val chId = ch["id"]?.jsonPrimitive?.contentOrNull ?: "ch-$idx"
                val prog = progressByChapterId[chId]
                BackupChapter(
                    url = ch["url"]?.jsonPrimitive?.contentOrNull ?: chId,
                    name = ch["name"]?.jsonPrimitive?.contentOrNull
                        ?: ch["title"]?.jsonPrimitive?.contentOrNull
                        ?: "Chapter ${idx + 1}",
                    scanlator = ch["group"]?.jsonPrimitive?.contentOrNull,
                    read = prog?.get("completed")?.jsonPrimitive?.booleanOrNull == true ||
                        ch["read"]?.jsonPrimitive?.booleanOrNull == true,
                    lastPageRead = prog?.get("lastPage")?.jsonPrimitive?.longOrNull ?: 0L,
                    chapterNumber = ch["chapNum"]?.jsonPrimitive?.floatOrNull
                        ?: ch["chapterNumber"]?.jsonPrimitive?.floatOrNull
                        ?: (idx + 1).toFloat(),
                    sourceOrder = idx.toLong(),
                )
            }

            val catOrders = (sm["libraryTabs"] as? JsonArray)?.mapNotNull { el ->
                val tabId = el.jsonPrimitive.contentOrNull
                catOrderById[tabId]
            }.orEmpty()

            val item = BackupManga(
                source = sourceId,
                url = url,
                title = title,
                author = info["author"]?.jsonPrimitive?.contentOrNull,
                artist = info["artist"]?.jsonPrimitive?.contentOrNull,
                description = info["desc"]?.jsonPrimitive?.contentOrNull ?: info["description"]?.jsonPrimitive?.contentOrNull,
                thumbnailUrl = info["image"]?.jsonPrimitive?.contentOrNull ?: info["cover"]?.jsonPrimitive?.contentOrNull,
                chapters = mappedChapters,
                categories = catOrders,
                favorite = true,
            )
            dedupedEntries.putIfAbsent(sourceId to url, item)
            mediaTypes.add(BackupEntryMediaType(sourceId, url, ContentType.MANGA.id))
        }

        val backup = Backup(
            backupManga = dedupedEntries.values.toList(),
            backupCategories = categories,
            backupSources = backupSources.values.toList(),
            backupEntryMediaTypes = mediaTypes.distinctBy { it.source to it.url },
        )
        return TachibkDirectAdapter.buildPreview(
            detected = FormatDetectionResult(BackupSourceFormat.PAPERBACK, DetectionConfidence.HIGH, "Paperback (.pas4)", fileName),
            effective = format,
            backup = backup,
        )
    }
}
