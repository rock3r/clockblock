package dev.sebastiano.clockblocker.opus.feature.plan

import android.content.Context
import android.provider.Settings
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performCustomAccessibilityActionWithLabel
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import dev.sebastiano.clockblocker.opus.core.circadian.DefaultJetLagPlanner
import dev.sebastiano.clockblocker.opus.core.data.demo.DemoData
import dev.sebastiano.clockblocker.opus.core.designsystem.dial.TwoSkiesDial
import dev.sebastiano.clockblocker.opus.core.designsystem.dial.toDialState
import dev.sebastiano.clockblocker.opus.core.designsystem.globe.GlobeOverlayCover
import dev.sebastiano.clockblocker.opus.core.designsystem.globe.GlobeTags
import dev.sebastiano.clockblocker.opus.core.designsystem.globe.hiddenUnder
import dev.sebastiano.clockblocker.opus.core.designsystem.theme.ClockblockTheme
import dev.sebastiano.clockblocker.opus.core.model.FlightLeg
import dev.sebastiano.clockblocker.opus.core.model.Trip
import dev.sebastiano.clockblocker.opus.feature.plan.PlanFixtures.realPlan
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Instant
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import androidx.compose.ui.semantics.clearAndSetSemantics
import dev.sebastiano.clockblocker.opus.core.designsystem.R as DesignR

