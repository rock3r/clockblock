package dev.sebastiano.clockblocker.opus.feature.plan

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.sebastiano.clockblocker.opus.core.designsystem.time.TimeFormatter
import dev.sebastiano.clockblocker.opus.feature.plan.PlanFixtures.realPlan
import io.kotest.matchers.string.shouldContain
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.Locale

/** Plain Robolectric test (no Compose rule) for [buildPlanSummary] (`PLAN-30`). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [37])
class PlanSummaryTest {

    @Test
    fun `PLAN-30 share summary lists every day, local ranges, and disclaimer`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val resources = context.resources
        val summary = buildPlanSummary(resources, TimeFormatter(is24Hour = true, locale = Locale.UK), realPlan, PlanFixtures.trip)

        summary shouldContain resources.getString(R.string.plan_share_footer)
        summary shouldContain "05:00 \u2013 08:00"
        summary shouldContain resources.getString(R.string.plan_day_header_travel)
    }
}
