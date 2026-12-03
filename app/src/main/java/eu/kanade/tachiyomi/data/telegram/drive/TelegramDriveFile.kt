package eu.kanade.tachiyomi.data.telegram.drive

/**
 * A file stored in the Telegram chat used as the Nox drive.
 *
 * Files live as ordinary Telegram documents in Saved Messages or in a channel; the caption carries
 * the [CAPTION_TAG] marker so drive files never mix with cloud chapters.
 */
data class TelegramDriveFile(
    val id: Long,
    val chatId: Long,
    val messageId: Long,
    val fileId: Int,
    val name: String,
    val size: Long,
    val mimeType: String?,
    val remoteId: String,
    val state: State,
    val updatedAt: Long,
) {
    enum class State {
        UPLOADING,
        READY,
        FAILED,
    }

    val isReady: Boolean get() = state == State.READY

    companion object {
        const val CAPTION_TAG = "#NoxDrive"

        /** Telegram refuses a single object above 2 GB. */
        const val MAX_OBJECT_BYTES = 2_000_000_000L
    }
}

/** In-flight transfer exposed to the settings screen. */
data class TelegramDriveTransfer(
    val name: String,
    val progress: Float,
    val bytes: Long,
    val failed: Boolean = false,
    val message: String? = null,
)
