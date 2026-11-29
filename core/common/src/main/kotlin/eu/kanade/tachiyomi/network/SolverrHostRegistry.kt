package eu.kanade.tachiyomi.network

/**
 * Hosts whose source opted out of the external Solverr bypass. Populated by the app when source
 * preferences change; the interceptor reads it per request.
 */
object SolverrHostRegistry {
    @Volatile
    var disabledHosts: Set<String> = emptySet()
}
