package eu.kanade.tachiyomi.extension.novel.tts

import eu.kanade.tachiyomi.network.NetworkHelper
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import logcat.LogPriority
import okhttp3.CookieJar
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import tachiyomi.core.common.util.system.logcat
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

object EdgeTtsClient {

    private val client: OkHttpClient by lazy {
        Injekt.get<NetworkHelper>().client.newBuilder()
            .cookieJar(CookieJar.NO_COOKIES)
            .build()
    }

    private const val TRUSTED_CLIENT_TOKEN = "6A5AA1D4EAFF4E9FB37E23D68491D6F4"
    private const val CHROMIUM_VERSION = "155.0.4283.45"
    private const val SEC_MS_GEC_VERSION = "2-$CHROMIUM_VERSION"
    private const val WIN_EPOCH = 11644473600L
    private const val U32_MASK = 0xFFFF_FFFFL
    private const val GEC_PREFIX = "Copyright (C) Microsoft Corporation. All rights reserved."

    const val VOICE_FRANCISCA = "pt-BR-FranciscaNeural"
    const val VOICE_THALITA = "pt-BR-ThalitaMultilingualNeural"
    const val VOICE_ANTONIO = "pt-BR-AntonioNeural"

    fun generateSecMsGec(): String {
        return generateSecMsGec(System.currentTimeMillis() / 1000L)
    }

    // Port of the Edge TTS v2 token algorithm from rany2/edge-tts (LGPL-3.0).
    internal fun generateSecMsGec(unixTimestampSeconds: Long): String {
        val windowsSeconds = unixTimestampSeconds + WIN_EPOCH
        val roundedSeconds = windowsSeconds - (windowsSeconds % 300L)
        val fileTimeTicks = roundedSeconds * 10_000_000L
        val suffix = "$fileTimeTicks$TRUSTED_CLIENT_TOKEN".toByteArray(Charsets.US_ASCII)
        val data = GEC_PREFIX.toByteArray(Charsets.US_ASCII) + suffix
        val digest = MessageDigest.getInstance("SHA-256").digest(data)
        val digestWords = wordsLittleEndian(digest)
        val keyA = digestWords[0] or 1L
        val keyB = digestWords[1] or 1L
        val words = wordsLittleEndian(data, padToEven = true)
        val (swap0, swap1) = cs64WordSwap(words, keyA, keyB)
        val (reversible0, reversible1) = cs64Reversible(words, keyA, keyB)
        val cs64 = byteArrayOf(
            *uint32LittleEndian(swap0 xor reversible0),
            *uint32LittleEndian(swap1 xor reversible1),
        )
        return "${cs64.toHex()}-${digest.toHex()}"
    }

    private fun wordsLittleEndian(bytes: ByteArray, padToEven: Boolean = false): List<Long> {
        val paddedSize = if (padToEven) ((bytes.size + 7) / 8) * 8 else ((bytes.size + 3) / 4) * 4
        return List(paddedSize / 4) { index ->
            val offset = index * 4
            (0..3).fold(0L) { word, byteIndex ->
                val value = bytes.getOrNull(offset + byteIndex)?.toLong()?.and(0xFFL) ?: 0L
                word or (value shl (byteIndex * 8))
            }
        }
    }

    private fun rol16(value: Long): Long = ((value shl 16) or (value ushr 16)) and U32_MASK

    private fun mul32(left: Long, right: Long): Long = (left * right) and U32_MASK

    private fun cs64WordSwap(words: List<Long>, a: Long, b: Long): Pair<Long, Long> {
        var acc = 0L
        var last = 0L
        for (index in words.indices step 2) {
            val x = words[index]
            val y = words[index + 1]
            var t = rol16((mul32(rol16(x), 0xEF0569FBL) + mul32(x, a)) and U32_MASK)
            var q = mul32(t, 0x76F50F34L)
            acc = (acc + mul32(rol16(q), 0xC3EFEA97L) + q) and U32_MASK
            t = rol16((mul32(rol16(y), 0xC31713DBL) + mul32(y, b)) and U32_MASK)
            q = mul32(t, 0x1881CE3CL)
            last = (mul32(rol16(q), 0x35BD1EC9L) + q) and U32_MASK
            acc = (acc + last) and U32_MASK
        }
        return last to acc
    }

    private fun cs64Reversible(words: List<Long>, a: Long, b: Long): Pair<Long, Long> {
        var state = 0L
        var acc = 0L
        val coefficients = longArrayOf(0xCF98B111L, 0x87085B9FL, 0x12CEB96DL, 0x257E1D83L)
        for (index in words.indices step 2) {
            state = mul32(state + words[index], a)
            coefficients.forEach { state = mul32(rol16(state), it) }
            var t = mul32(words[index + 1] + state, b)
            t = mul32(rol16(t), 0xA27416F5L)
            t = rol16(mul32(rol16(t), 0xD38396FFL))
            acc = (acc + state) and U32_MASK
            state = mul32(rol16(mul32(t, 0x7C932B89L)), 0xBFA49F69L)
            acc = (acc + state) and U32_MASK
        }
        return state to acc
    }

    private fun uint32LittleEndian(value: Long): ByteArray = ByteArray(4) { index ->
        (value ushr (index * 8)).toByte()
    }

