package eu.kanade.tachiyomi.security

import eu.kanade.tachiyomi.data.telegram.TelegramDocumentClassifier
import eu.kanade.tachiyomi.ui.main.MainActivity
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Files
import java.nio.file.Path

class Rodada040SecurityTest {

    @Test
    fun `archive path guard rejects traversal, backslashes, drive prefixes, and NUL bytes`() {
        assertTrue(TelegramDocumentClassifier.isSafeArchiveEntryPath("chapter_01/001.png"))
        assertTrue(TelegramDocumentClassifier.isSafeArchiveEntryPath("001.webp"))

        assertFalse(TelegramDocumentClassifier.isSafeArchiveEntryPath(""))
        assertFalse(TelegramDocumentClassifier.isSafeArchiveEntryPath("../secret.png"))
        assertFalse(TelegramDocumentClassifier.isSafeArchiveEntryPath("ch1/../../secret.png"))
        assertFalse(TelegramDocumentClassifier.isSafeArchiveEntryPath("..\\..\\secret.png"))
        assertFalse(TelegramDocumentClassifier.isSafeArchiveEntryPath("/etc/passwd"))
        assertFalse(TelegramDocumentClassifier.isSafeArchiveEntryPath("C:/evil.png"))
        assertFalse(TelegramDocumentClassifier.isSafeArchiveEntryPath("001.png\u0000.jpg"))
        assertFalse(TelegramDocumentClassifier.isSafeArchiveEntryPath("."))
    }

    @Test
    fun `resolveSafeExtractFile keeps files strictly inside target dir and blocks symlinks`(@TempDir tempDir: Path) {
        val extractDir = tempDir.resolve("chapter_abc").toFile().apply { mkdirs() }
        val outsideDir = tempDir.resolve("chapter_abc_sibling").toFile().apply { mkdirs() }
        val secretFile = File(outsideDir, "target.txt").apply { writeText("secret") }

        val safe = TelegramDocumentClassifier.resolveSafeExtractFile(extractDir, "folder/0001_page.png")
        assertEquals(extractDir.canonicalFile, safe.parentFile)
        assertEquals("0001_page.png", safe.name)

        // Backslash-prefixed traversal only resolves sanitized leaf inside extractDir, never escaping
        val backslashLeaf = TelegramDocumentClassifier.resolveSafeExtractFile(extractDir, "..\\..\\0002_img.jpg")
        assertEquals(extractDir.canonicalFile, backslashLeaf.parentFile)
        assertTrue(backslashLeaf.canonicalPath.startsWith(extractDir.canonicalPath + File.separator))

        // Invalid leaf or NUL injection is rejected explicitly
        assertThrows(SecurityException::class.java) {
            TelegramDocumentClassifier.resolveSafeExtractFile(extractDir, "..")
        }
        assertThrows(SecurityException::class.java) {
            TelegramDocumentClassifier.resolveSafeExtractFile(extractDir, "bad\u0000name.png")
        }

        // Pre-existing symlink pointing to sibling prefix directory must be rejected
        val linkTarget = File(extractDir, "evil_link.png").toPath()
        Files.createSymbolicLink(linkTarget, secretFile.toPath())
        assertThrows(SecurityException::class.java) {
            TelegramDocumentClassifier.resolveSafeExtractFile(extractDir, "evil_link.png")
        }
    }

    @Test
    fun `notification intent validators restrict URLs to HTTP(S) and content URIs to own FileProvider`() {
        assertTrue(MainActivity.isSafeHttpUrl("https://github.com/ProjectNox-org/project-nox-app#readme"))
        assertTrue(MainActivity.isSafeHttpUrl("http://localhost:8080/test"))
        assertFalse(MainActivity.isSafeHttpUrl(null))
        assertFalse(MainActivity.isSafeHttpUrl(""))
        assertFalse(MainActivity.isSafeHttpUrl("javascript:alert(1)"))
        assertFalse(MainActivity.isSafeHttpUrl("file:///etc/passwd"))
        assertFalse(MainActivity.isSafeHttpUrl("intent://scan/#Intent;end"))

        assertTrue(MainActivity.isAllowedInternalContentUri("content", "org.projectnox.nox.provider", "org.projectnox.nox"))
        assertFalse(MainActivity.isAllowedInternalContentUri("content", "com.evil.app.provider", "org.projectnox.nox"))
        assertFalse(MainActivity.isAllowedInternalContentUri("file", "org.projectnox.nox.provider", "org.projectnox.nox"))
        assertFalse(MainActivity.isAllowedInternalContentUri(null, "org.projectnox.nox.provider", "org.projectnox.nox"))
    }
}
