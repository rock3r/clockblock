package dev.sebastiano.clockblocker.opus.feature.plan

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.TopAppBarState
import androidx.compose.foundation.ScrollState
import androidx.compose.ui.unit.dp
import dev.sebastiano.clockblocker.opus.core.data.demo.DemoData
import dev.sebastiano.clockblocker.opus.core.model.Advice
import dev.sebastiano.clockblocker.opus.core.model.AdviceReason
import dev.sebastiano.clockblocker.opus.core.model.AdviceType
import dev.sebastiano.clockblocker.opus.core.model.FlightLeg
import dev.sebastiano.clockblocker.opus.core.model.Trip
import dev.sebastiano.clockblocker.opus.feature.plan.PlanFixtures.realPlan
import io.kotest.matchers.booleans.shouldBeFalse
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeSameInstanceAs
import io.kotest.matchers.types.shouldNotBeSameInstanceAs
import org.junit.jupiter.api.Test
import java.time.Instant
import java.time.LocalDateTime
import java.time.LocalTime

/**
 * Pure JVM tests for state management, sky-layer stacking, responsive breakpoints, route-code rules,
 * melatonin nesting, and globe city lists (no Robolectric, no Compose boot).
 */
class PlanPureLogicTest {

    @OptIn(ExperimentalMaterial3Api::class)
    private fun screenState(initialTripId: String? = null): PlanScreenState = PlanScreenState(
        snackbar = SnackbarHostState(),
        appBar = TopAppBarState(-Float.MAX_VALUE, 0f, 0f),
        list = LazyListState(),
        tripRail = TripRail(initialTripId, LazyListState()),
        pane = ScrollState(0),
    )

    private fun frame(hour: Int, minute: Int = 0) =
        HeaderFrame(LocalTime.of(hour, minute), LocalTime.of(hour, minute), HeaderDaylight.Default)

    // region PlanScreenState & TripRail (reinforces PLAN-14, 16, 17, 18, 55, 56, 57)

    @Test
    fun `day picks are scoped by trip id and switching trips hides them`() {
        val state = screenState()
        state.selectedDay("trip-a").shouldBeNull()
        state.hasPickOnOtherTrip("trip-a").shouldBeFalse()

        state.pickDay("trip-a", index = 3, future = true)
        state.selectedDay("trip-a") shouldBe 3
        state.pickedFuture("trip-a").shouldBeTrue()
        state.hasPickOnOtherTrip("trip-a").shouldBeFalse()

        // Switching to another trip hides trip-a's pick and flags it as belonging to another trip.
        state.selectedDay("trip-b").shouldBeNull()
        state.pickedFuture("trip-b").shouldBeFalse()
        state.hasPickOnOtherTrip("trip-b").shouldBeTrue()

        // Clearing on trip-b forgets trip-a's pick so returning to trip-a stays live.
        state.pickDay("trip-b", index = null)
        state.selectedDay("trip-a").shouldBeNull()
        state.hasPickOnOtherTrip("trip-a").shouldBeFalse()
    }

    @Test
    fun `past pick flag stays false and clearing returns to live`() {
        val state = screenState()
        state.pickDay("trip-a", index = 3, future = false)
        state.selectedDay("trip-a") shouldBe 3
        state.pickedFuture("trip-a").shouldBeFalse()

        state.pickDay("trip-a", index = null)
        state.selectedDay("trip-a").shouldBeNull()
    }

    @Test
    fun `per-trip rail keeps state for the same trip and allocates a fresh one on trip switch`() {
        val initial = LazyListState(firstVisibleItemIndex = 4, firstVisibleItemScrollOffset = 12)
        val state = PlanScreenState(
            snackbar = SnackbarHostState(),
            appBar = TopAppBarState(-Float.MAX_VALUE, 0f, 0f),
            list = LazyListState(),
            tripRail = TripRail(tripId = null, state = initial),
            pane = ScrollState(0),
        )
        // First trip adopts the restored/initial LazyListState.
        state.rail("trip-a") shouldBeSameInstanceAs initial
        state.rail("trip-a") shouldBeSameInstanceAs initial

        // Switching to trip-b replaces it with a fresh state at index 0.
        val railB = state.rail("trip-b")
        railB shouldNotBeSameInstanceAs initial
        railB.firstVisibleItemIndex shouldBe 0
        railB.firstVisibleItemScrollOffset shouldBe 0
        state.rail("trip-b") shouldBeSameInstanceAs railB
    }

