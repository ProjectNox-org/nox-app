package eu.kanade.tachiyomi.network

import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.preference.PreferenceStore

class NetworkPreferences(
    preferenceStore: PreferenceStore,
    verboseLoggingDefault: Boolean = false,
) {

    val verboseLogging: Preference<Boolean> = preferenceStore.getBoolean("verbose_logging", verboseLoggingDefault)

    val dohProvider: Preference<Int> = preferenceStore.getInt("doh_provider", -1)

    /** External Cloudflare solver (Solverr/Byparr/FlareSolverr). */
    val solverrEnabled: Preference<Boolean> = preferenceStore.getBoolean("solverr_enabled", false)

    val solverrUrl: Preference<String> = preferenceStore.getString("solverr_url", "")

    val solverrTimeoutSeconds: Preference<Int> = preferenceStore.getInt("solverr_timeout_seconds", 60)

    val defaultUserAgent: Preference<String> = preferenceStore.getString(
        "default_user_agent",
        "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/149.0.0.0 Mobile Safari/537.36",
    )
}