/**
 * Behavioral tests for [DialAndWorld], [WorldView], [PlanWorldOverlay], and [whereYouAre] (`WORLD-01..14`).
 * Mounts [DialAndWorld] / [PlanWorldOverlay] directly except for `WORLD-13`, which verifies full [PlanContent]
 * `trip -> null` dismissal wiring.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [37], qualifiers = "w400dp-h880dp-xhdpi")
class WorldViewTest {
    @get:Rule
    val compose = createComposeRule()

    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val state = PlanFixtures.ready(PlanFixtures.MidAdaptation)
    private val trip = PlanFixtures.trip
    private val timeFormat = DateTimeFormatter.ofPattern("HH:mm")

    @Before
    fun use24HourClock() {
        Settings.System.putString(context.contentResolver, Settings.System.TIME_12_24, "24")
    }

    private fun nowThere(): String =
        state.now.atZone(trip.positionAt(state.now).place.zone).toLocalTime().format(timeFormat)

    private fun str(res: Int): String = context.getString(res)
    private fun designStr(res: Int): String = context.getString(res)

    private fun setWorldHost(reduceMotion: Boolean) {
        var open by mutableStateOf(false)
        var expanded by mutableStateOf(false)
        var preview by mutableStateOf<Instant?>(null)
        val cover = GlobeOverlayCover()
        val dialState = realPlan.toDialState(state.now, state.moment.zone, trip.placeIn(state.moment.zone, state.now))

        compose.setContent {
            ClockblockTheme(dynamicColor = false, reduceMotion = reduceMotion) {
                Box(Modifier.fillMaxSize()) {
                    Box(
                        Modifier
                            .then(if (expanded) Modifier.clearAndSetSemantics { } else Modifier)
                            .hiddenUnder(cover),
                    ) {
                        DialAndWorld(
                            trip = trip,
                            plan = realPlan,
                            at = preview ?: state.now,
                            open = open,
                            onOpenChange = { open = it },
                            onExpand = { expanded = true },
                            worldSize = 320.dp,
                            backEnabled = !expanded,
                        ) { dialModifier, showTheWorld ->
                            TwoSkiesDial(
                                state = dialState,
                                modifier = dialModifier.widthIn(max = 320.dp).testTag(PlanTags.Dial),
                                extraActions = showTheWorld,
                                onScrub = { instant ->
                                    val minute = instant.truncatedTo(ChronoUnit.MINUTES)
                                    preview = if (minute == state.now) null else minute
                                },
                                onScrubEnd = { preview = null },
                                returnOnRelease = true,
                            )
                        }
                    }
                    PlanWorldOverlay(
                        trip = trip,
                        plan = realPlan,
                        at = preview ?: state.now,
                        visible = expanded,
                        onDismiss = { expanded = false },
                        cover = cover,
                    )
                }
            }
        }
    }

    private fun captionText(): String =
        compose.onNodeWithTag(PlanTags.WorldCaption).fetchSemanticsNode()
            .config[SemanticsProperties.Text].joinToString("") { it.text }

    @Test
    fun `accessibility actions semantics overlay and callout cover WORLD-01 through WORLD-03 WORLD-11 and WORLD-14`() {
        setWorldHost(reduceMotion = true)

        // WORLD-01: Show the world swaps dial for globe, caption shows local time + secondary, Back to the dial returns.
        compose.onNodeWithTag(PlanTags.Dial)
            .performCustomAccessibilityActionWithLabel(str(R.string.plan_world_action))
        compose.onNodeWithTag(PlanTags.World).assertIsDisplayed()
        val caption = captionText()
        caption shouldContain "It's ${nowThere()}"
        caption shouldContain " \u00B7 "

        // WORLD-02: TalkBack lands on the globe with route description and required actions.
        val globeConfig = compose.onNodeWithTag(PlanTags.WorldGlobe).fetchSemanticsNode().config
        val descriptions = globeConfig[SemanticsProperties.ContentDescription]
        descriptions shouldHaveSize 1
        descriptions.single() shouldContain " to "
        val actionLabels = globeConfig[androidx.compose.ui.semantics.SemanticsActions.CustomActions].map { it.label }
        actionLabels.contains(str(R.string.plan_world_back)).shouldBeTrue()
        actionLabels.contains(designStr(DesignR.string.globe_full_screen)).shouldBeTrue()
        actionLabels.contains(designStr(DesignR.string.globe_action_turn_east)).shouldBeTrue()

        // WORLD-03: caption is not a live region; World carries paneTitle containing "It's".
        compose.onNodeWithTag(PlanTags.WorldCaption).fetchSemanticsNode()
            .config.getOrNull(SemanticsProperties.LiveRegion).shouldBeNull()
        compose.onNodeWithTag(PlanTags.World).fetchSemanticsNode()
            .config.getOrNull(SemanticsProperties.PaneTitle).shouldNotBeNull() shouldContain "It's"

        // WORLD-11: full-screen button opens overlay over plan (Dial removed from semantics), close button keeps World.
        compose.onNodeWithTag(PlanTags.WorldFullScreen).performClick()
        compose.onNodeWithTag(PlanTags.WorldOverlay).assertIsDisplayed()
        compose.onNodeWithTag(PlanTags.WorldOverlayGlobe).assertIsDisplayed()
        compose.onNodeWithTag(PlanTags.Dial).assertDoesNotExist()

        // WORLD-14: overlay globe exposes Zoom in and flight action naming the leg callout.
        val first = trip.legs.first()
        val overlayActions = compose.onNodeWithTag(PlanTags.WorldOverlayGlobe).fetchSemanticsNode()
            .config[androidx.compose.ui.semantics.SemanticsActions.CustomActions].map { it.label }
        overlayActions.contains(designStr(DesignR.string.globe_action_zoom_in)).shouldBeTrue()
        val originName = first.origin.city.ifBlank { first.origin.name }
        val legAction = overlayActions.first { it.contains(originName) }
        compose.onNodeWithTag(PlanTags.WorldOverlayGlobe).performCustomAccessibilityActionWithLabel(legAction)
        compose.onNodeWithTag(GlobeTags.Callout).assertIsDisplayed()
        compose.onNodeWithText("${first.origin.displayCode} \u2192 ${first.destination.displayCode}", useUnmergedTree = true)
            .assertIsDisplayed()

        // Close overlay (finishes WORLD-11) and return to dial (finishes WORLD-01).
        compose.onNodeWithTag(GlobeTags.OverlayClose).performClick()
        compose.onNodeWithTag(PlanTags.WorldOverlay).assertDoesNotExist()
        compose.onNodeWithTag(PlanTags.World).assertIsDisplayed()
        compose.onNodeWithTag(PlanTags.WorldGlobe)
            .performCustomAccessibilityActionWithLabel(str(R.string.plan_world_back))
        compose.onNodeWithTag(PlanTags.World).assertDoesNotExist()
        compose.onNodeWithTag(PlanTags.Dial).assertIsDisplayed()
    }

    @Test
    fun `pinch gestures with reduced motion cover WORLD-04 through WORLD-08`() {
        setWorldHost(reduceMotion = true)
        val expectedNow = "It's ${nowThere()}"

        // WORLD-08: one finger on the dial still scrubs and never opens the world.
        compose.onNodeWithTag(PlanTags.Dial).performTouchInput {
            swipe(start = centerRight, end = bottomCenter, durationMillis = 200)
        }
        compose.onNodeWithTag(PlanTags.World).assertDoesNotExist()

        // WORLD-04: pinching out on the dial opens the world; pinching in closes it.
        compose.onNodeWithTag(PlanTags.Dial).performTouchInput {
            pinch(
                start0 = center - Offset(20f, 0f),
                end0 = center - Offset(150f, 0f),
                start1 = center + Offset(20f, 0f),
                end1 = center + Offset(150f, 0f),
            )
        }
        compose.onNodeWithTag(PlanTags.World).assertIsDisplayed()
        compose.onNodeWithTag(PlanTags.World).performTouchInput {
            pinch(
                start0 = center - Offset(150f, 0f),
                end0 = center - Offset(20f, 0f),
                start1 = center + Offset(150f, 0f),
                end1 = center + Offset(20f, 0f),
            )
        }
        compose.onNodeWithTag(PlanTags.World).assertDoesNotExist()

        // WORLD-05: staggered pinch starting with one finger on the ring never scrubs, opens on now.
        compose.onNodeWithTag(PlanTags.Dial).performTouchInput {
            var p0 = centerLeft + Offset(30f, 0f)
            var p1 = centerRight - Offset(30f, 0f)
            down(0, p0)
            advanceEventTime(40L)
            down(1, p1)
            repeat(8) {
                advanceEventTime(16L)
                p0 += Offset(-12f, 0f)
                p1 += Offset(12f, 0f)
                moveTo(0, p0)
                moveTo(1, p1)
            }
            up(0)
            up(1)
        }
        compose.onNodeWithTag(PlanTags.World).assertExists()
        captionText() shouldContain expectedNow
        compose.onNodeWithTag(PlanTags.WorldGlobe)
            .performCustomAccessibilityActionWithLabel(str(R.string.plan_world_back))

        // WORLD-06: second finger landing mid-scrub undoes the scrub and opens on now.
        compose.onNodeWithTag(PlanTags.Dial).performTouchInput {
            var p0 = centerLeft + Offset(30f, 0f)
            down(0, p0)
            repeat(4) {
                advanceEventTime(16L)
                p0 += Offset(0f, -40f)
                moveTo(0, p0)
            }
            var p1 = centerRight - Offset(30f, 0f)
            down(1, p1)
            repeat(8) {
                advanceEventTime(16L)
                p0 += Offset(-12f, 0f)
                p1 += Offset(12f, 0f)
                moveTo(0, p0)
                moveTo(1, p1)
            }
            up(0)
            up(1)
        }
        compose.onNodeWithTag(PlanTags.World).assertExists()
        captionText() shouldContain expectedNow
        compose.onNodeWithTag(PlanTags.WorldGlobe)
            .performCustomAccessibilityActionWithLabel(str(R.string.plan_world_back))

        // WORLD-07: pinch starting on the hub preserves a preview instead of treating first finger as a tap.
        compose.onNodeWithTag(PlanTags.Dial)
            .performCustomAccessibilityActionWithLabel(designStr(DesignR.string.dial_action_next_block))
        compose.onNodeWithTag(PlanTags.Dial).performTouchInput {
            var p0 = center - Offset(10f, 0f)
            var p1 = center + Offset(60f, 0f)
            down(0, p0)
            advanceEventTime(40L)
            down(1, p1)
            repeat(8) {
                advanceEventTime(16L)
                p0 += Offset(-20f, 0f)
                p1 += Offset(20f, 0f)
                moveTo(0, p0)
                moveTo(1, p1)
            }
            up(0)
            up(1)
        }
        compose.onNodeWithTag(PlanTags.World).assertExists()
        captionText() shouldNotContain expectedNow
    }

    @Test
    fun `pinch gestures with motion cover WORLD-09 and WORLD-10`() {
        setWorldHost(reduceMotion = false)

        // WORLD-09: small pinch springs back to the dial; full pinch zooms to the world.
        compose.onNodeWithTag(PlanTags.Dial).performTouchInput {
            var half = 100f
            down(0, center - Offset(half, 0f))
            down(1, center + Offset(half, 0f))
            repeat(10) {
                advanceEventTime(50L)
                half += 1.5f
                moveTo(0, center - Offset(half, 0f))
                moveTo(1, center + Offset(half, 0f))
            }
            advanceEventTime(200L)
            up(0)
            up(1)
        }
        compose.waitForIdle()
        compose.onNodeWithTag(PlanTags.World).assertDoesNotExist()

        compose.onNodeWithTag(PlanTags.Dial).performTouchInput {
            pinch(
                start0 = center - Offset(20f, 0f),
                end0 = center - Offset(150f, 0f),
                start1 = center + Offset(20f, 0f),
                end1 = center + Offset(150f, 0f),
            )
        }
        compose.waitForIdle()
        compose.onNodeWithTag(PlanTags.World).assertExists()
        compose.onNodeWithTag(PlanTags.WorldCaption).assertIsDisplayed()

        // Return to dial before WORLD-10.
        compose.onNodeWithTag(PlanTags.WorldGlobe)
            .performCustomAccessibilityActionWithLabel(str(R.string.plan_world_back))
        compose.waitForIdle()

        // WORLD-10: fingers that pause before lifting settle on the nearer side regardless of last direction.
        compose.onNodeWithTag(PlanTags.Dial).performTouchInput {
            down(0, center - Offset(100f, 0f))
            down(1, center + Offset(100f, 0f))
            listOf(130f, 150f, 170f, 160f, 150f, 145f).forEach { dist ->
                advanceEventTime(16L)
                moveTo(0, center - Offset(dist, 0f))
                moveTo(1, center + Offset(dist, 0f))
            }
            advanceEventTime(300L)
            up(0)
            up(1)
        }
        compose.waitForIdle()
        compose.onNodeWithTag(PlanTags.World).assertExists()
    }

    @Test
    fun `WORLD-12 zones sharing an offset still show both cities`() {
        val lisbonLondon = Trip(
            id = "lis-lhr",
            title = "Lisbon \u2192 London",
            legs = listOf(
                FlightLeg(
                    id = "leg-1",
                    origin = DemoData.LIS,
                    destination = DemoData.LHR,
                    departureLocal = LocalDateTime.of(2026, 6, 15, 10, 0),
                    arrivalLocal = LocalDateTime.of(2026, 6, 15, 12, 40),
                    flightNumber = "TP 1354",
                ),
            ),
            createdAt = Instant.parse("2026-06-01T00:00:00Z"),
        )
        val plan = DefaultJetLagPlanner().plan(lisbonLondon, DemoData.profile, DemoData.Now)
        var text = ""
        compose.setContent {
            ClockblockTheme(dynamicColor = false, reduceMotion = true) {
                text = whereYouAre(lisbonLondon, plan, Instant.parse("2026-06-16T10:00:00Z"))
                Text(text)
            }
        }
        text shouldContain "London"
        text shouldContain "Lisbon"
    }

    @Test
    fun `WORLD-13 removing trip closes full-screen world and restoring keeps overlay closed`() {
        var shown by mutableStateOf(state)
        compose.setContent {
            ClockblockTheme(dynamicColor = false, reduceMotion = true) {
                PlanContent(shown, PlanActions())
            }
        }

        compose.onNodeWithTag(PlanTags.Dial)
            .performCustomAccessibilityActionWithLabel(str(R.string.plan_world_action))
        compose.onNodeWithTag(PlanTags.WorldFullScreen).performClick()
        compose.onNodeWithTag(PlanTags.WorldOverlay).assertIsDisplayed()
        compose.onNodeWithTag(PlanTags.Dial).assertDoesNotExist()

        compose.runOnUiThread { shown = state.copy(trip = null) }
        compose.onNodeWithTag(PlanTags.WorldOverlay).assertDoesNotExist()
        compose.onNodeWithTag(PlanTags.Dial).assertExists()

        compose.runOnUiThread { shown = state }
        compose.onNodeWithTag(PlanTags.WorldOverlay).assertDoesNotExist()
        compose.onNodeWithTag(PlanTags.World).assertIsDisplayed()
    }
}
