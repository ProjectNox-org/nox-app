package eu.kanade.translation

import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.PowerManager
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import eu.kanade.tachiyomi.data.notification.Notifications
import eu.kanade.tachiyomi.util.system.networkStateFlow
import eu.kanade.tachiyomi.util.system.setForegroundSafely
import eu.kanade.translation.model.Translation
import eu.kanade.translation.model.TranslationStage
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.util.concurrent.TimeUnit

class TranslationJob(context: Context, workerParams: WorkerParameters) : CoroutineWorker(context, workerParams) {

    private val translationManager: TranslationManager = Injekt.get()
    private val notifier = TranslationNotifier(applicationContext)

    override suspend fun getForegroundInfo(): ForegroundInfo = ForegroundInfo(
        Notifications.ID_TRANSLATION_PROGRESS,
        notifier.initialNotification(),
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        } else {
            0
        },
    )

    override suspend fun doWork(): Result {
        translationManager.ensureQueueRestored()
        setForegroundSafely()

        val wakeLock = runCatching {
            val pm = applicationContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
            pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, WAKE_LOCK_TAG)?.apply {
                setReferenceCounted(false)
                acquire(WAKE_LOCK_TIMEOUT_MS)
            }
        }.getOrNull()

        var idleChecks = 0
        var initialStartRequested = true
        try {
            coroutineScope {
                val networkJob = applicationContext.networkStateFlow()
                    .onEach { net ->
                        if (net.isOnline && translationManager.wakeWaitingNetworkJobs()) {
                            idleChecks = 0
                            if (!translationManager.isRunning) {
                                translationManager.translatorStart()
                            }
                        }
                    }
                    .launchIn(this)

                try {
                    while (!isStopped) {
                        if (wakeLock?.isHeld == false) {
                            runCatching { wakeLock.acquire(WAKE_LOCK_TIMEOUT_MS) }
                        }
                        val now = System.currentTimeMillis()
                        val translations = translationManager.queueState.value
                        val hasActiveChapters = translations.any {
                            it.status == Translation.State.TRANSLATING ||
                                (it.status == Translation.State.QUEUE && !isDeferredWaiting(it, now))
                        }
                        if (!translationManager.isRunning && (initialStartRequested || hasActiveChapters)) {
                            translationManager.translatorStart()
                            initialStartRequested = false
                        }

                        if (hasActiveChapters || translationManager.isRunning) {
                            idleChecks = 0
                        } else {
                            idleChecks++
                            if (idleChecks >= IDLE_CHECKS_BEFORE_FINISH) break
                        }
                        delay(STATUS_POLL_INTERVAL_MS)
                    }
                } finally {
                    networkJob.cancel()
                }
            }
        } finally {
            runCatching {
                if (wakeLock?.isHeld == true) wakeLock.release()
            }
            if (isStopped) {
                translationManager.translatorStopOnSystemInterruption()
                if (!translationManager.isPaused && translationManager.hasNonPausedResumableJobs()) {
                    scheduleDelayedResume(applicationContext, 3_000L, requireNetwork = false)
                }
            }
            translationManager.onTranslationWorkerFinished()
            notifier.dismissProgress()
        }
        return Result.success()
    }

    private fun isDeferredWaiting(translation: Translation, nowMs: Long): Boolean {
        val progress = translation.progress
        return when (progress.stage) {
            TranslationStage.WAITING_TRANSLATOR -> (progress.resumeAtMs ?: Long.MAX_VALUE) > nowMs
            TranslationStage.WAITING_NETWORK, TranslationStage.PAUSED -> true
            else -> false
        }
    }

    companion object {
        private const val TAG = "ChapterTranslator"
        private const val RESUME_TAG = "ChapterTranslatorResume"
        private const val WAKE_LOCK_TAG = "Nox:TranslationJob"
        private const val WAKE_LOCK_TIMEOUT_MS = 30L * 60L * 1000L
        private const val STATUS_POLL_INTERVAL_MS = 150L
        private const val IDLE_CHECKS_BEFORE_FINISH = 2

        fun start(context: Context) {
            val request = OneTimeWorkRequestBuilder<TranslationJob>()
                .addTag(TAG)
                .build()
            WorkManager.getInstance(context)
                .enqueueUniqueWork(TAG, ExistingWorkPolicy.KEEP, request)
        }

        fun scheduleDelayedResume(
            context: Context,
            delayMs: Long,
            requireNetwork: Boolean = false,
        ) {
            val builder = OneTimeWorkRequestBuilder<TranslationJob>()
                .addTag(RESUME_TAG)
                .setInitialDelay(delayMs.coerceAtLeast(2_000L), TimeUnit.MILLISECONDS)
            if (requireNetwork) {
                builder.setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build(),
                )
            }
            WorkManager.getInstance(context)
                .enqueueUniqueWork(RESUME_TAG, ExistingWorkPolicy.REPLACE, builder.build())
        }

        fun stop(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(TAG)
            WorkManager.getInstance(context).cancelUniqueWork(RESUME_TAG)
        }
    }
}
