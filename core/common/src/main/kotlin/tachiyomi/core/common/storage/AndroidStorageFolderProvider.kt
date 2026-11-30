package tachiyomi.core.common.storage

import android.content.Context
import android.os.Environment
import androidx.core.net.toUri
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.i18n.MR
import java.io.File

class AndroidStorageFolderProvider(
    private val context: Context,
) : FolderProvider {

    override fun directory(): File {
        return File(
            Environment.getExternalStorageDirectory().absolutePath + File.separator +
                context.stringResource(MR.strings.app_name),
        )
    }

    /**
     * Default root for a fresh install.
     *
     * The historical default lives directly under the shared storage root, which Android 11+
     * refuses to create without all-files access. Falling back to the app-specific external
     * directory keeps downloads, backups and local sources working on a fresh install instead of
     * handing out a root every write fails on.
     */
    override fun path(): String {
        val legacy = directory()
        val target = if (legacy.isDirectory || legacy.mkdirs()) {
            legacy
        } else {
            File(context.getExternalFilesDir(null) ?: context.filesDir, context.stringResource(MR.strings.app_name))
        }
        target.mkdirs()
        return target.toUri().toString()
    }
}
