package eu.kanade.tachiyomi.data.notification

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import eu.kanade.tachiyomi.extension.util.ExtensionInstaller
import eu.kanade.tachiyomi.ui.main.MainActivity
import tachiyomi.core.common.Constants

/**
 * Class that manages [PendingIntent] of activity's
 */
object NotificationHandler {

    internal fun createExplicitMainPendingActivity(
        context: Context,
        action: String,
        requestCode: Int = 0,
        configure: Intent.() -> Unit = {},
    ): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            this.action = action
            configure()
        }
        return PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    /**
     * Returns [PendingIntent] that starts a download activity.
     *
     * @param context context of application
     */
    internal fun openDownloadManagerPendingActivity(context: Context): PendingIntent {
        return createExplicitMainPendingActivity(context, Constants.SHORTCUT_DOWNLOADS)
    }

    /**
     * Returns [PendingIntent] that opens a saved image safely via explicit MainActivity routing.
     *
     * @param context context of application
     * @param uri file containing image
     */
    internal fun openImagePendingActivity(context: Context, uri: Uri): PendingIntent {
        return createExplicitMainPendingActivity(
            context = context,
            action = MainActivity.INTENT_OPEN_VIEW_URI,
            requestCode = uri.hashCode(),
        ) {
            putExtra(MainActivity.INTENT_VIEW_URI, uri)
            putExtra(MainActivity.INTENT_VIEW_MIME, "image/*")
        }
    }

    /**
     * Returns [PendingIntent] that prompts user with apk install intent via explicit MainActivity routing.
     *
     * @param context context
     * @param uri uri of apk that is installed
     */
    fun installApkPendingActivity(context: Context, uri: Uri): PendingIntent {
        return createExplicitMainPendingActivity(
            context = context,
            action = MainActivity.INTENT_OPEN_VIEW_URI,
            requestCode = uri.hashCode(),
        ) {
            putExtra(MainActivity.INTENT_VIEW_URI, uri)
            putExtra(MainActivity.INTENT_VIEW_MIME, ExtensionInstaller.APK_MIME)
        }
    }

    fun openUrl(context: Context, url: String): PendingIntent {
        return createExplicitMainPendingActivity(
            context = context,
            action = MainActivity.INTENT_OPEN_URL,
            requestCode = url.hashCode(),
        ) {
            putExtra(MainActivity.INTENT_OPEN_URL_VALUE, url)
        }
    }
}
