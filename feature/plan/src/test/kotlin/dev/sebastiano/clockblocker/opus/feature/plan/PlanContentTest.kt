package dev.sebastiano.clockblocker.opus.feature.plan

import android.content.Context
import android.provider.Settings
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertContentDescriptionContains
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performCustomAccessibilityActionWithLabel
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import dev.sebastiano.clockblocker.opus.core.designsystem.advice.labelRes
import dev.sebastiano.clockblocker.opus.core.designsystem.theme.ClockblockTheme
import dev.sebastiano.clockblocker.opus.core.model.Advice
import dev.sebastiano.clockblocker.opus.core.model.AdviceOutcome
import dev.sebastiano.clockblocker.opus.core.model.AdviceReason
import dev.sebastiano.clockblocker.opus.core.model.AdviceType
import dev.sebastiano.clockblocker.opus.feature.plan.PlanFixtures.realPlan
import io.kotest.matchers.collections.shouldContainExactly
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
 * Compact-phone (`w400dp-h880dp-xhdpi`) behavioral journeys for [PlanContent] (`PLAN-01..29, 31, 32, 40, 60`),
 * consolidated to minimize full-screen Robolectric Compose tree boots while resetting state cleanly between checks.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [37], qualifiers = "w400dp-h880dp-xhdpi")
class PlanContentTest {
    @get:Rule
    val compose = createComposeRule()

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @Before
    fun use24HourClock() {
        Settings.System.putString(context.contentResolver, Settings.System.TIME_12_24, "24")
    }

    private fun str(res: Int, vararg args: Any): String = context.getString(res, *args)
    private fun designStr(res: Int): String = context.getString(res)
    private fun inNowCard(text: String, substring: Boolean = false) =
        hasAnyAncestor(hasTestTag(PlanTags.NowCard)) and hasText(text, substring = substring)

    private fun hasShape(shape: RoundedCornerShape): SemanticsMatcher =
        SemanticsMatcher.expectValue(SemanticsProperties.Shape, shape)

    @Test
    fun `outcomes nowCard and railBasics cover PLAN-01 through PLAN-09`() {
        val mid = PlanFixtures.ready(PlanFixtures.MidAdaptation)
        val activeId = mid.moment.active!!.id
        val next = mid.moment.upNext.first()
        val logged = mutableListOf<Pair<String, AdviceOutcome>>()
        val undone = mutableListOf<Pair<String, AdviceOutcome?>>()
        val snoozed = mutableListOf<String>()

        var state by mutableStateOf<PlanUiState>(
            PlanFixtures.ready(PlanFixtures.MidAdaptation, outcomes = mapOf(activeId to AdviceOutcome.Skipped)),
        )
        val actions = PlanActions(
            onLog = { id, outcome -> logged += id to outcome },
            onUndo = { id, prev -> undone += id to prev },
            onSnooze = { id -> snoozed += id },
        )

        compose.setContent {
            ClockblockTheme(dynamicColor = false, reduceMotion = true) {
                PlanContent(state, actions)
            }
        }

        // PLAN-05 & PLAN-01: Undo restores prior outcome (Skipped); Done logs active block and shows snackbar.
        compose.onNodeWithTag(PlanTags.Done).performClick()
        logged shouldContainExactly listOf(activeId to AdviceOutcome.Done)
        compose.onNodeWithText(str(R.string.plan_logged_done)).assertExists()
        compose.onNodeWithText(str(R.string.plan_undo)).performClick()
        undone shouldContainExactly listOf(activeId to AdviceOutcome.Skipped)

        // Reset outcomes cleanly for split-button menu outcomes.
        logged.clear()
        undone.clear()
        compose.runOnUiThread { state = mid }

        // PLAN-02: Skipped via split button menu.
        compose.onNodeWithTag(PlanTags.MoreOutcomes).performClick()
        compose.onNodeWithTag(PlanTags.Skipped).performClick()
        logged shouldContainExactly listOf(activeId to AdviceOutcome.Skipped)

        // PLAN-03: Can't do this via split button menu.
        logged.clear()
        compose.onNodeWithTag(PlanTags.MoreOutcomes).performClick()
        compose.onNodeWithTag(PlanTags.CantDo).performClick()
        logged shouldContainExactly listOf(activeId to AdviceOutcome.CantDo)
        compose.onNodeWithText(str(R.string.plan_logged_cant)).assertExists()

        // PLAN-04: Snooze via split button menu.
        compose.onNodeWithTag(PlanTags.MoreOutcomes).performClick()
        compose.onNodeWithTag(PlanTags.Snooze).performClick()
        snoozed shouldContainExactly listOf(activeId)
        compose.onNodeWithText(str(R.string.plan_snoozed)).assertExists()

        // PLAN-07: Why opens explanation sheet from Now card.
        compose.onNodeWithTag(PlanTags.NowWhy).performClick()
        compose.onNodeWithTag(PlanTags.WhySheet).assertIsDisplayed()
        compose.onNode(hasAnyAncestor(hasTestTag(PlanTags.WhySheet)) and hasText(str(R.string.plan_why_how))).assertExists()
        compose.onNodeWithTag(PlanTags.WhySheet).performTouchInput {
            swipe(start = Offset(centerX, centerY), end = Offset(centerX, bottom + 300f), durationMillis = 150)
        }
        compose.onNodeWithTag(PlanTags.WhySheet).assertDoesNotExist()

        // PLAN-08: tapping a rail block opens its explanation sheet.
        val nextDay = realPlan.days.first { d -> d.advice.any { it.id == next.id } }
        val rail = compose.onNodeWithTag(PlanTags.Rail)
        rail.performScrollToKey("rail-block-${nextDay.index}-${next.id}")
        val viewport = rail.fetchSemanticsNode().boundsInRoot
        val blockBounds = compose.onNodeWithTag(PlanTags.block(next.id)).fetchSemanticsNode().boundsInRoot
        val dy = blockBounds.center.y - viewport.center.y
        if (kotlin.math.abs(dy) > 1f) {
            rail.performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.ScrollBy) { it(0f, dy) }
        }
        compose.onNodeWithTag(PlanTags.block(next.id)).performClick()
        compose.onNodeWithTag(PlanTags.WhySheet).assertIsDisplayed()
        compose.onNodeWithTag(PlanTags.WhySheet).performTouchInput {
            swipe(start = Offset(centerX, centerY), end = Offset(centerX, bottom + 300f), durationMillis = 150)
        }
        compose.onNodeWithTag(PlanTags.WhySheet).assertDoesNotExist()

