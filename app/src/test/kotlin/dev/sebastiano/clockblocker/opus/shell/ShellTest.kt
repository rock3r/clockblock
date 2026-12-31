package dev.sebastiano.clockblocker.opus.shell

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import dev.sebastiano.clockblocker.opus.TestApplication
import dev.sebastiano.clockblocker.opus.core.model.AppSettings
import dev.sebastiano.clockblocker.opus.navigation.DeepLinkParser
import dev.sebastiano.clockblocker.opus.navigation.DeepLinkTarget
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.flow.MutableSharedFlow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Shared deterministic settings for shell unit and screenshot tests. */
internal val TestSettings = AppSettings(dynamicColor = false, reduceMotion = true)

/**
 * Compact-phone shell journeys for [ClockblockAppRoot] (`SHELL-01..18`), consolidated into minimal Compose roots.
 * Pure navigator and layout rules live in `AppNavigatorTest` and `ShellLayoutTest`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [37], application = TestApplication::class, qualifiers = "w411dp-h891dp")
class ShellTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private fun tag(tag: String) = compose.onNodeWithTag(tag)
    private fun pressBack() {
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
    }

    private fun ready(hasProfile: Boolean, hasTrips: Boolean) =
        ShellUiState.Ready(hasProfile = hasProfile, hasTrips = hasTrips, settings = TestSettings)

    @Test
    fun `SHELL-01 nothing is drawn while loading`() {
        compose.setContent {
            ClockblockAppRoot(uiState = ShellUiState.Loading, destinations = FakeDestinations)
        }
        tag("screen_onboarding").assertDoesNotExist()
        tag(ShellTestTags.NavNow).assertDoesNotExist()
    }

    @Test
    fun `SHELL-02 and SHELL-03 first run hides suite and finishes to Trips`() {
        compose.setContent {
            ClockblockAppRoot(uiState = ready(hasProfile = false, hasTrips = false), destinations = FakeDestinations)
        }

        // SHELL-02
        tag("screen_onboarding").assertIsDisplayed()
        tag(ShellTestTags.NavNow).assertIsNotDisplayed()
        tag(ShellTestTags.NavTrips).assertIsNotDisplayed()
        tag(ShellTestTags.NavSettings).assertIsNotDisplayed()

        // SHELL-03
        tag("onboarding_finish").performClick()
        tag("screen_trips").assertIsDisplayed()
        tag(ShellTestTags.TakeoffSweep).assertDoesNotExist()
        tag(ShellTestTags.NavTrips).assertIsDisplayed().assertIsSelected()
        tag(ShellTestTags.NavNow).assertIsDisplayed().assertIsNotSelected()
    }

    @Test
    fun `SHELL-04 takeoff finish hands over under sweep, blocks Back, and reveals Trips`() {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            ClockblockAppRoot(uiState = ready(hasProfile = false, hasTrips = false), destinations = FakeDestinations)
        }

        tag("onboarding_takeoff").performClick()
        compose.mainClock.advanceTimeBy(50L)
        tag(ShellTestTags.TakeoffSweep).assertExists()
        tag("screen_trips").assertExists()
        tag(ShellTestTags.NavTrips).assertExists()

        pressBack()
        compose.mainClock.advanceTimeByFrame()
        compose.activity.isFinishing shouldBe false
        tag(ShellTestTags.TakeoffSweep).assertExists()

        compose.mainClock.advanceTimeBy(3_000L)
        tag(ShellTestTags.TakeoffSweep).assertDoesNotExist()
        tag("screen_trips").assertIsDisplayed()
    }

    @Test
    fun `SHELL-05 finishing onboarding with trips lands on Now`() {
        compose.setContent {
            ClockblockAppRoot(uiState = ready(hasProfile = false, hasTrips = true), destinations = FakeDestinations)
        }
        tag("onboarding_finish").performClick()
        tag("screen_plan_now").assertIsDisplayed()
        tag(ShellTestTags.NavNow).assertIsSelected()
    }

    @Test
    fun `SHELL-07 onboarded users without trips start on Trips`() {
        compose.setContent {
            ClockblockAppRoot(uiState = ready(hasProfile = true, hasTrips = false), destinations = FakeDestinations)
        }
        tag("screen_trips").assertIsDisplayed()
        tag(ShellTestTags.NavTrips).assertIsSelected()
    }

    @Test
    fun `SHELL-18 deep link during first-run onboarding waits until completion`() {
        val deepLinks = MutableSharedFlow<DeepLinkTarget>(extraBufferCapacity = 1)
        compose.setContent {
            ClockblockAppRoot(
                uiState = ready(hasProfile = false, hasTrips = false),
                deepLinks = deepLinks,
                destinations = FakeDestinations,
            )
        }

        deepLinks.tryEmit(DeepLinkParser.parse("clockblock://plan/abc")!!) shouldBe true
        compose.waitForIdle()
        tag("screen_onboarding").assertIsDisplayed()

        tag("onboarding_finish").performClick()
        tag("screen_plan_abc").assertIsDisplayed()
    }

    @Test
    fun `onboarded navigation editor deepLinks and profileLoss cover SHELL-06 and SHELL-08 through SHELL-17`() {
        val deepLinks = MutableSharedFlow<DeepLinkTarget>(extraBufferCapacity = 1)
        var uiState by mutableStateOf(ready(hasProfile = true, hasTrips = true))
        compose.setContent {
            ClockblockAppRoot(
                uiState = uiState,
                deepLinks = deepLinks,
                destinations = FakeDestinations,
            )
        }

        // SHELL-06: onboarded with trips starts on Now.
        tag("screen_plan_now").assertIsDisplayed()
        tag(ShellTestTags.NavNow).assertIsDisplayed().assertIsSelected()

        // SHELL-11: empty-state actions switch between Now and Trips.
        tag("plan_open_trips").performClick()
        tag("screen_trips").assertIsDisplayed()
        tag(ShellTestTags.NavTrips).assertIsSelected()
        tag("trips_open_now").performClick()
        tag("screen_plan_now").assertIsDisplayed()
        tag(ShellTestTags.NavNow).assertIsSelected()

        // SHELL-09: suite items preserve each back stack and re-tap pops to root.
        tag(ShellTestTags.NavSettings).performClick()
        tag("settings_about").performClick()
        tag("screen_about").assertIsDisplayed()
        tag(ShellTestTags.NavTrips).performClick()
        tag("screen_trips").assertIsDisplayed()
        tag(ShellTestTags.NavSettings).performClick()
        tag("screen_about").assertIsDisplayed()
        tag(ShellTestTags.NavSettings).performClick()
        tag("screen_settings").assertIsDisplayed()

        // SHELL-13: back exits through home (Now).
        tag("settings_about").performClick()
        tag("screen_about").assertIsDisplayed()
        pressBack()
        tag("screen_settings").assertIsDisplayed()
        pressBack()
        tag("screen_plan_now").assertIsDisplayed()
        tag(ShellTestTags.NavNow).assertIsSelected()

        // SHELL-10: opening a trip plan hides suite and up returns to Trips.
        tag(ShellTestTags.NavTrips).performClick()
        tag("trips_open_a").performClick()
        tag("screen_trips").assertDoesNotExist()
        tag("screen_plan_a").assertIsDisplayed()
        tag(ShellTestTags.NavTrips).assertIsNotDisplayed()
        tag("plan_up").performClick()
        tag("screen_trips").assertIsDisplayed()
        tag(ShellTestTags.NavTrips).assertIsDisplayed().assertIsSelected()

        // SHELL-12: trip editor hides suite, saving a new trip opens its plan, up returns to Trips.
        tag("trips_new").performClick()
        tag("screen_editor").assertIsDisplayed()
        tag(ShellTestTags.NavTrips).assertIsNotDisplayed()
        tag("editor_save").performClick()
        tag("screen_plan_${FakeDestinations.NewTripId}").assertIsDisplayed()
        tag(ShellTestTags.NavTrips).assertIsNotDisplayed()
        tag("plan_up").performClick()
        tag("screen_trips").assertIsDisplayed()
        tag(ShellTestTags.NavTrips).assertIsDisplayed()

        // SHELL-14: replaying onboarding from Settings returns to Settings.
        tag(ShellTestTags.NavSettings).performClick()
        tag("settings_replay").performClick()
        tag("screen_onboarding").assertIsDisplayed()
        tag(ShellTestTags.NavSettings).assertIsNotDisplayed()
        tag("onboarding_finish").performClick()
        tag("screen_settings").assertIsDisplayed()

        // SHELL-15: plan deep link opens inside Trips; Back returns to Trips then Now.
        deepLinks.tryEmit(DeepLinkParser.parse("clockblock://plan/abc")!!) shouldBe true
        compose.waitForIdle()
        tag("screen_plan_abc").assertIsDisplayed()
        tag(ShellTestTags.NavTrips).assertIsNotDisplayed()
        pressBack()
        tag("screen_trips").assertIsDisplayed()
        tag(ShellTestTags.NavTrips).assertIsSelected()
        pressBack()
        tag("screen_plan_now").assertIsDisplayed()

        // SHELL-16: new trip deep link opens editor over Trips; Back returns to Trips.
        deepLinks.tryEmit(DeepLinkParser.parse("clockblock://trips/new")!!) shouldBe true
        compose.waitForIdle()
        tag("screen_editor").assertIsDisplayed()
        pressBack()
        tag("screen_trips").assertIsDisplayed()

        // SHELL-17: current plan deep link shows Now from Settings.
        tag(ShellTestTags.NavSettings).performClick()
        tag("screen_settings").assertIsDisplayed()
        deepLinks.tryEmit(DeepLinkParser.parse("clockblock://plan/current")!!) shouldBe true
        compose.waitForIdle()
        tag("screen_plan_now").assertIsDisplayed()
        tag(ShellTestTags.NavNow).assertIsSelected()

        // SHELL-08: losing the profile returns to onboarding and hides the suite.
        compose.runOnUiThread { uiState = ready(hasProfile = false, hasTrips = false) }
        tag("screen_onboarding").assertIsDisplayed()
        tag(ShellTestTags.NavNow).assertIsNotDisplayed()
    }
}
