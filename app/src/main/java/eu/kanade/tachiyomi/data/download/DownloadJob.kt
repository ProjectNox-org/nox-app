package eu.kanade.tachiyomi.data.download

import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.PowerManager
import androidx.core.content.edit
import androidx.lifecycle.asFlow
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.data.notification.Notifications
import eu.kanade.tachiyomi.util.system.NetworkState
import eu.kanade.tachiyomi.util.system.activeNetworkState
import eu.kanade.tachiyomi.util.system.networkStateFlow
import eu.kanade.tachiyomi.util.system.notificationBuilder
import eu.kanade.tachiyomi.util.system.setForegroundSafely
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combineTransform
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import tachiyomi.domain.download.service.DownloadPreferences
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

/**
 * This worker is used to manage the downloader. The system can decide to stop the worker, in
 * which case the downloader is also stopped. It's also stopped while there's no network available.
 */
class DownloadJob(context: Context, workerParams: WorkerParameters) : CoroutineWorker(context, workerParams) {

    private val downloadManager: DownloadManager = Injekt.get()
    private val downloadPreferences: DownloadPreferences = Injekt.get()

    override suspend fun getForegroundInfo(): ForegroundInfo {
        val notification = applicationContext.notificationBuilder(Notifications.CHANNEL_DOWNLOADER_PROGRESS) {
            setContentTitle(applicationContext.getString(R.string.download_notifier_downloader_title))
            setSmallIcon(android.R.drawable.stat_sys_download)
        }.build()
        return ForegroundInfo(
            Notifications.ID_DOWNLOAD_CHAPTER_PROGRESS,
            notification,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            } else {
                0
            },
        )
    }

    override suspend fun doWork(): Result {
        downloadManager.awaitQueueRestore()
        val requireWifi = downloadPreferences.downloadOnlyOverWifi.get()
        var networkCheck = checkNetworkState(
            applicationContext.activeNetworkState(),
            requireWifi,
        )
        if (!networkCheck) {
            if (downloadManager.queueState.value.isNotEmpty() && !downloadManager.isPaused) {
                scheduleNetworkResume(applicationContext, requireWifi)
            }
            return Result.success()
        }
        var active = downloadManager.downloaderStart()

        if (!active) {
            return Result.success()
        }

        setForegroundSafely()

        val wakeLock = runCatching {
            val pm = applicationContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
            pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, WAKE_LOCK_TAG)?.apply {
                setReferenceCounted(false)
                acquire(WAKE_LOCK_TIMEOUT_MS)
            }
        }.getOrNull()

        try {
            coroutineScope {
                val networkJob = combineTransform(
                    applicationContext.networkStateFlow(),
                    downloadPreferences.downloadOnlyOverWifi.changes(),
                    transform = { a, b -> emit(checkNetworkState(a, b)) },
                )
                    .onEach { networkCheck = it }
                    .launchIn(this)

                // Keep the worker running when needed
                try {
                    while (active) {
                        kotlinx.coroutines.delay(1_000L)
                        if (wakeLock?.isHeld == false) {
                            runCatching { wakeLock.acquire(WAKE_LOCK_TIMEOUT_MS) }
                        }
                        if (DownloadPauseState.isPaused(applicationContext)) {
                            // The pause state is shared by every queue: stop this one cleanly as well.
                            if (downloadManager.isRunning) downloadManager.pauseDownloads()
                            active = false
                        } else {
                            active = !isStopped && downloadManager.isRunning && networkCheck
                        }
                    }
                } finally {
                    networkJob.cancel()
                }
            }

            if (downloadManager.queueState.value.isNotEmpty() && !downloadManager.isPaused) {
                val wifiOnlyNow = downloadPreferences.downloadOnlyOverWifi.get()
                if (!networkCheck) {
                    scheduleNetworkResume(applicationContext, wifiOnlyNow)
                } else if (isStopped) {
                    scheduleDelayedResume(applicationContext, 3_000L)
                }
            }
        } finally {
            runCatching {
                if (wakeLock?.isHeld == true) wakeLock.release()
            }
        }

        return Result.success()
    }

    private fun checkNetworkState(state: NetworkState, requireWifi: Boolean): Boolean {
        return if (state.isOnline) {
            val noWifi = requireWifi && !state.isWifi
            if (noWifi) {
                downloadManager.downloaderStop(
                    applicationContext.getString(R.string.download_notifier_text_only_wifi),
                )
            }
            !noWifi
        } else {
            downloadManager.downloaderStop(applicationContext.getString(R.string.download_notifier_no_network))
            false
        }
    }

    companion object {
        private const val TAG = "Downloader"
        private const val RESUME_TAG = "DownloaderResume"
        private const val WAKE_LOCK_TAG = "Nox:DownloadJob"
        private const val WAKE_LOCK_TIMEOUT_MS = 30L * 60L * 1000L

        fun start(context: Context) {
            val request = OneTimeWorkRequestBuilder<DownloadJob>()
                .addTag(TAG)
                .build()
            WorkManager.getInstance(context)
                .enqueueUniqueWork(TAG, ExistingWorkPolicy.REPLACE, request)
        }

        fun scheduleNetworkResume(context: Context, requireWifi: Boolean) {
            val networkType = if (requireWifi) NetworkType.UNMETERED else NetworkType.CONNECTED
            val request = OneTimeWorkRequestBuilder<DownloadJob>()
                .addTag(RESUME_TAG)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(networkType).build())
                .build()
            WorkManager.getInstance(context)
                .enqueueUniqueWork(RESUME_TAG, ExistingWorkPolicy.REPLACE, request)
        }

        fun scheduleDelayedResume(context: Context, delayMs: Long) {
            val request = OneTimeWorkRequestBuilder<DownloadJob>()
                .addTag(RESUME_TAG)
                .setInitialDelay(delayMs.coerceAtLeast(1_500L), java.util.concurrent.TimeUnit.MILLISECONDS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context)
                .enqueueUniqueWork(RESUME_TAG, ExistingWorkPolicy.REPLACE, request)
        }

        fun stop(context: Context) {
            WorkManager.getInstance(context)
                .cancelUniqueWork(TAG)
            WorkManager.getInstance(context)
                .cancelUniqueWork(RESUME_TAG)
        }

        fun isRunning(context: Context): Boolean {
            return WorkManager.getInstance(context)
                .getWorkInfosForUniqueWork(TAG)
                .get()
                .let { list -> list.count { it.state == WorkInfo.State.RUNNING } == 1 }
        }

        fun isRunningFlow(context: Context): Flow<Boolean> {
            return WorkManager.getInstance(context)
                .getWorkInfosForUniqueWorkLiveData(TAG)
                .asFlow()
                .map { list -> list.count { it.state == WorkInfo.State.RUNNING } == 1 }
        }
    }
}

/**
 * Single, preferences-backed pause state shared by the manga, anime and novel downloads.
 *
 * Each downloader used to own an in-process pause flag, so pausing one queue left the other
 * workers downloading. The worker loops poll this state and stop every queue when it is set.
 */
object DownloadPauseState {
    private const val PREFERENCES_NAME = "download_pause_state"
    private const val KEY_PAUSED = "paused"

    private fun preferences(context: Context) =
        context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

    fun isPaused(context: Context): Boolean = preferences(context).getBoolean(KEY_PAUSED, false)

    fun setPaused(context: Context, paused: Boolean) {
        preferences(context).edit { putBoolean(KEY_PAUSED, paused) }
    }
}
