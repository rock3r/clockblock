package dev.sebastiano.clockblocker.opus.feature.plan

import android.content.Context
import android.provider.Settings
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertContentDescriptionContains
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import dev.sebastiano.clockblocker.opus.core.designsystem.theme.ClockblockTheme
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

/** Responsive header body-shift and short-window wrapping checks (`PLAN-33..36`). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [37])
class PlanResponsiveTest {
    @get:Rule
    val compose = createComposeRule()

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @Before
    fun use24HourClock() {
        Settings.System.putString(context.contentResolver, Settings.System.TIME_12_24, "24")
    }

    private fun SemanticsNodeInteraction.assertNotCutShort() {
        val layouts = mutableListOf<TextLayoutResult>()
        fetchSemanticsNode().config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts)
        layouts.shouldNotBeEmpty()
        val layout = layouts.first()
        layout.didOverflowHeight shouldBe false
        for (line in 0 until layout.lineCount) {
            layout.isLineEllipsized(line) shouldBe false
        }
        layout.getLineEnd(layout.lineCount - 1, visibleEnd = true) shouldBe layout.layoutInput.text.length
    }

    @Test
    @Config(qualifiers = "w411dp-h640dp-xhdpi")
    fun `PLAN-33 compact dial repeats body shift in the header`() {
        val state = PlanFixtures.ready(PlanFixtures.MidAdaptation)
        compose.setContent {
            ClockblockTheme(dynamicColor = false, reduceMotion = true) {
                PlanContent(state, PlanActions())
            }
        }
        compose.onNodeWithText("Day 2 \u00B7 Adapting \u00B7 body 3\u00BD h behind").assertExists()
    }

    @Test
    @Config(qualifiers = "w280dp-h880dp-xhdpi")
    fun `PLAN-34 narrow window repeats body shift in the header`() {
        val state = PlanFixtures.ready(PlanFixtures.MidAdaptation)
        compose.setContent {
            ClockblockTheme(dynamicColor = false, reduceMotion = true) {
                PlanContent(state, PlanActions())
            }
        }
        compose.onNodeWithText("Day 2 \u00B7 Adapting \u00B7 body 3\u00BD h behind").assertExists()
    }

    @Test
    @Config(qualifiers = "w500dp-h400dp-xhdpi")
    fun `PLAN-35 and PLAN-36 short window keeps next action whole at normal and large font scales`() {
        val state = PlanFixtures.ready(Instant.parse("2026-06-10T16:00:00Z"))
        var fontScale by mutableFloatStateOf(1f)
        compose.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale = fontScale)) {
                ClockblockTheme(dynamicColor = false, reduceMotion = true) {
                    PlanContent(state, PlanActions())
                }
            }
        }

        // PLAN-35: collapsed header shows full first action, NowCard doesn't repeat it.
        compose.onNodeWithTag(PlanTags.NextAction)
            .assertIsDisplayed()
            .assertContentDescriptionContains("Thu 11 Jun 20:00", substring = true)
            .assertContentDescriptionContains("04:00 London +1", substring = true)
        compose.onNodeWithText("04:00 London +1", useUnmergedTree = true).assertNotCutShort()
        compose.onNode(
            hasAnyAncestor(hasTestTag(PlanTags.NowCard)) and hasText("Thu 11 Jun 20:00", substring = true),
        ).assertDoesNotExist()

        // PLAN-36: at 1.5f fontScale, both parts wrap without truncation.
        compose.runOnUiThread { fontScale = 1.5f }
        compose.onNodeWithText("04:00 London +1", useUnmergedTree = true).assertIsDisplayed().assertNotCutShort()
        compose.onNodeWithText("Thu 11 Jun 20:00", substring = true, useUnmergedTree = true).assertNotCutShort()

        // Rest of PLAN-35: return to normal scale and verify the list scrolls NowCard out of display.
        compose.runOnUiThread { fontScale = 1f }
        repeat(3) { compose.onNodeWithTag(PlanTags.Rail).performTouchInput { swipeUp() } }
        compose.onNodeWithTag(PlanTags.NowCard).assertIsNotDisplayed()
    }
}
