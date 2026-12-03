// Adapted from Komikku (commit 15610e67e4a13e20f104bc515923ddcdc6a92fdc),
// originally derived from KizzyRPC (https://github.com/dead8309/KizzyRPC) and Saikou.
package eu.kanade.tachiyomi.data.discord

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import logcat.LogPriority
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import tachiyomi.core.common.util.system.logcat
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Security-hardened Discord Gateway WebSocket client:
 * - Never logs authentication tokens, Identify payloads, or raw READY user data.
 * - Stops immediately on fatal authentication/intent close codes (4004, 4010..4014).
 * - Uses capped exponential backoff on transient network drops.
 */
class DiscordGatewayWebSocket(
    private val tokenProvider: () -> String,
    private val gatewayUrl: String = DEFAULT_GATEWAY_URL,
    private val httpClient: OkHttpClient = defaultClient,
    private val onFatalAuthFailure: (Int, String) -> Unit = { _, _ -> },
) {
    private val json = Json {
        encodeDefaults = true
        allowStructuredMapKeys = true
        ignoreUnknownKeys = true
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val closedByClient = AtomicBoolean(false)
    private val reconnectAttempt = AtomicInteger(0)

    private val _connectionState = MutableStateFlow(false)
    val connectionState: StateFlow<Boolean> = _connectionState.asStateFlow()

    private val _fatalError = MutableStateFlow<String?>(null)
    val fatalError: StateFlow<String?> = _fatalError.asStateFlow()

    @Volatile
    private var webSocket: WebSocket? = null

    @Volatile
    private var heartbeatJob: Job? = null

    @Volatile
    private var reconnectJob: Job? = null

    @Volatile
    private var lastSeq: Int? = null

    init {
        connectInternal()
    }

    private fun connectInternal() {
        if (closedByClient.get()) return
        val req = Request.Builder().url(gatewayUrl).build()
        webSocket = httpClient.newWebSocket(req, Listener())
    }

    suspend fun sendActivity(presence: Presence): Boolean {
        val ready = withTimeoutOrNull(READY_WAIT_TIMEOUT_MS) {
            connectionState.filter { it }.first()
        }
        if (ready != true) {
            logcat(LogPriority.WARN) { "[$TAG] Timed out waiting for Gateway READY before sending presence" }
            return false
        }
        val payload = json.encodeToString(
            Presence.Response(
                op = OpCode.PRESENCE_UPDATE.value.toLong(),
                d = presence,
            ),
        )
        return webSocket?.send(payload) == true
    }

    fun close() {
        if (!closedByClient.compareAndSet(false, true)) return
        heartbeatJob?.cancel()
        reconnectJob?.cancel()
        runCatching {
            val offlinePayload = json.encodeToString(
                Presence.Response(
                    op = OpCode.PRESENCE_UPDATE.value.toLong(),
                    d = Presence(status = "offline", afk = true, activities = emptyList()),
                ),
            )
            webSocket?.send(offlinePayload)
        }
        runCatching { webSocket?.close(1000, "Client disconnected") }
        _connectionState.value = false
        scope.cancel()
    }

    private fun sendIdentify() {
        val token = tokenProvider().trim()
        if (token.isBlank()) {
            handleFatalClose(4004, "Token ausente")
            return
        }
        val payload = json.encodeToString(
            Identity.Response(
                op = OpCode.IDENTIFY.value.toLong(),
                d = Identity(
                    token = token,
                    properties = Identity.Properties(
                        os = "Android",
                        browser = "Discord Android",
                        device = "Android",
                    ),
                    compress = false,
                    intents = 0L,
                ),
            ),
        )
        webSocket?.send(payload)
    }

    private fun scheduleHeartbeat(intervalMs: Long, sendIdentifyFirst: Boolean) {
        heartbeatJob?.cancel()
        if (sendIdentifyFirst) sendIdentify()
        val safeInterval = intervalMs.coerceAtLeast(1_000L)
        heartbeatJob = scope.launch {
            while (!closedByClient.get()) {
                delay(safeInterval)
                val seqJson = lastSeq?.toString() ?: "null"
                webSocket?.send("{\"op\":1,\"d\":$seqJson}")
            }
        }
    }

    private fun handleFatalClose(code: Int, reason: String) {
        closedByClient.set(true)
        _connectionState.value = false
        _fatalError.value = "Auth failed ($code)"
        heartbeatJob?.cancel()
        reconnectJob?.cancel()
        logcat(LogPriority.WARN) { "[$TAG] Fatal Discord Gateway close code=$code reason=$reason" }
        onFatalAuthFailure(code, reason)
        runCatching { webSocket?.close(1000, "Fatal auth error") }
        scope.cancel()
    }

    private fun scheduleReconnect() {
        if (closedByClient.get()) return
        if (reconnectJob?.isActive == true) return
        val attempt = reconnectAttempt.getAndIncrement()
        val delayMs = (2_000L shl attempt.coerceAtMost(4)).coerceAtMost(30_000L)
        reconnectJob = scope.launch {
            delay(delayMs)
            reconnectJob = null
            if (!closedByClient.get()) {
                connectInternal()
            }
        }
    }

    private inner class Listener : WebSocketListener() {
        private var heartbeatIntervalMs: Long = 41_250L

        override fun onMessage(webSocket: WebSocket, text: String) {
            val frame = runCatching { json.decodeFromString<Res>(text) }.getOrNull() ?: return
            if (frame.s != null) {
                lastSeq = frame.s
            }
            when (frame.op) {
                OpCode.HELLO.value -> {
                    val interval = frame.d?.jsonObject?.get("heartbeat_interval")?.jsonPrimitive?.longOrNull
                    if (interval != null && interval > 0L) {
                        heartbeatIntervalMs = interval
                    }
                    scheduleHeartbeat(heartbeatIntervalMs, sendIdentifyFirst = true)
                }
                OpCode.DISPATCH.value -> {
                    if (frame.t == "READY") {
                        reconnectAttempt.set(0)
                        _connectionState.value = true
                        logcat(LogPriority.INFO) { "[$TAG] Gateway session READY" }
                    }
                }
                OpCode.HEARTBEAT.value -> {
                    val seqJson = lastSeq?.toString() ?: "null"
                    webSocket.send("{\"op\":1,\"d\":$seqJson}")
                }
                OpCode.HEARTBEAT_ACK.value -> Unit
                OpCode.RECONNECT.value -> {
                    _connectionState.value = false
                    webSocket.close(4000, "Reconnect requested")
                }
                OpCode.INVALID_SESSION.value -> {
                    _connectionState.value = false
                    sendIdentify()
                }
            }
        }

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            _connectionState.value = false
            if (code in FATAL_CLOSE_CODES) {
                handleFatalClose(code, reason)
            }
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
            _connectionState.value = false
            logcat(LogPriority.INFO) { "[$TAG] Gateway closed code=$code" }
            if (code in FATAL_CLOSE_CODES) {
                handleFatalClose(code, reason)
            } else if (!closedByClient.get()) {
                scheduleReconnect()
            }
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            _connectionState.value = false
            logcat(LogPriority.WARN) { "[$TAG] Gateway connection failure: ${t::class.simpleName}" }
            if (!closedByClient.get()) {
                scheduleReconnect()
            }
        }
    }

    companion object {
        private const val TAG = "DiscordGateway"
        const val DEFAULT_GATEWAY_URL = "wss://gateway.discord.gg/?encoding=json&v=10"
        private const val READY_WAIT_TIMEOUT_MS = 20_000L
        private val FATAL_CLOSE_CODES = setOf(4004, 4010, 4011, 4012, 4013, 4014)

        private val defaultClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(0, TimeUnit.MILLISECONDS)
                .writeTimeout(10, TimeUnit.SECONDS)
                .build()
        }
    }
}
