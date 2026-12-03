package mihon.data.extension.service

import kotlinx.serialization.json.Json
import kotlinx.serialization.protobuf.ProtoBuf
import mihon.data.extension.model.NetworkNovelCatalog
import okio.Buffer
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.zip.GZIPOutputStream

class NovelCatalogParserTest {

    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
    }

    private val parser = NovelCatalogParser(json, ProtoBuf)

    private fun gzip(bytes: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        GZIPOutputStream(out).use { it.write(bytes) }
        return out.toByteArray()
    }

    private fun sampleCatalogBytes(
        schemaVersion: String = "1.2.0",
        pluginCount: Int = 2,
        plugins: List<NetworkNovelCatalog.Plugin> = listOf(
            NetworkNovelCatalog.Plugin(
                id = "alpha",
                name = "Alpha Novel",
                version = "1.0.0",
                lang = "English",
                site = "https://alpha.example",
                scriptUrl = "https://cdn.example/alpha.js",
                iconUrl = "https://cdn.example/alpha.png",
                customJsUrl = "https://cdn.example/alpha-extra.js",
                customCssUrl = "https://cdn.example/alpha-extra.css",
            ),
            NetworkNovelCatalog.Plugin(
                id = "alpha",
                name = "Alpha Novel",
                version = "1.2.0",
                lang = "English",
                site = "https://alpha.example",
                scriptUrl = "https://cdn.example/alpha-v2.js",
                iconUrl = "https://cdn.example/alpha.png",
            ),
        ),
    ): ByteArray {
        return kotlinx.serialization.protobuf.ProtoBuf.encodeToByteArray(
            NetworkNovelCatalog.serializer(),
            NetworkNovelCatalog(
                name = "Nox Novels",
                shortName = "Nox",
                website = "https://projectnox.org",
                schemaVersion = schemaVersion,
                sourceCommit = "deadbeef",
                pluginCount = pluginCount,
                plugins = plugins,
            ),
        )
    }

    @Test
    fun `parses gzipped and raw protobuf catalogs with deduplication and optional custom assets`() {
        val raw = sampleCatalogBytes()
        val parsedGzip = parser.parse(Buffer().write(gzip(raw)))
        assertTrue(parsedGzip.isProtobuf)
        assertEquals(1, parsedGzip.plugins.size)
        assertEquals("1.2.0", parsedGzip.plugins.single().version)
        assertEquals("https://cdn.example/alpha-v2.js", parsedGzip.plugins.single().scriptUrl)

        val parsedRaw = parser.parse(Buffer().write(raw))
        assertTrue(parsedRaw.isProtobuf)
        assertEquals(1, parsedRaw.plugins.size)
    }

    @Test
    fun `preserves optional customJs and customCss fields in protobuf and json`() {
        val raw = sampleCatalogBytes(
            pluginCount = 1,
            plugins = listOf(
                NetworkNovelCatalog.Plugin(
                    id = "custom",
                    name = "Custom Novel",
                    version = "1.0.0",
                    lang = "Português",
                    site = "https://custom.example",
                    scriptUrl = "https://cdn.example/custom.js",
                    iconUrl = "https://cdn.example/custom.png",
                    customJsUrl = "https://cdn.example/extra.js",
                    customCssUrl = "https://cdn.example/extra.css",
                ),
            ),
        )
        val parsed = parser.parse(Buffer().write(gzip(raw)))
        val plugin = parsed.plugins.single()
        assertEquals("https://cdn.example/extra.js", plugin.customJsUrl)
        assertEquals("https://cdn.example/extra.css", plugin.customCssUrl)

        val jsonManifest = """
            [
              {
                "id": "custom",
                "name": "Custom Novel",
                "site": "https://custom.example",
                "lang": "Português",
                "version": "1.0.1",
                "url": "https://cdn.example/custom.js",
                "iconUrl": "https://cdn.example/custom.png",
                "customJS": "https://cdn.example/extra.js",
                "customCSS": "https://cdn.example/extra.css"
              }
            ]
        """.trimIndent()
        val parsedJson = parser.parse(Buffer().writeUtf8(jsonManifest))
        assertFalse(parsedJson.isProtobuf)
        assertEquals("https://cdn.example/extra.js", parsedJson.plugins.single().customJsUrl)
        assertEquals("https://cdn.example/extra.css", parsedJson.plugins.single().customCssUrl)
    }

    @Test
    fun `rejects corrupted gzip, empty payload, html, count mismatch, unsafe script urls, and incompatible schema`() {
        assertThrows(IOException::class.java) {
            parser.parse(Buffer())
        }
        assertThrows(IOException::class.java) {
            parser.parse(Buffer().write(byteArrayOf(0x1F.toByte(), 0x8B.toByte(), 0x08, 0x00, 0x01)))
        }
        assertThrows(IllegalArgumentException::class.java) {
            parser.parse(Buffer().writeUtf8("<html><body>Error</body></html>"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            parser.parse(Buffer().write(sampleCatalogBytes(schemaVersion = "2.0.0")))
        }
        assertThrows(IllegalArgumentException::class.java) {
            parser.parse(Buffer().write(sampleCatalogBytes(pluginCount = 99)))
        }
        assertThrows(IllegalArgumentException::class.java) {
            val unsafe = sampleCatalogBytes(
                pluginCount = 1,
                plugins = listOf(
                    NetworkNovelCatalog.Plugin(
                        id = "bad",
                        name = "Bad",
                        version = "1.0.0",
                        scriptUrl = "javascript:alert(1)",
                    ),
                ),
            )
            parser.parse(Buffer().write(unsafe))
        }
    }

    @Test
    fun `semver comparison detects updates with optional v prefix`() {
        assertTrue(NovelCatalogParser.isNewerSemver("1.2.1", "1.2.0"))
        assertTrue(NovelCatalogParser.isNewerSemver("v2.0.0", "1.9.9"))
        assertFalse(NovelCatalogParser.isNewerSemver("1.2.0", "1.2.0"))
        assertFalse(NovelCatalogParser.isNewerSemver("1.1.9", "1.2.0"))
    }

    @Test
    fun `matches real novel-extensoes index pb against plugins min json when present locally`() {
        val repoDir = File("/home/awerkori/.local/share/opencode/nox-workspace/projetos-auxiliares/antigravity/novel-extensoes")
        val pbFile = File(repoDir, "index.pb")
        val jsonFile = File(repoDir, ".dist/plugins.min.json")
        if (!pbFile.exists() || !jsonFile.exists()) return

        val pbParsed = parser.parse(Buffer().write(pbFile.readBytes()))
        val jsonParsed = parser.parse(Buffer().write(jsonFile.readBytes()))

        assertTrue(pbParsed.isProtobuf)
        assertFalse(jsonParsed.isProtobuf)
        assertEquals(jsonParsed.plugins.size, pbParsed.plugins.size)

        val pbById = pbParsed.plugins.associateBy { it.id }
        val jsonById = jsonParsed.plugins.associateBy { it.id }
        assertEquals(jsonById.keys, pbById.keys)
        for ((id, jPlugin) in jsonById) {
            val pPlugin = pbById.getValue(id)
            assertEquals(jPlugin.version, pPlugin.version, "Version mismatch for $id")
            assertEquals(jPlugin.scriptUrl, pPlugin.scriptUrl, "Script URL mismatch for $id")
        }
    }
}
