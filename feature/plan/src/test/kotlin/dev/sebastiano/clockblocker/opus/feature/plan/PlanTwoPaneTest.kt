package dev.sebastiano.clockblocker.opus.feature.plan

import android.content.Context
import android.provider.Settings
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performCustomAccessibilityActionWithLabel
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import dev.sebastiano.clockblocker.opus.core.designsystem.theme.ClockblockTheme
import dev.sebastiano.clockblocker.opus.feature.plan.PlanFixtures.realPlan
import io.kotest.matchers.collections.shouldNotBeEmpty
import io.kotest.matchers.shouldBe
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Instant
import dev.sebastiano.clockblocker.opus.core.designsystem.R as DesignR

/**
 * Two-pane expanded (`w1280dp-h800dp-xhdpi`) behavioral journeys for [PlanContent] (`PLAN-48..59, 61..63`).
 * Grouped in one class with class-level `@Config` so Robolectric reuses one resource configuration.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [37], qualifiers = "w1280dp-h800dp-xhdpi")
class PlanTwoPaneTest {
    @get:Rule
    val compose = createComposeRule()

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @Before
    fun use24HourClock() {
        Settings.System.putString(context.contentResolver, Settings.System.TIME_12_24, "24")
    }

    private fun str(res: Int): String = context.getString(res)
    private fun scrollPastDay4() {
        val day4 = realPlan.days.first { it.index == 4 }
        compose.onNodeWithTag(PlanTags.Rail).performScrollToKey("rail-day-4-${day4.date}")
        repeat(3) { compose.onNodeWithTag(PlanTags.Rail).performTouchInput { swipeUp() } }
    }

    private fun hasStateDescription(value: String): SemanticsMatcher =
        SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, value)

    private fun lacksStateDescription(value: String): SemanticsMatcher =
        SemanticsMatcher("StateDescription != $value") { node ->
            !node.config.contains(SemanticsProperties.StateDescription) ||
                node.config[SemanticsProperties.StateDescription] != value
        }

    @Test
    fun `dayPicks tripSwitches and dayPicker cover PLAN-48 through PLAN-50 PLAN-55 PLAN-56 PLAN-58 PLAN-59 and PLAN-63`() {
        val mid = PlanFixtures.ready(PlanFixtures.MidAdaptation)
        val activeId = mid.moment.active!!.id
        val day4 = realPlan.days.first { it.index == 4 }
        val lastDay = realPlan.days.last()
        val inViewLabel = str(R.string.plan_strip_pill_in_view)
        val later = PlanFixtures.ready(PlanFixtures.MidAdaptation.plusSeconds(86_400L))
        val futureInstant = PlanFixtures.PreTrip.minusSeconds(10 * 86_400L)
        val futurePlan = realPlan.copy(tripId = "future-trip")
        val overlappingPlan = realPlan.copy(tripId = "overlapping-trip")

        var state by mutableStateOf(mid)
        compose.setContent {
            ClockblockTheme(dynamicColor = false, reduceMotion = true) {
                PlanContent(state, PlanActions())
            }
        }

        // PLAN-58: scrolling the rail by hand marks the day in view on the strip without picking it.
        compose.onNodeWithTag(PlanTags.dayPill(4)).assert(lacksStateDescription(inViewLabel))
        compose.onNodeWithTag(PlanTags.Rail).performScrollToKey("rail-day-4-${day4.date}")
        compose.onNodeWithTag(PlanTags.dayPill(4)).assert(hasStateDescription(inViewLabel)).assertIsNotSelected()
        compose.onNodeWithTag(PlanTags.dayPill(2)).assertIsSelected().assert(lacksStateDescription(inViewLabel))
        compose.onNodeWithTag(PlanTags.dayPill(3)).assert(lacksStateDescription(inViewLabel))

        // PLAN-59: scrolling the rail to the last day brings its pill back into view on the strip.
        compose.onNodeWithTag(PlanTags.Rail).performScrollToKey("rail-day-2-${realPlan.days.first { it.index == 2 }.date}")
        compose.onNodeWithTag(PlanTags.DayStrip).performTouchInput { swipeRight() }
        compose.onNodeWithTag(PlanTags.dayPill(lastDay.index)).assertIsNotDisplayed()
        compose.onNodeWithTag(PlanTags.Rail).performScrollToKey("rail-day-${lastDay.index}-${lastDay.date}")
        compose.onNodeWithTag(PlanTags.dayPill(lastDay.index)).assertIsDisplayed()

        // PLAN-63: toolbar day picker jumps to day 4.
        compose.onNodeWithTag(PlanTags.ToolbarDay).performClick()
        compose.onNodeWithTag(PlanTags.dayPick(4)).performClick()
        compose.onNodeWithTag(PlanTags.day(4)).assertIsDisplayed()

        // PLAN-48: picking a day on the strip also brings its rows up on the rail.
        compose.onNodeWithTag(PlanTags.dayPill(2)).performClick()
        compose.onNodeWithTag(PlanTags.dayPill(4)).performClick()
        compose.onNodeWithTag(PlanTags.day(4)).assertIsDisplayed()

        // PLAN-49: a day pick that goes live on its own brings the rail back to the Now row.
        compose.onNodeWithTag(PlanTags.dayPill(3)).performClick()
        scrollPastDay4()
        compose.runOnUiThread { state = later }
        compose.onNodeWithTag(PlanTags.block(later.moment.active!!.id)).assertIsDisplayed()

        // PLAN-50: a pick forgotten on a trip switch brings the rail back to the Now row.
        compose.runOnUiThread { state = mid }
        compose.waitForIdle()
        compose.onNodeWithTag(PlanTags.dayPill(4)).performClick()
        compose.onNodeWithTag(PlanTags.day(4)).assertIsDisplayed()
        compose.runOnUiThread { state = PlanFixtures.ready(PlanFixtures.MidAdaptation, plan = overlappingPlan) }
        compose.waitForIdle()
        compose.runOnUiThread { state = mid }
        compose.onNodeWithTag(PlanTags.block(activeId)).assertIsDisplayed()

        // PLAN-55: switching trips brings the rail to the shown trip's Now row.
        scrollPastDay4()
        compose.onNodeWithTag(PlanTags.block(activeId)).assertIsNotDisplayed()
        compose.runOnUiThread { state = PlanFixtures.ready(PlanFixtures.MidAdaptation, plan = overlappingPlan) }
        compose.onNodeWithTag(PlanTags.block(activeId)).assertIsDisplayed()
        scrollPastDay4()
        compose.runOnUiThread { state = mid }
        compose.onNodeWithTag(PlanTags.block(activeId)).assertIsDisplayed()

        // PLAN-56: switching to an unstarted trip starts its rail at the top.
        scrollPastDay4()
        compose.runOnUiThread { state = PlanFixtures.ready(futureInstant, plan = futurePlan) }
        compose.onNodeWithTag(PlanTags.day(futurePlan.days.first().index)).assertIsDisplayed()
    }

    @Test
    fun `dialScrub and unfoldEarlier cover PLAN-51 PLAN-52 and PLAN-54`() {
        val mid = PlanFixtures.ready(PlanFixtures.MidAdaptation)
        val activeId = mid.moment.active!!.id
        val next = mid.moment.upNext.first()

        var state by mutableStateOf(mid)
        compose.setContent {
            ClockblockTheme(dynamicColor = false, reduceMotion = true) {
                PlanContent(state, PlanActions())
            }
        }

        // PLAN-54: scrubbing to a row already in view leaves the rail still.
        compose.onNodeWithTag(PlanTags.block(activeId)).assertIsDisplayed()
        compose.onNodeWithTag(PlanTags.block(next.id)).assertIsDisplayed()
        val before = compose.onNodeWithTag(PlanTags.block(activeId)).getUnclippedBoundsInRoot()
        compose.onNodeWithTag(PlanTags.Dial)
            .performCustomAccessibilityActionWithLabel(str(DesignR.string.dial_action_next_block))
        compose.onNodeWithTag(PlanTags.block(activeId)).getUnclippedBoundsInRoot() shouldBe before
        compose.onNodeWithTag(PlanTags.Dial)
            .performCustomAccessibilityActionWithLabel(str(DesignR.string.dial_action_back_to_now))

        // PLAN-51: scrubbing brings an off-screen row under the dial's hand into view.
        scrollPastDay4()
        compose.onNodeWithTag(PlanTags.block(next.id)).assertIsNotDisplayed()
        compose.onNodeWithTag(PlanTags.Dial)
            .performCustomAccessibilityActionWithLabel(str(DesignR.string.dial_action_next_block))
        compose.onNodeWithTag(PlanTags.block(next.id)).assertIsDisplayed()

        // PLAN-52: scrubbing back into a folded earlier day unfolds it and shows an evening row.
        val day3Early = Instant.parse("2026-06-18T00:30:00Z")
        val day2End = Instant.parse("2026-06-18T00:00:00Z")
        val eveningIds = realPlan.allAdvice.filter { it.end == day2End }.map { it.id }
        eveningIds.shouldNotBeEmpty()
        compose.runOnUiThread { state = PlanFixtures.ready(day3Early) }
        val anyEvening = eveningIds.map { hasTestTag(PlanTags.block(it)) }.reduce { a, b -> a or b }
        compose.onAllNodes(anyEvening).assertCountEquals(0)
        repeat(2) {
            compose.onNodeWithTag(PlanTags.Dial)
                .performCustomAccessibilityActionWithLabel(str(DesignR.string.dial_action_previous_block))
        }
        compose.onAllNodes(anyEvening).onFirst().assertIsDisplayed()
    }

    @Test
    fun `withMotion scrub and pickToday cover PLAN-53 and PLAN-61`() {
        val mid = PlanFixtures.ready(PlanFixtures.MidAdaptation)
        val activeId = mid.moment.active!!.id
        val next = mid.moment.upNext.first()

        compose.setContent {
            ClockblockTheme(dynamicColor = false, reduceMotion = false) {
                PlanContent(mid, PlanActions())
            }
        }

        // PLAN-53: with motion on, scrubbing glides the row under the hand into view.
        scrollPastDay4()
        compose.onNodeWithTag(PlanTags.block(next.id)).assertIsNotDisplayed()
        compose.onNodeWithTag(PlanTags.Dial)
            .performCustomAccessibilityActionWithLabel(str(DesignR.string.dial_action_next_block))
        compose.waitForIdle()
        compose.onNodeWithTag(PlanTags.block(next.id)).assertIsDisplayed()

        // PLAN-61: with motion on, picking today again brings the Now row back.
        compose.onNodeWithTag(PlanTags.dayPill(4)).performClick()
        compose.waitForIdle()
        compose.onNodeWithTag(PlanTags.day(4)).assertIsDisplayed()
        compose.onNodeWithTag(PlanTags.dayPill(2)).performClick()
        compose.waitForIdle()
        compose.onNodeWithTag(PlanTags.block(activeId)).assertIsDisplayed()
    }

    @Test
    fun `PLAN-57 shown trip rail position survives recreation`() {
        val restoration = StateRestorationTester(compose)
        val mid = PlanFixtures.ready(PlanFixtures.MidAdaptation)
        val futureInstant = PlanFixtures.PreTrip.minusSeconds(10 * 86_400L)
        val futurePlan = realPlan.copy(tripId = "future-trip")
        val day4 = futurePlan.days.first { it.index == 4 }
        var state by mutableStateOf(mid)

        restoration.setContent {
            ClockblockTheme(dynamicColor = false, reduceMotion = true) {
                PlanContent(state, PlanActions())
            }
        }

        compose.runOnUiThread { state = PlanFixtures.ready(futureInstant, plan = futurePlan) }
        compose.onNodeWithTag(PlanTags.Rail).performScrollToKey("rail-day-4-${day4.date}")
        compose.onNodeWithTag(PlanTags.day(futurePlan.days.first().index)).assertIsNotDisplayed()
        compose.onNodeWithTag(PlanTags.day(4)).assertIsDisplayed()

        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithTag(PlanTags.day(4)).assertIsDisplayed()
    }

    @Test
    fun `PLAN-62 day picked in one pane is followed by rail once two panes appear`() {
        val mid = PlanFixtures.ready(PlanFixtures.MidAdaptation)
        var width by mutableStateOf(400.dp)
        compose.setContent {
            ClockblockTheme(dynamicColor = false, reduceMotion = true) {
                Box(Modifier.width(width)) {
                    PlanContent(mid, PlanActions())
                }
            }
        }

        compose.onNodeWithTag(PlanTags.dayPill(4)).performClick()
        compose.runOnUiThread { width = 1280.dp }
        compose.onNodeWithTag(PlanTags.day(4)).assertIsDisplayed()
    }
}