        // PLAN-09: nested melatonin chip keeps its dose in the rail.
        val melatonin = Advice(
            id = "melatonin-test",
            type = AdviceType.Melatonin,
            start = Instant.parse("2026-06-17T11:00:00Z"),
            end = Instant.parse("2026-06-17T11:00:00Z"),
            reason = AdviceReason.MelatoninDelays,
            detail = "0.5 mg",
        )
        val enclosing = realPlan.days.first { day ->
            day.advice.any { it.type == AdviceType.SeeBrightLight && !melatonin.start.isBefore(it.start) && melatonin.start.isBefore(it.end) }
        }
        val augmentedPlan = realPlan.copy(
            days = realPlan.days.map { if (it == enclosing) it.copy(advice = it.advice + melatonin) else it },
        )
        compose.runOnUiThread { state = PlanFixtures.ready(PlanFixtures.MidAdaptation, plan = augmentedPlan) }
        val rows = buildRailRows(augmentedPlan.railDays(PlanFixtures.MidAdaptation, emptyMap()), PlanFixtures.MidAdaptation, showEarlier = true)
        val parentRow = rows.filterIsInstance<RailRow.Block>().first { row -> row.children.any { it.advice.id == "melatonin-test" } }
        compose.onNodeWithTag(PlanTags.Rail).performScrollToKey(parentRow.key)
        compose.onNodeWithTag(PlanTags.block("melatonin-test"), useUnmergedTree = true)
            .assertContentDescriptionContains("0.5 mg", substring = true)

