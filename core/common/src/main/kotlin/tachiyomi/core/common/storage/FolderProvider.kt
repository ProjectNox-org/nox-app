package tachiyomi.core.common.storage

import java.io.File

interface FolderProvider {

    fun directory(): File

    fun path(): String

    /**
     * A root the app is guaranteed to own, used when a previously configured root became unusable.
     *
     * Unlike [path] this never returns shared storage, which Android may report as writable while
     * refusing entries owned by another package.
     */
    fun appSpecificPath(): String
}