    private fun ByteArray.toHex(): String = joinToString("") { "%02X".format(it) }

    private fun getFormattedDate(): String {
        val format = SimpleDateFormat("EEE MMM dd yyyy HH:mm:ss 'GMT+0000 (Coordinated Universal Time)'", Locale.US)
        format.timeZone = TimeZone.getTimeZone("UTC")
        return format.format(System.currentTimeMillis())
    }

    internal fun escapeXml(text: String): String {
        val sb = StringBuilder(text.length + 16)
        for (ch in text) {
            val code = ch.code
            val isValidXmlChar = code == 0x09 || code == 0x0A || code == 0x0D ||
                (code in 0x20..0xD7FF) ||
                (code in 0xE000..0xFFFD)
            if (!isValidXmlChar && !ch.isSurrogate()) continue
            when (ch) {
                '&' -> sb.append("&amp;")
                '<' -> sb.append("&lt;")
                '>' -> sb.append("&gt;")
                '"' -> sb.append("&quot;")
                '\'' -> sb.append("&apos;")
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    suspend fun synthesize(
        text: String,
        voice: String = VOICE_FRANCISCA,
        rate: Float = 1.0f,
    ): ByteArray? {
        val cleanText = text.trim()
        if (cleanText.isEmpty()) return null

        return withTimeoutOrNull(25_000L) {
            val deferred = CompletableDeferred<ByteArray?>()
            val audioStream = ByteArrayOutputStream()
            val connectionId = UUID.randomUUID().toString().replace("-", "")
            val secMsGec = generateSecMsGec()

            val wssUrl = "wss://speech.platform.bing.com/consumer/speech/synthesize/readaloud/edge/v1" +
                "?TrustedClientToken=$TRUSTED_CLIENT_TOKEN" +
                "&ConnectionId=$connectionId" +
                "&Sec-MS-GEC=$secMsGec" +
                "&Sec-MS-GEC-Version=$SEC_MS_GEC_VERSION"

            val request = Request.Builder()
                .url(wssUrl)
                .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/155.0.0.0 Safari/537.36 Edg/155.0.0.0")
                .header("Origin", "chrome-extension://jdiccldimpdaibmpdkjnbmckianbfold")
                .header("Pragma", "no-cache")
                .header("Cache-Control", "no-cache")
                .build()

            val ws = client.newWebSocket(
                request,
                object : WebSocketListener() {
                    override fun onOpen(webSocket: WebSocket, response: Response) {
                        val timestamp = getFormattedDate()
                        val configMsg = "X-Timestamp:$timestamp\r\n" +
                            "Content-Type:application/json; charset=utf-8\r\n" +
                            "Path:speech.config\r\n\r\n" +
                            "{\"context\":{\"synthesis\":{\"audio\":{\"metadataoptions\":{\"sentenceBoundaryEnabled\":\"false\",\"wordBoundaryEnabled\":\"false\"},\"outputFormat\":\"audio-24khz-48kbitrate-mono-mp3\"}}}}\r\n"
                        webSocket.send(configMsg)

                        val ratePercent = ((rate - 1.0f) * 100).toInt()
                        val rateStr = if (ratePercent >= 0) "+$ratePercent%" else "$ratePercent%"
                        val escaped = escapeXml(cleanText)
                        val reqId = UUID.randomUUID().toString().replace("-", "")
                        val voiceLang = voice.split("-").take(2).joinToString("-").ifBlank { "pt-BR" }

                        val ssmlMsg = "X-RequestId:$reqId\r\n" +
                            "Content-Type:application/ssml+xml\r\n" +
                            "X-Timestamp:${timestamp}Z\r\n" +
                            "Path:ssml\r\n\r\n" +
                            "<speak version='1.0' xmlns='http://www.w3.org/2001/10/synthesis' xml:lang='$voiceLang'>" +
                            "<voice name='$voice'>" +
                            "<prosody pitch='+0Hz' rate='$rateStr' volume='+0%'>" +
                            escaped +
                            "</prosody>" +
                            "</voice>" +
                            "</speak>"

                        webSocket.send(ssmlMsg)
                    }

                    override fun onMessage(webSocket: WebSocket, text: String) {
                        if (text.contains("Path:turn.end")) {
                            webSocket.close(1000, "Done")
                            deferred.complete(audioStream.toByteArray())
                        }
                    }

                    override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                        val data = bytes.toByteArray()
                        if (data.size > 2) {
                            val headerLen = ((data[0].toInt() and 0xFF) shl 8) or (data[1].toInt() and 0xFF)
                            val offset = 2 + headerLen
                            if (data.size > offset) {
                                audioStream.write(data, offset, data.size - offset)
                            }
                        }
                    }

                    override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                        logcat(LogPriority.WARN, t) { "Edge TTS synthesis failed: ${t.message}" }
                        if (!deferred.isCompleted) {
                            deferred.complete(null)
                        }
                    }

                    override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                        if (!deferred.isCompleted) {
                            deferred.complete(
                                if (code == 1000 &&
                                    audioStream.size() > 0
                                ) {
                                    audioStream.toByteArray()
                                } else {
                                    null
                                },
                            )
                        }
                    }
                },
            )

            try {
                deferred.await()
            } finally {
                if (!deferred.isCompleted) {
                    ws.cancel()
                }
            }
        }
    }
}
