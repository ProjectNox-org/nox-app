package eu.kanade.tachiyomi.ui.navigation

import androidx.navigationevent.DirectNavigationEventInput
import androidx.navigationevent.NavigationEvent
import androidx.navigationevent.NavigationEventDispatcher
import androidx.navigationevent.NavigationEventHandler
import androidx.navigationevent.NavigationEventInfo
import org.junit.jupiter.api.Assertions.assertDoesNotThrow
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * Regression test for Android 16 (API 36) Predictive Back crash:
 * `IllegalStateException: This input is not added to any dispatcher.`
 * triggered when a late `onBackStarted` / `onBackProgressed` arrives after
 * the input has been removed from its [NavigationEventDispatcher].
 */
class NavigationEventBackLifecycleTest {

    private object TestInfo : NavigationEventInfo()

    @Test
    fun `late back events after removing input from dispatcher do not throw`() {
        val dispatcher = NavigationEventDispatcher()
        val input = DirectNavigationEventInput()
        var completedCount = 0
        val handler = object : NavigationEventHandler<TestInfo>(
            initialInfo = TestInfo,
            isBackEnabled = true,
        ) {
            override fun onBackCompleted() {
                completedCount++
            }
        }

        dispatcher.addHandler(handler)
        dispatcher.addInput(input)

        val event = NavigationEvent(
            touchX = 10f,
            touchY = 200f,
            progress = 0.25f,
            swipeEdge = NavigationEvent.EDGE_LEFT,
        )

        input.backStarted(event)
        input.backProgressed(event)
        input.backCompleted()
        assertEquals(1, completedCount)

        // Simulate component/activity detachment while platform dispatcher delivers queued callbacks.
        dispatcher.removeInput(input)

        assertDoesNotThrow {
            input.backStarted(event)
            input.backProgressed(event)
            input.backCancelled()
            input.backCompleted()
        }
        assertEquals(1, completedCount)
    }

    @Test
    fun `back events sent before attaching input do not throw`() {
        val input = DirectNavigationEventInput()
        val event = NavigationEvent(
            touchX = 0f,
            touchY = 100f,
            progress = 0.1f,
            swipeEdge = NavigationEvent.EDGE_LEFT,
        )

        assertDoesNotThrow {
            input.backStarted(event)
            input.backProgressed(event)
            input.backCancelled()
            input.backCompleted()
        }
    }
}