        // PLAN-06: concurrent block gets its own labelled row on the Now card.
        val inFlight = PlanFixtures.ready(PlanFixtures.InFlight)
        val also = inFlight.moment.concurrent.first()
        compose.runOnUiThread { state = inFlight }
        compose.onNodeWithTag(PlanTags.Rail).performScrollToIndex(0)
        compose.onNodeWithTag(PlanTags.alsoNow(also.type.name))
            .assertContentDescriptionContains(str(R.string.plan_also_now, str(also.type.labelRes)), substring = true)
    }

    @Test
    fun `dayStrip selection expiry and tripSwitches cover PLAN-10 through PLAN-18 and PLAN-60`() {
        val mid = PlanFixtures.ready(PlanFixtures.MidAdaptation)
        val nowUpper = str(R.string.plan_now).uppercase()
        val previewDay3Upper = str(R.string.plan_previewing_day, "Day 3", "11:00").uppercase()
        val inViewLabel = str(R.string.plan_strip_pill_in_view)
        val day4 = realPlan.days.first { it.index == 4 }

        var state by mutableStateOf(mid)
        compose.setContent {
            ClockblockTheme(dynamicColor = false, reduceMotion = true) {
                PlanContent(state, PlanActions())
            }
        }

        // PLAN-11: TalkBack description on today's pill includes Day 2, today, and body.
        compose.onNodeWithTag(PlanTags.dayPill(2))
            .assertContentDescriptionContains("Day 2", substring = true)
            .assertContentDescriptionContains("today", substring = true)
            .assertContentDescriptionContains("body", substring = true)

        // PLAN-10: pill clips ripple to current shape (34.dp selected, 16.dp unselected).
        compose.onNodeWithTag(PlanTags.dayPill(2)).assertIsSelected().assert(hasShape(RoundedCornerShape(34.dp)))
        compose.onNodeWithTag(PlanTags.dayPill(3)).assertIsNotSelected().assert(hasShape(RoundedCornerShape(16.dp)))

        // PLAN-12: picking Day 3 previews it at 11:00 and removes NOW; Day 2 restores live.
        compose.onNodeWithTag(PlanTags.dayPill(3)).performClick()
        compose.onNodeWithTag(PlanTags.dayPill(3)).assertIsSelected().assert(hasShape(RoundedCornerShape(34.dp)))
        compose.onNodeWithTag(PlanTags.dayPill(2)).assertIsNotSelected().assert(hasShape(RoundedCornerShape(16.dp)))
        compose.onNode(inNowCard(previewDay3Upper)).assertExists()
        compose.onNode(inNowCard(nowUpper)).assertDoesNotExist()
        compose.onNodeWithTag(PlanTags.dayPill(2)).performClick()
        compose.onNode(inNowCard(nowUpper)).assertExists()

        // PLAN-13: picking a day resets the dial's scrub so dial and Now card agree.
        compose.onNodeWithTag(PlanTags.Dial)
            .performCustomAccessibilityActionWithLabel(designStr(DesignR.string.dial_action_next_block))
        compose.onNodeWithTag(PlanTags.dayPill(3)).performClick()
        compose.onNodeWithTag(PlanTags.Dial)
            .assertContentDescriptionContains("11:00 local", substring = true)

        // PLAN-14: a day picked on one trip does not carry over when switching trips.
        compose.runOnUiThread { state = PlanFixtures.ready(PlanFixtures.MidAdaptation, plan = realPlan.copy(tripId = "other-trip")) }
        compose.onNode(inNowCard(nowUpper)).assertExists()
        compose.onNodeWithTag(PlanTags.dayPill(2)).assertIsSelected()
        compose.onNodeWithTag(PlanTags.dayPill(3)).assertIsNotSelected()

        // PLAN-16: a picked day that becomes today goes live for good.
        compose.runOnUiThread { state = mid }
        compose.onNodeWithTag(PlanTags.dayPill(3)).performClick()
        compose.onNode(inNowCard(nowUpper)).assertDoesNotExist()
        compose.runOnUiThread { state = PlanFixtures.ready(PlanFixtures.MidAdaptation.plusSeconds(86_400L)) }
        compose.onNode(inNowCard(nowUpper)).assertExists()
        compose.runOnUiThread { state = PlanFixtures.ready(PlanFixtures.MidAdaptation.plusSeconds(2 * 86_400L)) }
        compose.onNode(inNowCard(previewDay3Upper)).assertDoesNotExist()
        compose.onNodeWithTag(PlanTags.dayPill(3)).assertIsNotSelected()

        // PLAN-17: future pick expires when jumped past; past pick stays when clock advances 1 h.
        compose.runOnUiThread { state = mid }
        compose.onNodeWithTag(PlanTags.dayPill(3)).performClick()
        compose.runOnUiThread { state = PlanFixtures.ready(PlanFixtures.MidAdaptation.plusSeconds(2 * 86_400L)) }
        compose.onNode(inNowCard(nowUpper)).assertExists()
        compose.onNodeWithTag(PlanTags.dayPill(3)).assertIsNotSelected()
        compose.onNodeWithTag(PlanTags.dayPill(3)).performClick()
        compose.onNodeWithTag(PlanTags.dayPill(3)).assertIsSelected()
        compose.onNode(inNowCard(nowUpper)).assertDoesNotExist()
        compose.runOnUiThread { state = PlanFixtures.ready(PlanFixtures.MidAdaptation.plusSeconds(2 * 86_400L + 3_600L)) }
        compose.onNodeWithTag(PlanTags.dayPill(3)).assertIsSelected()
        compose.onNode(inNowCard(nowUpper)).assertDoesNotExist()

        // PLAN-18: pick does not come back when switching trip A -> B -> A.
        compose.runOnUiThread { state = mid }
        compose.onNodeWithTag(PlanTags.dayPill(2)).performClick() // clear past pick first
        compose.onNodeWithTag(PlanTags.dayPill(3)).performClick()
        compose.onNode(inNowCard(nowUpper)).assertDoesNotExist()
        compose.runOnUiThread { state = PlanFixtures.ready(PlanFixtures.MidAdaptation, plan = realPlan.copy(tripId = "overlapping-trip")) }
        compose.onNode(inNowCard(nowUpper)).assertExists()
        compose.runOnUiThread { state = mid }
        compose.onNode(inNowCard(nowUpper)).assertExists()
        compose.onNodeWithTag(PlanTags.dayPill(3)).assertIsNotSelected()

        // PLAN-15: new unstarted current trip starts its day strip from the first day.
        val lastIndex = realPlan.days.last().index
        compose.onNodeWithTag(PlanTags.DayStrip).performScrollToKey(lastIndex)
        compose.onNodeWithTag(PlanTags.dayPill(lastIndex)).performClick()
        compose.runOnUiThread {
            state = PlanFixtures.ready(Instant.parse("2026-06-01T12:00:00Z"), plan = realPlan.copy(tripId = "next-trip"))
        }
        compose.onNodeWithTag(PlanTags.dayPill(realPlan.days.first().index)).assertIsDisplayed()

        // PLAN-60: one pane — scrolling the rail never marks a day pill with plan_strip_pill_in_view.
        compose.runOnUiThread { state = mid }
        compose.onNodeWithTag(PlanTags.Rail).performScrollToKey("rail-day-4-${day4.date}")
        compose.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, inViewLabel)).assertCountEquals(0)
    }

    @Test
    fun `dialScrub toolbar resize and headerInfo cover PLAN-19 through PLAN-22 PLAN-31 and PLAN-32`() {
        val mid = PlanFixtures.ready(PlanFixtures.MidAdaptation)
        val nowUpper = str(R.string.plan_now).uppercase()
        val previewPrefixUpper = str(R.string.plan_previewing, "").uppercase()
        val day2 = realPlan.days.first { it.index == 2 }

        var state by mutableStateOf(mid)
        var boxHeight by mutableStateOf(880.dp)
        compose.setContent {
            ClockblockTheme(dynamicColor = false, reduceMotion = true) {
                Box(Modifier.size(400.dp, boxHeight)) {
                    PlanContent(state, PlanActions())
                }
            }
        }

        // PLAN-32: spelled-out IATA codes, subtitle without body shift, omitted for blank code.
        compose.onNodeWithContentDescription("From S F O to L H R").assertExists()
        compose.onNodeWithText("Day 2 \u00B7 Adapting").assertExists()
        compose.onNodeWithText("body 3\u00BD h behind", substring = true).assertDoesNotExist()
        val plainOriginTrip = PlanFixtures.trip.copy(
            legs = PlanFixtures.trip.legs.mapIndexed { i, leg ->
                if (i == 0) leg.copy(origin = leg.origin.copy(code = "")) else leg
            },
        )
        compose.runOnUiThread { state = PlanFixtures.ready(PlanFixtures.MidAdaptation, trip = plainOriginTrip) }
        compose.onNodeWithContentDescription("From S F O to L H R").assertDoesNotExist()
        compose.onNodeWithContentDescription("From S A N to L H R").assertDoesNotExist()
        compose.runOnUiThread { state = mid }

        // PLAN-31: next action countdown, unaffected by day preview, date when >24 h away, absent after last.
        compose.onNodeWithTag(PlanTags.NextAction)
            .assertIsDisplayed()
            .assertContentDescriptionContains("in 2 h 30 min", substring = true)
            .assertContentDescriptionContains("13:30", substring = true)
            .assertContentDescriptionContains("Los Angeles", substring = true)
        compose.onNodeWithTag(PlanTags.dayPill(4)).performClick()
        compose.onNodeWithTag(PlanTags.NextAction)
            .assertContentDescriptionContains("in 2 h 30 min", substring = true)
        compose.onNodeWithTag(PlanTags.dayPill(2)).performClick()
        compose.runOnUiThread { state = PlanFixtures.ready(Instant.parse("2026-06-10T16:00:00Z")) }
        compose.onNodeWithTag(PlanTags.NextAction)
            .assertIsDisplayed()
            .assertContentDescriptionContains("Thu 11 Jun 20:00", substring = true)
            .assertContentDescriptionContains("04:00 London +1", substring = true)
        compose.runOnUiThread { state = PlanFixtures.ready(Instant.parse("2026-06-24T12:00:00Z")) }
        compose.onNodeWithTag(PlanTags.NextAction).assertDoesNotExist()
        compose.runOnUiThread { state = mid }

        // PLAN-19 & PLAN-20: scrubbing dial previews moment, keeps dial displayed on one pane, back to now restores NOW.
        compose.onNode(inNowCard(nowUpper)).assertExists()
        compose.onNodeWithTag(PlanTags.Dial)
            .performCustomAccessibilityActionWithLabel(designStr(DesignR.string.dial_action_next_block))
        compose.onNode(inNowCard(previewPrefixUpper, substring = true)).assertExists()
        compose.onNode(inNowCard(nowUpper)).assertDoesNotExist()
        compose.onNodeWithTag(PlanTags.Dial).assertIsDisplayed()
        compose.onNodeWithTag(PlanTags.Dial)
            .performCustomAccessibilityActionWithLabel(designStr(DesignR.string.dial_action_back_to_now))
        compose.onNode(inNowCard(nowUpper)).assertExists()

        // PLAN-22: floating toolbar follows NowCard when resize reorders hero.
        compose.onNodeWithTag(PlanTags.Toolbar).assertDoesNotExist()
        compose.runOnUiThread { boxHeight = 700.dp }
        compose.onNodeWithTag(PlanTags.NowCard).assertIsNotDisplayed()
        compose.onNodeWithTag(PlanTags.Toolbar).assertExists()
        compose.runOnUiThread { boxHeight = 880.dp }

        // PLAN-21: toolbar appears past NowCard, hides while reading on, returns at end, survives gentle downward drag.
        compose.onNodeWithTag(PlanTags.Rail).performScrollToKey("rail-day-2-${day2.date}")
        compose.onNodeWithTag(PlanTags.Toolbar).assertIsDisplayed()
        compose.onNodeWithTag(PlanTags.Rail).performTouchInput {
            swipe(start = Offset(centerX, centerY + 150f), end = Offset(centerX, centerY - 150f), durationMillis = 150)
        }
        compose.onNodeWithTag(PlanTags.Toolbar).assertDoesNotExist()
        repeat(15) {
            compose.onNodeWithTag(PlanTags.Rail).performTouchInput { swipeUp() }
        }
        compose.onNodeWithTag(PlanTags.Toolbar).assertIsDisplayed()
        compose.mainClock.advanceTimeBy(1_000L)
        compose.onNodeWithTag(PlanTags.Rail).performTouchInput {
            swipe(start = Offset(centerX, centerY - 20f), end = Offset(centerX, centerY + 20f), durationMillis = 500)
        }
        compose.onNodeWithTag(PlanTags.Toolbar).assertIsDisplayed()
    }

    @Test
    fun `states loader celebration and overflow cover PLAN-23 and PLAN-25 through PLAN-29`() {
        compose.mainClock.autoAdvance = false
        var newTrips = 0
        var openTrips = 0
        var edits = 0
        var exports = 0
        var celebrations = 0
        var state by mutableStateOf<PlanUiState>(PlanUiState.Loading)
        val actions = PlanActions(
            onNewTrip = { newTrips++ },
            onOpenTrips = { openTrips++ },
            onEditTrip = { edits++ },
            onExportCalendar = { exports++ },
            onCelebrationShown = { celebrations++ },
        )

        compose.setContent {
            ClockblockTheme(dynamicColor = false, reduceMotion = true) {
                PlanContent(state, actions)
            }
        }

        // PLAN-28: fast load never flashes the loader.
        compose.mainClock.advanceTimeByFrame()
        compose.onNodeWithTag(PlanTags.Loading).assertDoesNotExist()
        compose.mainClock.advanceTimeBy(LoaderShowDelayMillis + 100L)
        compose.onNodeWithTag(PlanTags.Loading).assertIsDisplayed()
        compose.mainClock.autoAdvance = true

        // PLAN-26: NoPlan offers to plan a trip.
        compose.runOnUiThread { state = PlanUiState.NoPlan(missing = false) }
        compose.onNodeWithTag(PlanTags.NewTrip).performClick()
        newTrips shouldBe 1

        // PLAN-27: NoPlan with past trips links to Trips.
        compose.runOnUiThread { state = PlanUiState.NoPlan(missing = false, pastTripCount = 2) }
        compose.onNodeWithText(context.resources.getQuantityString(R.plurals.plan_empty_past_body, 2, 2)).assertIsDisplayed()
        compose.onNodeWithTag(PlanTags.OpenTrips).performClick()
        openTrips shouldBe 1

        // PLAN-25: night-safe shows its chip.
        compose.runOnUiThread { state = PlanFixtures.ready(PlanFixtures.Evening, nightSafe = true) }
        compose.onNodeWithTag(PlanTags.NightSafeChip).assertIsDisplayed()

        // PLAN-29: overflow menu exposes Edit and Export actions.
        compose.onNodeWithTag(PlanTags.Overflow).performClick()
        compose.onNodeWithTag(PlanTags.MenuEdit).performClick()
        compose.onNodeWithTag(PlanTags.Overflow).performClick()
        compose.onNodeWithTag(PlanTags.MenuExport).performClick()
        edits shouldBe 1
        exports shouldBe 1

        // PLAN-23: celebration is dismissed once and reported.
        compose.runOnUiThread { state = PlanFixtures.ready(PlanFixtures.Adapted, celebrate = true) }
        compose.onNodeWithTag(PlanTags.Celebration).assertIsDisplayed()
        compose.onNodeWithTag(PlanTags.CelebrationDismiss).performClick()
        compose.onNodeWithTag(PlanTags.Celebration).assertDoesNotExist()
        celebrations shouldBe 1
    }

    @Test
    fun `withMotion celebrationWait and expiredPickSkyFade cover PLAN-24 and PLAN-40`() {
        compose.mainClock.autoAdvance = false
        var state by mutableStateOf<PlanUiState>(PlanFixtures.ready(PlanFixtures.Adapted, celebrate = true))
        compose.setContent {
            ClockblockTheme(dynamicColor = false, reduceMotion = false) {
                PlanContent(state, PlanActions())
            }
        }

        // PLAN-24: celebration waits for navigation and rings before appearing.
        compose.mainClock.advanceTimeByFrame()
        compose.onNodeWithTag(PlanTags.CelebrationDismiss).assertDoesNotExist()
        compose.mainClock.advanceTimeBy(CelebrationNavSettleMillis + CelebrationAlignTimeoutMillis + 1_000L)
        compose.onNodeWithTag(PlanTags.CelebrationDismiss).assertExists()

        // PLAN-40: in real PlanContent, a pick expiring on its own starts a 2-layer sky cross-fade on frame 1.
        compose.runOnUiThread {
            state = PlanFixtures.ready(PlanFixtures.MidAdaptation, celebrate = false)
            Snapshot.sendApplyNotifications()
        }
        compose.mainClock.advanceTimeBy(5_000L)
        compose.onNodeWithTag(PlanTags.dayPill(3)).performClick()
        Snapshot.sendApplyNotifications()
        compose.mainClock.advanceTimeBy(5_000L)
        compose.onAllNodesWithTag(PlanTags.HeaderSky, useUnmergedTree = true).assertCountEquals(1)

        compose.runOnUiThread {
            state = PlanFixtures.ready(PlanFixtures.MidAdaptation.plusSeconds(2 * 86_400L))
            Snapshot.sendApplyNotifications()
        }
        compose.mainClock.advanceTimeByFrame()
        compose.onAllNodesWithTag(PlanTags.HeaderSky, useUnmergedTree = true).assertCountEquals(2)
        compose.mainClock.advanceTimeBy(5_000L)
        compose.onAllNodesWithTag(PlanTags.HeaderSky, useUnmergedTree = true).assertCountEquals(1)
    }
}