    // endregion

    // region SkyFade layer stacking (reinforces PLAN-37..41)

    @Test
    fun `freezing with no active fade captures a single opaque layer`() {
        val live = frame(11)
        freezeSkyLayers(emptyList(), live, progress = 0f) shouldContainExactly listOf(
            SkyLayer(LocalTime.of(11, 0), 1f, HeaderDaylight.Default),
        )
        val settled = freezeSkyLayers(listOf(SkyLayer(LocalTime.of(3, 0), 1f, HeaderDaylight.Default)), live, progress = 1f)
        settled shouldContainExactly listOf(SkyLayer(LocalTime.of(11, 0), 1f, HeaderDaylight.Default))
    }

    @Test
    fun `freezing mid-fade keeps the existing stack and appends live at current progress`() {
        val base = SkyLayer(LocalTime.of(2, 0), 1f, HeaderDaylight.Default)
        val frozen = freezeSkyLayers(listOf(base), frame(10), progress = 0.4f)
        frozen shouldContainExactly listOf(
            base,
            SkyLayer(LocalTime.of(10, 0), 0.4f, HeaderDaylight.Default),
        )

        val nested = freezeSkyLayers(frozen, frame(18), progress = 0.25f)
        nested shouldContainExactly listOf(
            base,
            SkyLayer(LocalTime.of(10, 0), 0.4f, HeaderDaylight.Default),
            SkyLayer(LocalTime.of(18, 0), 0.25f, HeaderDaylight.Default),
        )
    }

    @Test
    fun `freezing drops layers buried under an opaque layer and caps at MaxSkyLayers with an opaque base`() {
        val buried = SkyLayer(LocalTime.of(1, 0), 1f, HeaderDaylight.Default)
        val opaqueMid = SkyLayer(LocalTime.of(5, 0), OpaqueAlpha, HeaderDaylight.Default)
        val partial = SkyLayer(LocalTime.of(9, 0), 0.3f, HeaderDaylight.Default)
        val pruned = freezeSkyLayers(listOf(buried, opaqueMid, partial), frame(12), progress = 0.2f)
        pruned shouldContainExactly listOf(
            opaqueMid.copy(alpha = 1f),
            partial,
            SkyLayer(LocalTime.of(12, 0), 0.2f, HeaderDaylight.Default),
        )

        // Rapid picks exceeding MaxSkyLayers drop oldest layers and promote the new bottom layer to alpha = 1f.
        var layers = listOf(SkyLayer(LocalTime.of(0, 0), 1f, HeaderDaylight.Default))
        repeat(MaxSkyLayers + 3) { step ->
            layers = freezeSkyLayers(layers, frame((step + 1) % 24), progress = 0.2f)
        }
        layers shouldHaveSize MaxSkyLayers
        layers.first().alpha shouldBe 1f
    }

    // endregion

    // region Header route & responsive layout metrics (reinforces PLAN-32..35, 48, 62)

    @Test
    fun `headerRouteFor emits IATA codes only when both origin and destination codes are non-blank`() {
        val trip = PlanFixtures.trip
        headerRouteFor(null).shouldBeNull()
        headerRouteFor(trip) shouldBe HeaderRoute(trip.origin.code, trip.destination.code)

        val plainOrigin = trip.copy(
            legs = trip.legs.mapIndexed { i, leg ->
                if (i == 0) leg.copy(origin = leg.origin.copy(code = "")) else leg
            },
        )
        headerRouteFor(plainOrigin).shouldBeNull()

        val plainDest = trip.copy(
            legs = trip.legs.mapIndexed { i, leg ->
                if (i == trip.legs.lastIndex) leg.copy(destination = leg.destination.copy(code = " ")) else leg
            },
        )
        headerRouteFor(plainDest).shouldBeNull()
    }

