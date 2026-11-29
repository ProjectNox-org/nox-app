package eu.kanade.tachiyomi.extension.novel.tts

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Test

class EdgeTtsClientTest {

    @Test
    fun `generateSecMsGec matches the Edge TTS v2 reference vector`() {
        val token = EdgeTtsClient.generateSecMsGec(unixTimestampSeconds = 1_786_536_000L)

        assertEquals(
            "3575017BE6BA2CA8-B3BA8420B435DDB0C48BFDAE783DEA42F2B361F94D0D625A231155D76B5CE4D2",
            token,
        )
    }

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
