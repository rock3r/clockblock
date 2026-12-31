package dev.sebastiano.clockblocker.opus.e2e

import android.util.Log
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.compose.ui.test.swipe
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.sebastiano.clockblocker.opus.core.designsystem.globe.GlobeTags
import dev.sebastiano.clockblocker.opus.feature.plan.PlanTags
import org.junit.Test
import org.junit.runner.RunWith

/**
 * End-to-end globe gesture flow (`E2E-GLOBE-01..05`) on device/emulator using virtual event times
 * (`performTouchInput` + `advanceEventTime`) and condition waits with zero real sleeps.
 */
@RunWith(AndroidJUnit4::class)
class GlobeGesturesTest : ClockblockE2eTest() {

    @Test
    fun pinchDragFlingAndFullScreenGlobe() {
        // E2E-GLOBE-01: Seed onboarded profile + active trip and launch via deep link.
        seedOnboarded()
        val active = graph.seedTripWithActiveAdvice()
        launch(deepLink = "clockblock://plan/${active.trip.id}")
        awaitTag(PlanTags.NowCard, LongTimeoutMillis)

        // E2E-GLOBE-02: Staggered two-finger spread on the dial opens the world.
        awaitTag(PlanTags.Dial).performTouchInput {
            var p0 = centerLeft + Offset(30f, 0f)
            var p1 = centerRight - Offset(30f, 0f)
            down(0, p0)
            advanceEventTime(40L)
            down(1, p1)
            val step = (width / 3f - 30f).coerceAtLeast(16f) / 8f
            repeat(8) {
                advanceEventTime(16L)
                p0 += Offset(-step, 0f)
                p1 += Offset(step, 0f)
                moveTo(0, p0)
                moveTo(1, p1)
            }
            up(0)
            up(1)
        }
        awaitTag(PlanTags.World)
        awaitTag(PlanTags.WorldCaption).assertIsDisplayed()

        // E2E-GLOBE-03: Reset gfxinfo, drag & fling the globe, log frame stats, and recentre.
        shell("dumpsys gfxinfo ${context.packageName} reset")
        awaitTag(PlanTags.WorldGlobe).performTouchInput {
            swipe(
                start = center + Offset(-width * 0.25f, 0f),
                end = center + Offset(width * 0.25f, 0f),
                durationMillis = 120L,
            )
            advanceEventTime(60L)
            swipe(
                start = center + Offset(width * 0.2f, -height * 0.1f),
                end = center + Offset(-width * 0.25f, height * 0.1f),
                durationMillis = 80L,
            )
        }
        compose.waitForIdle()
        logFrameStats("inline_globe_drag_fling")
        awaitTag(GlobeTags.Recentre).performClick()

        // E2E-GLOBE-04: Open full-screen overlay, pinch-zoom out & drag, log frame stats, and press Back.
        awaitTag(PlanTags.WorldFullScreen).performClick()
        awaitTag(PlanTags.WorldOverlay).assertIsDisplayed()
        shell("dumpsys gfxinfo ${context.packageName} reset")
        awaitTag(PlanTags.WorldOverlayGlobe).performTouchInput {
            val spread = minOf(width, height) * 0.3f
            pinch(
                start0 = center - Offset(40f, 0f),
                end0 = center - Offset(spread, 0f),
                start1 = center + Offset(40f, 0f),
                end1 = center + Offset(spread, 0f),
                durationMillis = 240L,
            )
            advanceEventTime(60L)
            swipe(
                start = center,
                end = center + Offset(width * 0.2f, height * 0.1f),
                durationMillis = 180L,
            )
        }
        compose.waitForIdle()
        logFrameStats("fullscreen_globe_pinch_drag")
        device.pressBack()
        awaitGone(PlanTags.WorldOverlay)

        // E2E-GLOBE-05: Pinch two fingers inward on World to return to the dial.
        awaitTag(PlanTags.World).performTouchInput {
            val spread = minOf(width, height) * 0.35f
            pinch(
                start0 = center - Offset(spread, 0f),
                end0 = center - Offset(20f, 0f),
                start1 = center + Offset(spread, 0f),
                end1 = center + Offset(20f, 0f),
                durationMillis = 240L,
            )
        }
        awaitGone(PlanTags.World)
        awaitTag(PlanTags.Dial).assertIsDisplayed()
    }

    private fun logFrameStats(label: String) {
        val output = shell("dumpsys gfxinfo ${context.packageName}")
        val summary = output.lineSequence()
            .filter {
                it.startsWith("Total frames rendered:") ||
                    it.startsWith("Janky frames:") ||
                    it.startsWith("50th percentile:") ||
                    it.startsWith("90th percentile:") ||
                    it.startsWith("95th percentile:") ||
                    it.startsWith("99th percentile:")
            }
            .joinToString(" | ")
        Log.i(Tag, "[$label] ${summary.ifBlank { "no frame stats reported" }}")
    }

    private companion object {
        const val Tag = "GlobeGesturesTest"
    }
}
