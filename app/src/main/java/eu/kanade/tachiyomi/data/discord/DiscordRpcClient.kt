// Adapted from Komikku (commit 15610e67e4a13e20f104bc515923ddcdc6a92fdc),
// originally derived from KizzyRPC (https://github.com/dead8309/KizzyRPC) and Saikou.
package eu.kanade.tachiyomi.data.discord

import kotlinx.coroutines.flow.StateFlow
import okhttp3.OkHttpClient

class DiscordRpcClient(
    tokenProvider: () -> String,
    var status: String,
    gatewayUrl: String = DiscordGatewayWebSocket.DEFAULT_GATEWAY_URL,
    httpClient: OkHttpClient? = null,
    onFatalAuthFailure: (Int, String) -> Unit = { _, _ -> },
) {
    private val socket: DiscordGatewayWebSocket = if (httpClient != null) {
        DiscordGatewayWebSocket(
            tokenProvider = tokenProvider,
            gatewayUrl = gatewayUrl,
            httpClient = httpClient,
            onFatalAuthFailure = onFatalAuthFailure,
        )
    } else {
        DiscordGatewayWebSocket(
            tokenProvider = tokenProvider,
            gatewayUrl = gatewayUrl,
            onFatalAuthFailure = onFatalAuthFailure,
        )
    }

    val isConnected: StateFlow<Boolean> get() = socket.connectionState
    val fatalError: StateFlow<String?> get() = socket.fatalError

    suspend fun updateRPC(activity: Activity, since: Long? = null): Boolean {
        val presence = Presence(
            activities = listOf(activity),
            afk = status != "online",
            since = since,
            status = status,
        )
        return socket.sendActivity(presence)
    }

    suspend fun clearActivity(): Boolean {
        val presence = Presence(
            activities = emptyList(),
            afk = status != "online",
            since = null,
            status = status,
        )
        return socket.sendActivity(presence)
    }

    fun closeRPC() {
        socket.close()
    }
}
