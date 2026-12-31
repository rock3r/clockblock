package dev.sebastiano.clockblocker.opus.feature.plan

import android.content.Context
import android.provider.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.test.core.app.ApplicationProvider
import dev.sebastiano.clockblocker.opus.core.designsystem.theme.ClockblockTheme
import dev.sebastiano.clockblocker.opus.feature.plan.PlanFixtures.realPlan
import io.kotest.matchers.longs.shouldBeGreaterThan
import io.kotest.matchers.shouldBe
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Instant

/**
 * Direct Compose wiring tests for [PlanHeader] sky cross-fades (`PLAN-37..41`) and [rememberHeaderAmbient]
 * (binding `ClockblockTheme.motion.reduceMotion` and `visible` without long virtual-time Robolectric frame loops).
 */
@OptIn(ExperimentalMaterial3Api::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [37], qualifiers = "w400dp-h880dp-xhdpi")
class PlanHeaderMotionTest {
    @get:Rule
    val compose = createComposeRule()

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @Before
    fun use24HourClock() {
        Settings.System.putString(context.contentResolver, Settings.System.TIME_12_24, "24")
    }

    private fun momentAt(instant: Instant) = realPlan.momentAt(instant)

    private fun flushState(block: () -> Unit) {
        compose.runOnUiThread {
            block()
            Snapshot.sendApplyNotifications()
        }
    }

    @Test
    fun `skyCrossFade direct PlanHeader wiring covers PLAN-37 through PLAN-41`() {
        compose.mainClock.autoAdvance = false
        val day2Moment = momentAt(PlanFixtures.MidAdaptation)
        val day3Moment = momentAt(PlanFixtures.MidAdaptation.plusSeconds(86_400L))
        val day4Moment = momentAt(PlanFixtures.MidAdaptation.plusSeconds(2 * 86_400L))
        val scrubbedMoment = momentAt(PlanFixtures.MidAdaptation.plusSeconds(3_600L))

        var skyKey by mutableStateOf<Int?>(null)
        var moment by mutableStateOf(day2Moment)

        compose.setContent {
            ClockblockTheme(dynamicColor = false, reduceMotion = false) {
                PlanHeader(
                    title = "San Francisco \u2192 London",
                    moment = moment,
                    firstDay = realPlan.days.firstOrNull()?.date,
                    nightSafe = false,
                    canEdit = true,
                    easterEggs = false,
                    actions = PlanActions(),
                    onMoonTip = {},
                    scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(rememberTopAppBarState()),
                    skyKey = skyKey,
                )
            }
        }
        compose.mainClock.advanceTimeByFrame()
        compose.onAllNodesWithTag(PlanTags.HeaderSky, useUnmergedTree = true).assertCountEquals(1)

        // PLAN-37: picking a day cross-fades the header sky (2 layers mid-fade -> 1 settled).
        flushState { skyKey = 3; moment = day3Moment }
        repeat(2) { compose.mainClock.advanceTimeByFrame() }
        compose.onAllNodesWithTag(PlanTags.HeaderSky, useUnmergedTree = true).assertCountEquals(2)
        compose.mainClock.advanceTimeBy(5_000L)
        compose.onAllNodesWithTag(PlanTags.HeaderSky, useUnmergedTree = true).assertCountEquals(1)

        // PLAN-38: picking another day mid-fade freezes the intermediate blend (3 layers -> 1 settled).
        flushState { skyKey = 2; moment = day2Moment }
        repeat(2) { compose.mainClock.advanceTimeByFrame() }
        flushState { skyKey = 4; moment = day4Moment }
        repeat(2) { compose.mainClock.advanceTimeByFrame() }
        compose.onAllNodesWithTag(PlanTags.HeaderSky, useUnmergedTree = true).assertCountEquals(3)
        compose.mainClock.advanceTimeBy(5_000L)
        compose.onAllNodesWithTag(PlanTags.HeaderSky, useUnmergedTree = true).assertCountEquals(1)

        // PLAN-39: rapid picks 3, 4, 3, 4 (2 frames each) keep all 5 stacked with opaque base -> 1 settled.
        listOf(3 to day3Moment, 4 to day4Moment, 3 to day3Moment, 4 to day4Moment).forEach { (k, m) ->
            flushState { skyKey = k; moment = m }
            repeat(2) { compose.mainClock.advanceTimeByFrame() }
        }
        compose.onAllNodesWithTag(PlanTags.HeaderSky, useUnmergedTree = true).assertCountEquals(5)
        compose.mainClock.advanceTimeBy(5_000L)
        compose.onAllNodesWithTag(PlanTags.HeaderSky, useUnmergedTree = true).assertCountEquals(1)

        // PLAN-40: clearing skyKey back to live starts a 2-layer fade on frame 1 -> 1 settled.
        flushState { skyKey = null; moment = day4Moment }
        compose.mainClock.advanceTimeByFrame()
        compose.onAllNodesWithTag(PlanTags.HeaderSky, useUnmergedTree = true).assertCountEquals(2)
        compose.mainClock.advanceTimeBy(5_000L)
        compose.onAllNodesWithTag(PlanTags.HeaderSky, useUnmergedTree = true).assertCountEquals(1)

        // PLAN-41: changing moment with the same skyKey (dial scrub) repaints in place (1 layer every frame).
        flushState { moment = scrubbedMoment }
        repeat(4) {
            compose.mainClock.advanceTimeByFrame()
            compose.onAllNodesWithTag(PlanTags.HeaderSky, useUnmergedTree = true).assertCountEquals(1)
        }
    }

    @Test
    fun `rememberHeaderAmbient binds reduceMotion and visible in Compose`() {
        compose.mainClock.autoAdvance = false
        var reduceMotion by mutableStateOf(true)
        var visible by mutableStateOf(false)
        var due by mutableStateOf(true)
        var starts = 0
        lateinit var ambient: HeaderAmbient

        compose.setContent {
            ClockblockTheme(dynamicColor = false, reduceMotion = reduceMotion) {
                ambient = rememberHeaderAmbient(
                    allowed = true,
                    due = due,
                    visible = { visible },
                    reserve = {
                        starts++
                        due = false
                        true
                    },
                )
            }
        }
        compose.mainClock.advanceTimeByFrame()
        ambient.sessionMillis shouldBe -1L

        // reduceMotion = true prevents starting even when visible and due.
        flushState { visible = true }
        compose.mainClock.advanceTimeBy(AmbientFirstDelayMillis + 500L)
        starts shouldBe 0
        ambient.sessionMillis shouldBe -1L

        // Turning reduceMotion off allows the session to start after AmbientFirstDelayMillis.
        flushState { reduceMotion = false }
        compose.mainClock.advanceTimeByFrame()
        compose.mainClock.advanceTimeBy(AmbientFirstDelayMillis + 400L)
        starts shouldBe 1
        ambient.sessionMillis shouldBeGreaterThan 0L

        // Turning reduceMotion back on ends the session immediately.
        flushState { reduceMotion = true }
        compose.mainClock.advanceTimeByFrame()
        ambient.sessionMillis shouldBe -1L
    }
}