    @Test
    fun `planWindowMetrics matches phone, compact, narrow, short, and expanded breakpoints`() {
        // Default compact phone (400x880): one pane, strip above dial, full dial (no body shift in header).
        val phone = planWindowMetrics(400.dp, 880.dp, withStrip = true)
        phone.shortWindow.shouldBeFalse()
        phone.expanded.shouldBeFalse()
        phone.stripFirst.shouldBeTrue()
        phone.showBodyShift.shouldBeFalse()

        // Short-ish compact phone (411x640): strip drops below Now card, dial shrinks -> body shift in header.
        val compact = planWindowMetrics(411.dp, 640.dp, withStrip = true)
        compact.shortWindow.shouldBeFalse()
        compact.expanded.shouldBeFalse()
        compact.stripFirst.shouldBeFalse()
        compact.showBodyShift.shouldBeTrue()

        // Narrow window (280x880): hero width shrinks dialSide below FullDialMinSize -> body shift in header.
        val narrow = planWindowMetrics(280.dp, 880.dp, withStrip = true)
        narrow.expanded.shouldBeFalse()
        narrow.showBodyShift.shouldBeTrue()

        // Short window under 600dp (500x400): collapsed header, single pane.
        val short = planWindowMetrics(500.dp, 400.dp, withStrip = true)
        short.shortWindow.shouldBeTrue()
        short.expanded.shouldBeFalse()

        // Expanded tablet/desktop (1280x800): two panes, full dial.
        val wide = planWindowMetrics(1280.dp, 800.dp, withStrip = true)
        wide.shortWindow.shouldBeFalse()
        wide.expanded.shouldBeTrue()
        wide.showBodyShift.shouldBeFalse()
    }

    // endregion

    // region Melatonin nesting (PLAN-09 pure check) & WorldView tripCities (WORLD-12 pure helper)

    @Test
    fun `melatonin moment inside SeeBrightLight nests in its rail row children`() {
        val melatonin = Advice(
            id = "melatonin-test",
            type = AdviceType.Melatonin,
            start = Instant.parse("2026-06-17T11:00:00Z"),
            end = Instant.parse("2026-06-17T11:00:00Z"),
            reason = AdviceReason.MelatoninDelays,
            detail = "0.5 mg",
        )
        val augmented = realPlan.copy(
            days = realPlan.days.map { day ->
                if (day.advice.any { it.type == AdviceType.SeeBrightLight && !melatonin.start.isBefore(it.start) && melatonin.start.isBefore(it.end) }) {
                    day.copy(advice = day.advice + melatonin)
                } else {
                    day
                }
            },
        )
        val rows = buildRailRows(augmented.railDays(PlanFixtures.MidAdaptation, emptyMap()), PlanFixtures.MidAdaptation, showEarlier = true)
        val parent = rows.filterIsInstance<RailRow.Block>().firstOrNull { block ->
            block.children.any { it.advice.id == "melatonin-test" }
        }
        parent?.item?.advice?.type shouldBe AdviceType.SeeBrightLight
        parent?.children?.first { it.advice.id == "melatonin-test" }?.advice?.detail shouldBe "0.5 mg"
    }

    @Test
    fun `tripCities deduplicates connecting hubs and falls back to place name when city is blank`() {
        val direct = PlanFixtures.trip
        tripCities(direct) shouldContainExactly listOf(direct.origin.city, direct.destination.city)

        val lhr = DemoData.LHR
        val lis = DemoData.LIS
        val dxb = DemoData.DXB.copy(city = "")
        val multi = Trip(
            id = "multi",
            title = "Multi",
            legs = listOf(
                FlightLeg("1", lis, lhr, LocalDateTime.of(2026, 6, 15, 8, 0), LocalDateTime.of(2026, 6, 15, 10, 40), "TP1"),
                FlightLeg("2", lhr, dxb, LocalDateTime.of(2026, 6, 15, 13, 0), LocalDateTime.of(2026, 6, 15, 23, 0), "EK2"),
            ),
            createdAt = Instant.parse("2026-06-01T00:00:00Z"),
        )
        tripCities(multi) shouldContainExactly listOf(lis.city, lhr.city, dxb.name)
    }

    // endregion
}
