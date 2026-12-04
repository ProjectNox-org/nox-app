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
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import tachiyomi.domain.category.model.Category
import tachiyomi.domain.merge.model.ContentType

/**
 * Adapter for LNReader `.zip` and JSON backups, converting all entries with [ContentType.NOVEL].
 */
class LNReaderAdapter : UniversalBackupAdapter {
    override val format = BackupSourceFormat.LNREADER
    private val json = Json { ignoreUnknownKeys = true }

    override fun convert(
        rawBytes: ByteArray,
        fileName: String?,
        sourceResolver: BackupSourceResolver,
    ): UniversalImportPreview {
        val isZip = rawBytes.size >= 4 && rawBytes[0] == 0x50.toByte() && rawBytes[1] == 0x4B.toByte()
        val categoriesRaw = mutableListOf<JsonObject>()
        val novelsRaw = mutableListOf<JsonObject>()
        val chaptersRaw = mutableListOf<JsonObject>()

        if (isZip) {
            val entries = BackupSecurityLimits.readZipEntriesBounded(rawBytes)
            entries.forEach { (name, bytes) ->
                val lower = name.substringAfterLast('/').lowercase()
                if (!lower.endsWith(".json") && lower != "novels" && lower != "categories") return@forEach
                val el = runCatching { json.parseToJsonElement(bytes.decodeToString()) }.getOrNull() ?: return@forEach
                when (el) {
                    is JsonArray -> {
                        val objs = el.mapNotNull { it as? JsonObject }
                        when {
                            lower.contains("categor") -> categoriesRaw.addAll(objs)
                            lower.contains("chapter") -> chaptersRaw.addAll(objs)
                            else -> novelsRaw.addAll(objs)
                        }
                    }
                    is JsonObject -> {
                        if (el.containsKey("novels") || el.containsKey("categories") || el.containsKey("chapters")) {
                            (el["categories"] as? JsonArray)?.mapNotNullTo(categoriesRaw) { it as? JsonObject }
                            (el["novels"] as? JsonArray)?.mapNotNullTo(novelsRaw) { it as? JsonObject }
                            (el["chapters"] as? JsonArray)?.mapNotNullTo(chaptersRaw) { it as? JsonObject }
                        } else if (el.containsKey("name") && (el.containsKey("path") || el.containsKey("url") || el.containsKey("pluginId"))) {
                            novelsRaw.add(el)
                        }
                    }
                    else -> Unit
                }
            }
        } else {
            val isGzip = rawBytes.size >= 2 && rawBytes[0] == 0x1F.toByte() && rawBytes[1] == 0x8B.toByte()
            val payload = if (isGzip) BackupSecurityLimits.gunzipBounded(rawBytes) else rawBytes
            val el = json.parseToJsonElement(payload.decodeToString())
            when (el) {
                is JsonArray -> el.mapNotNullTo(novelsRaw) { it as? JsonObject }
                is JsonObject -> {
                    (el["categories"] as? JsonArray)?.mapNotNullTo(categoriesRaw) { it as? JsonObject }
                    (el["novels"] as? JsonArray)?.mapNotNullTo(novelsRaw) { it as? JsonObject }
                    (el["chapters"] as? JsonArray)?.mapNotNullTo(chaptersRaw) { it as? JsonObject }
                }
                else -> throw IllegalArgumentException("Formato JSON LNReader inválido")
            }
        }

        val catIdToOrder = linkedMapOf<Long, Long>()
        val categories = categoriesRaw.mapIndexedNotNull { idx, c ->
            val name = c["name"]?.jsonPrimitive?.contentOrNull ?: return@mapIndexedNotNull null
            val id = c["id"]?.jsonPrimitive?.longOrNull ?: idx.toLong()
            val order = idx.toLong()
            catIdToOrder[id] = order
            BackupCategory(name = name, order = order, id = id, flags = Category.MediaType.NOVEL.flag)
        }

        val chaptersByNovelId = chaptersRaw.groupBy {
            it["novelId"]?.jsonPrimitive?.longOrNull ?: -1L
        }

        val backupSources = linkedMapOf<Long, BackupSource>()
        val dedupedEntries = linkedMapOf<Pair<Long, String>, BackupManga>()
        val mediaTypes = mutableListOf<BackupEntryMediaType>()

        for (novel in novelsRaw) {
            val novelId = novel["id"]?.jsonPrimitive?.longOrNull ?: novel["novelId"]?.jsonPrimitive?.longOrNull ?: -1L
            val url = novel["path"]?.jsonPrimitive?.contentOrNull
                ?: novel["url"]?.jsonPrimitive?.contentOrNull
                ?: "novel-$novelId"
            val title = novel["name"]?.jsonPrimitive?.contentOrNull
                ?: novel["title"]?.jsonPrimitive?.contentOrNull
                ?: url
            val pluginKey = novel["pluginId"]?.jsonPrimitive?.contentOrNull
                ?: novel["source"]?.jsonPrimitive?.contentOrNull
                ?: "lnreader"

            val (sourceId, sourceName) = sourceResolver.resolveSourceId(
                rawSourceKey = pluginKey,
                rawSourceName = pluginKey,
            )
            backupSources[sourceId] = BackupSource(name = sourceName, sourceId = sourceId)

            val inlineChapters = (novel["chapters"] as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()
            val chObjs = if (inlineChapters.isNotEmpty()) inlineChapters else chaptersByNovelId[novelId].orEmpty()
            val mappedChapters = chObjs.mapIndexed { idx, ch ->
                val chUrl = ch["path"]?.jsonPrimitive?.contentOrNull
                    ?: ch["url"]?.jsonPrimitive?.contentOrNull
                    ?: "ch-$idx"
                BackupChapter(
                    url = chUrl,
                    name = ch["name"]?.jsonPrimitive?.contentOrNull ?: "Chapter ${idx + 1}",
                    read = ch["unread"]?.jsonPrimitive?.booleanOrNull == false ||
                        ch["read"]?.jsonPrimitive?.booleanOrNull == true,
                    bookmark = ch["bookmark"]?.jsonPrimitive?.booleanOrNull == true,
                    chapterNumber = ch["chapterNumber"]?.jsonPrimitive?.floatOrNull ?: (idx + 1).toFloat(),
                    sourceOrder = ch["position"]?.jsonPrimitive?.longOrNull ?: idx.toLong(),
                )
            }

            val catOrders = (novel["categoryIds"] as? JsonArray)?.mapNotNull { el ->
                el.jsonPrimitive.longOrNull?.let { catIdToOrder[it] }
            }.orEmpty()

            val genres = novel["genres"]?.let { el ->
                when (el) {
                    is JsonArray -> el.mapNotNull { it.jsonPrimitive.contentOrNull }
                    else -> el.jsonPrimitive.contentOrNull?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()
                }
            }.orEmpty()

            val candidate = BackupManga(
                source = sourceId,
                url = url,
                title = title,
                author = novel["author"]?.jsonPrimitive?.contentOrNull,
                artist = novel["artist"]?.jsonPrimitive?.contentOrNull,
                description = novel["summary"]?.jsonPrimitive?.contentOrNull ?: novel["description"]?.jsonPrimitive?.contentOrNull,
                genre = genres,
                thumbnailUrl = novel["cover"]?.jsonPrimitive?.contentOrNull,
                chapters = mappedChapters,
                categories = catOrders,
                favorite = novel["inLibrary"]?.jsonPrimitive?.booleanOrNull != false,
            )
            dedupedEntries.putIfAbsent(sourceId to url, candidate)
            mediaTypes.add(BackupEntryMediaType(sourceId, url, ContentType.NOVEL.id))
        }

        val backup = Backup(
            backupManga = dedupedEntries.values.toList(),
            backupCategories = categories,
            backupSources = backupSources.values.toList(),
            backupEntryMediaTypes = mediaTypes.distinctBy { it.source to it.url },
        )
        return TachibkDirectAdapter.buildPreview(
            detected = FormatDetectionResult(BackupSourceFormat.LNREADER, DetectionConfidence.HIGH, "LNReader", fileName),
            effective = format,
            backup = backup,
        )
    }
}
