package eu.kanade.tachiyomi.extension.novel.tts

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Test

class EdgeTtsClientTest {

    @Test
    fun `generateSecMsGec produces the v2 CS64 and SHA-256 token`() {
        val token = EdgeTtsClient.generateSecMsGec()
        assertNotNull(token)
        assertEquals(81, token.length)
        val parts = token.split('-')
        assertEquals(2, parts.size)
        assertEquals(16, parts[0].length)
        assertEquals(64, parts[1].length)
        assert(parts.all { part -> part.all { it in '0'..'9' || it in 'A'..'F' } })
    }
}
