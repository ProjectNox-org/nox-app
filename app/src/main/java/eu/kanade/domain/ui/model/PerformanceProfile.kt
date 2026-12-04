package eu.kanade.domain.ui.model

import android.app.ActivityManager
import android.content.Context

enum class PerformanceProfile {
    AUTO,
    MAX_PERFORMANCE,
    BALANCED,
    VISUAL_QUALITY,
    CUSTOM,
}

enum class BackgroundAnimationMode {
    DISABLED,
    REDUCED,
    FULL,
}

object DevicePerformanceTier {
    private const val ULTRA_LOW_RAM_THRESHOLD_BYTES = 2_048L * 1024L * 1024L // 2 GB

    @Volatile
    private var cachedIsEntryLevel: Boolean? = null

    fun isEntryLevelDevice(context: Context): Boolean {
        cachedIsEntryLevel?.let { return it }
        val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val isLowRam = activityManager?.isLowRamDevice == true
        val memInfo = ActivityManager.MemoryInfo()
        val totalMem = if (activityManager != null) {
            runCatching {
                activityManager.getMemoryInfo(memInfo)
                memInfo.totalMem
            }.getOrDefault(0L)
        } else {
            0L
        }
        val result = isLowRam || (totalMem in 1L..ULTRA_LOW_RAM_THRESHOLD_BYTES)
        cachedIsEntryLevel = result
        return result
    }

    fun resolveAnimationMode(
        profile: PerformanceProfile,
        customMode: BackgroundAnimationMode,
        animationsEnabled: Boolean,
        context: Context,
    ): BackgroundAnimationMode {
        if (!animationsEnabled) return BackgroundAnimationMode.DISABLED
        return when (profile) {
            PerformanceProfile.AUTO -> {
                if (isEntryLevelDevice(context)) BackgroundAnimationMode.DISABLED else BackgroundAnimationMode.REDUCED
            }
            PerformanceProfile.MAX_PERFORMANCE -> BackgroundAnimationMode.DISABLED
            PerformanceProfile.BALANCED -> BackgroundAnimationMode.REDUCED
            PerformanceProfile.VISUAL_QUALITY -> BackgroundAnimationMode.FULL
            PerformanceProfile.CUSTOM -> customMode
        }
    }

    /**
     * Resolves whether an explicitly user-selected custom GIF should animate.
     * Device tier classification (`AUTO`) or `MAX_PERFORMANCE` must never silently
     * freeze an explicit custom GIF into a static image; only explicit user actions
     * (disabling animations or choosing `CUSTOM` + `DISABLED`) stop it.
     */
    fun shouldAnimateCustomGif(
        profile: PerformanceProfile,
        customMode: BackgroundAnimationMode,
        animationsEnabled: Boolean,
    ): Boolean {
        if (!animationsEnabled) return false
        return !(profile == PerformanceProfile.CUSTOM && customMode == BackgroundAnimationMode.DISABLED)
    }

    fun customGifMaxDimensionPx(
        profile: PerformanceProfile,
        customMode: BackgroundAnimationMode,
        context: Context,
    ): Int {
        return when {
            profile == PerformanceProfile.VISUAL_QUALITY -> 1080
            profile == PerformanceProfile.CUSTOM && customMode == BackgroundAnimationMode.FULL -> 1080
            isEntryLevelDevice(context) || profile == PerformanceProfile.MAX_PERFORMANCE -> 720
            else -> 900
        }
    }

    fun shouldUseReducedImageCache(profile: PerformanceProfile, customReduced: Boolean, context: Context): Boolean {
        return when (profile) {
            PerformanceProfile.AUTO -> isEntryLevelDevice(context)
            PerformanceProfile.MAX_PERFORMANCE -> true
            PerformanceProfile.BALANCED -> isEntryLevelDevice(context)
            PerformanceProfile.VISUAL_QUALITY -> false
            PerformanceProfile.CUSTOM -> customReduced
        }
    }

    fun shouldUseLowConcurrency(profile: PerformanceProfile, customLowConcurrency: Boolean, context: Context): Boolean {
        return when (profile) {
            PerformanceProfile.AUTO -> isEntryLevelDevice(context)
            PerformanceProfile.MAX_PERFORMANCE -> true
            PerformanceProfile.BALANCED -> isEntryLevelDevice(context)
            PerformanceProfile.VISUAL_QUALITY -> false
            PerformanceProfile.CUSTOM -> customLowConcurrency
        }
    }
}
