package eu.kanade.tachiyomi.util

import android.content.Context
import android.os.Build
import eu.kanade.domain.base.BasePreferences
import eu.kanade.tachiyomi.BuildConfig
import eu.kanade.tachiyomi.extension.ExtensionManager
import eu.kanade.tachiyomi.network.NetworkPreferences
import eu.kanade.tachiyomi.util.storage.getUriCompat
import eu.kanade.tachiyomi.util.system.WebViewUtil
import eu.kanade.tachiyomi.util.system.createFileInCacheDir
import eu.kanade.tachiyomi.util.system.toShareIntent
import eu.kanade.tachiyomi.util.system.toast
import kotlinx.datetime.TimeZone
import kotlinx.datetime.offsetAt
import kotlinx.datetime.toLocalDateTime
import tachiyomi.core.common.util.lang.withNonCancellableContext
import tachiyomi.core.common.util.lang.withUIContext
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import kotlin.time.Clock

class CrashLogUtil(
    private val context: Context,
    private val extensionManager: ExtensionManager? = runCatching { Injekt.get<ExtensionManager>() }.getOrNull(),
    private val preferences: BasePreferences? = runCatching { Injekt.get<BasePreferences>() }.getOrNull(),
    private val networkPreferences: NetworkPreferences? = runCatching { Injekt.get<NetworkPreferences>() }.getOrNull(),
) {

    suspend fun dumpLogs(exception: Throwable? = null) = withNonCancellableContext {
        try {
            val file = context.createFileInCacheDir("nox_crash_logs.txt")

            file.appendText(getDebugInfo() + "\n\n")
            runCatching { getExtensionsInfo() }.getOrNull()?.let { file.appendText("$it\n\n") }
            exception?.let { file.appendText("${it.stackTraceToString()}\n\n") }

            val logPriority = if (networkPreferences?.verboseLogging?.get() == true) "V" else "E"
            ProcessBuilder(
                "logcat",
                "*:$logPriority",
                "-d",
                "-v",
                "year",
                "-v",
                "zone",
                "-f",
                file.absolutePath,
            ).start().waitFor()

            val uri = file.getUriCompat(context)
            context.startActivity(uri.toShareIntent(context, "text/plain"))
        } catch (_: Throwable) {
            withUIContext { context.toast("Failed to get logs") }
        }
    }

    fun getDebugInfo(): String {
        val now = Clock.System.now()
        val tz = TimeZone.currentSystemDefault()
        return """
            App ID: ${BuildConfig.APPLICATION_ID}
            App version: ${BuildConfig.VERSION_NAME} (${BuildConfig.COMMIT_SHA}, ${BuildConfig.VERSION_CODE}, ${BuildConfig.BUILD_TIME})
            Installation ID: ${preferences?.installationId?.get() ?: "Unavailable"}
            Skipped app update: ${preferences?.skippedAppUpdate?.get()?.ifEmpty { "None" } ?: "Unavailable"}
            Android version: ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT}; build ${Build.DISPLAY})
            Device brand: ${Build.BRAND}
            Device manufacturer: ${Build.MANUFACTURER}
            Device name: ${Build.DEVICE} (${Build.PRODUCT})
            Device model: ${Build.MODEL}
            WebView: ${runCatching { WebViewUtil.getVersion(context) }.getOrDefault("Unavailable")}
            Current time: ${now.toLocalDateTime(tz)}${tz.offsetAt(now)}
        """.trimIndent()
    }

    private fun getExtensionsInfo(): String? {
        val manager = extensionManager ?: return null
        val availableExtensions = manager.availableExtensionsFlow.value.associateBy { it.pkgName }

        val extensionInfoList = manager.installedExtensionsFlow.value
            .sortedBy { it.name }
            .mapNotNull {
                val availableExtension = availableExtensions[it.pkgName]
                val hasUpdate = (availableExtension?.versionCode ?: 0) > it.versionCode

                if (!hasUpdate && !it.isObsolete) return@mapNotNull null

                """
                    - ${it.name}
                      Installed: ${it.versionName} / Available: ${availableExtension?.versionName ?: "?"}
                      Orphaned: ${it.isObsolete}
                """.trimIndent()
            }

        return if (extensionInfoList.isNotEmpty()) {
            (listOf("Problematic extensions:") + extensionInfoList)
                .joinToString("\n")
        } else {
            null
        }
    }
}
