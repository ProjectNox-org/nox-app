package eu.kanade.domain.ui.model

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Guarantees that automatic performance tiers (`AUTO`, `MAX_PERFORMANCE`, `BALANCED`)
 * never silently freeze an explicitly user-selected custom GIF into a static image.
 */
class CustomGifPolicyTest {

    @Test
    fun `custom GIF remains animated under AUTO, MAX_PERFORMANCE, BALANCED, and VISUAL_QUALITY`() {
        for (profile in listOf(
            PerformanceProfile.AUTO,
            PerformanceProfile.MAX_PERFORMANCE,
            PerformanceProfile.BALANCED,
            PerformanceProfile.VISUAL_QUALITY,
        )) {
            assertTrue(
                DevicePerformanceTier.shouldAnimateCustomGif(
                    profile = profile,
                    customMode = BackgroundAnimationMode.DISABLED,
                    animationsEnabled = true,
                ),
                "Profile $profile should not silently freeze user-selected GIF",
            )
        }
    }

    @Test
    fun `custom GIF pauses only when explicitly disabled by the user`() {
        assertFalse(
            DevicePerformanceTier.shouldAnimateCustomGif(
                profile = PerformanceProfile.AUTO,
                customMode = BackgroundAnimationMode.FULL,
                animationsEnabled = false,
            ),
        )
        assertFalse(
            DevicePerformanceTier.shouldAnimateCustomGif(
                profile = PerformanceProfile.CUSTOM,
                customMode = BackgroundAnimationMode.DISABLED,
                animationsEnabled = true,
            ),
        )
        assertTrue(
            DevicePerformanceTier.shouldAnimateCustomGif(
                profile = PerformanceProfile.CUSTOM,
                customMode = BackgroundAnimationMode.REDUCED,
                animationsEnabled = true,
            ),
        )
    }
}
