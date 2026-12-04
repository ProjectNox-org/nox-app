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
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import tachiyomi.domain.merge.model.ContentType

/**
 * Adapter for Aidoku `.aib` backups (JSON or Apple `bplist00`/XML plist).
 */
class AidokuAdapter : UniversalBackupAdapter {
    override val format = BackupSourceFormat.AIDOKU
    private val json = Json { ignoreUnknownKeys = true }

    override fun convert(
        rawBytes: ByteArray,
        fileName: String?,
        sourceResolver: BackupSourceResolver,
    ): UniversalImportPreview {
        val isGzip = rawBytes.size >= 2 && rawBytes[0] == 0x1F.toByte() && rawBytes[1] == 0x8B.toByte()
        val payload = if (isGzip) BackupSecurityLimits.gunzipBounded(rawBytes) else rawBytes

        val rootMap: Map<String, Any?> = when {
            BinaryPlistParser.isBinaryPlist(payload) || BinaryPlistParser.isXmlPlist(payload) -> {
                @Suppress("UNCHECKED_CAST")
                (BinaryPlistParser.parse(payload) as? Map<String, Any?>)
                    ?: throw IllegalArgumentException("Plist Aidoku inválido: raiz não é dicionário")
            }
            else -> jsonObjectToMap(json.parseToJsonElement(payload.decodeToString()) as? JsonObject
                ?: throw IllegalArgumentException("JSON Aidoku inválido"))
        }

        val warnings = mutableListOf<String>()
        val rawCategories = asListOfMaps(rootMap["categories"])
        val backupCategories = rawCategories.mapIndexedNotNull { idx, c ->
            val name = str(c["title"]) ?: str(c["name"]) ?: str(c)
            name?.takeIf { it.isNotBlank() }?.let { BackupCategory(name = it, order = idx.toLong(), id = idx.toLong() + 1L) }
        }

        // If categories are simple string arrays in Aidoku (`categories: ["Reading", "Favs"]`)
        val strCategories = (rootMap["categories"] as? List<*>)?.mapNotNull { it as? String }?.filter { it.isNotBlank() }.orEmpty()
        val resolvedCategories = if (backupCategories.isEmpty() && strCategories.isNotEmpty()) {
            strCategories.mapIndexed { idx, name -> BackupCategory(name = name, order = idx.toLong(), id = idx.toLong() + 1L) }
        } else {
            backupCategories
        }
        val finalCatOrderByName = resolvedCategories.associate { it.name.lowercase() to it.order }

        val chaptersRaw = asListOfMaps(rootMap["chapters"])
        val historyRaw = asListOfMaps(rootMap["history"])
        val libraryRaw = asListOfMaps(rootMap["library"]).ifEmpty { asListOfMaps(rootMap["manga"]) }
        val mangaDetailsByKey = asListOfMaps(rootMap["manga"]).associateBy {
            "${str(it["sourceId"]) ?: ""}:${str(it["id"]) ?: str(it["mangaId"]) ?: ""}"
        }

        val chaptersByMangaKey = chaptersRaw.groupBy {
            "${str(it["sourceId"]) ?: ""}:${str(it["mangaId"]) ?: ""}"
        }
        val historyByMangaKey = historyRaw.groupBy {
            "${str(it["sourceId"]) ?: ""}:${str(it["mangaId"]) ?: ""}"
        }

        val backupSources = linkedMapOf<Long, BackupSource>()
        val dedupedEntries = linkedMapOf<Pair<Long, String>, BackupManga>()
        val mediaTypes = mutableListOf<BackupEntryMediaType>()

        for (entry in libraryRaw) {
            val rawSourceKey = str(entry["sourceId"]) ?: str(entry["source"]) ?: "aidoku"
            val mangaId = str(entry["mangaId"]) ?: str(entry["id"]) ?: str(entry["key"]) ?: continue
            val detail = mangaDetailsByKey["$rawSourceKey:$mangaId"] ?: entry

            val title = str(detail["title"]) ?: str(entry["title"]) ?: mangaId
            val (sourceId, sourceName) = sourceResolver.resolveSourceId(
                rawSourceKey = rawSourceKey,
                rawSourceName = rawSourceKey,
            )
            backupSources[sourceId] = BackupSource(name = sourceName, sourceId = sourceId)

            val mangaKey = "$rawSourceKey:$mangaId"
            val histList = historyByMangaKey[mangaKey].orEmpty()
            val histByChapterId = histList.associateBy { str(it["chapterId"]) ?: "" }

            val mappedChapters = chaptersByMangaKey[mangaKey].orEmpty().mapIndexed { idx, ch ->
                val chId = str(ch["id"]) ?: str(ch["chapterId"]) ?: "ch-$idx"
                val h = histByChapterId[chId]
                val completed = bool(h?.get("completed")) == true || bool(ch["read"]) == true
                val progress = long(h?.get("progress")) ?: long(ch["progress"]) ?: 0L
                val dateUpload = normalizeMillis(doubleOrLong(ch["dateUploaded"]) ?: doubleOrLong(ch["dateUpload"]) ?: 0L)
                BackupChapter(
                    url = str(ch["url"]) ?: chId,
                    name = str(ch["title"]) ?: str(ch["name"]) ?: "Chapter ${idx + 1}",
                    scanlator = str(ch["scanlator"]),
                    read = completed,
                    lastPageRead = progress,
                    dateUpload = dateUpload,
                    chapterNumber = float(ch["chapter"]) ?: float(ch["chapterNum"]) ?: (idx + 1).toFloat(),
                    sourceOrder = long(ch["sourceOrder"]) ?: idx.toLong(),
                )
            }

            val mappedHistory = histList.mapNotNull { h ->
                val chId = str(h["chapterId"]) ?: return@mapNotNull null
                val ts = normalizeMillis(doubleOrLong(h["dateRead"]) ?: doubleOrLong(h["lastRead"]) ?: 0L)
                BackupHistory(url = chId, lastRead = ts)
            }

            val catOrders = ((entry["categories"] as? List<*>) ?: emptyList<Any?>()).mapNotNull { item ->
                when (item) {
                    is Number -> item.toLong()
                    is String -> finalCatOrderByName[item.lowercase()]
                    else -> null
                }
            }

            val url = str(detail["url"]) ?: mangaId
            val existing = dedupedEntries[sourceId to url]
            val candidate = BackupManga(
                source = sourceId,
                url = url,
                title = title,
                author = str(detail["author"]),
                artist = str(detail["artist"]),
                description = str(detail["desc"]) ?: str(detail["description"]),
                genre = ((detail["tags"] as? List<*>) ?: (detail["genres"] as? List<*>) ?: emptyList<Any?>()).mapNotNull { it?.toString() },
                status = (long(detail["status"]) ?: 0L).toInt(),
                thumbnailUrl = str(detail["cover"]) ?: str(detail["thumbnailUrl"]),
                dateAdded = normalizeMillis(doubleOrLong(entry["dateAdded"]) ?: 0L),
                chapters = mappedChapters,
                categories = catOrders,
                favorite = true,
                history = mappedHistory,
            )
            if (existing == null || candidate.chapters.size > existing.chapters.size) {
                dedupedEntries[sourceId to url] = candidate
            }
            mediaTypes.add(BackupEntryMediaType(sourceId, url, ContentType.MANGA.id))
        }

        if (dedupedEntries.isEmpty()) {
            warnings.add("Nenhuma obra encontrada no arquivo Aidoku.")
        }

        val backup = Backup(
            backupManga = dedupedEntries.values.toList(),
            backupCategories = resolvedCategories,
            backupSources = backupSources.values.toList(),
            backupEntryMediaTypes = mediaTypes.distinctBy { it.source to it.url },
        )
        return TachibkDirectAdapter.buildPreview(
            detected = FormatDetectionResult(BackupSourceFormat.AIDOKU, DetectionConfidence.HIGH, "Aidoku (.aib)", fileName),
            effective = format,
            backup = backup,
            warnings = warnings,
        )
    }

    private fun jsonObjectToMap(obj: JsonObject): Map<String, Any?> {
        return obj.mapValues { (_, v) -> jsonElementToAny(v) }
    }

    private fun jsonElementToAny(el: JsonElement): Any? = when (el) {
        is JsonObject -> jsonObjectToMap(el)
        is JsonArray -> el.map(::jsonElementToAny)
        else -> {
            val p = el.jsonPrimitive
            p.booleanOrNull ?: p.longOrNull ?: p.floatOrNull ?: p.contentOrNull
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun asListOfMaps(v: Any?): List<Map<String, Any?>> =
        (v as? List<*>)?.mapNotNull { it as? Map<String, Any?> }.orEmpty()

    private fun str(v: Any?): String? = (v as? String)?.takeIf { it.isNotEmpty() }
    private fun bool(v: Any?): Boolean? = v as? Boolean
    private fun long(v: Any?): Long? = (v as? Number)?.toLong()
    private fun float(v: Any?): Float? = (v as? Number)?.toFloat()
    private fun doubleOrLong(v: Any?): Long? = (v as? Number)?.toLong()
    private fun normalizeMillis(raw: Long): Long = if (raw in 1L..9_999_999_999L) raw * 1000L else raw
}
