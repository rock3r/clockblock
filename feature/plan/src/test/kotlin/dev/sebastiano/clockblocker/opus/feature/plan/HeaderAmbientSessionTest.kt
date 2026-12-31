package dev.sebastiano.clockblocker.opus.feature.plan

import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.longs.shouldBeGreaterThan
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

/**
 * Pure JVM tests for [HeaderAmbientState] and [runHeaderAmbientLoop] using virtual time (`PLAN-42..47`).
 * Executes 5- and 10-minute idle invariants in milliseconds without Robolectric frame loops.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class HeaderAmbientSessionTest {

    private class HeaderHarness(
        private val scope: CoroutineScope,
        private val scheduler: TestCoroutineScheduler,
        due: Boolean,
        visible: Boolean,
        allowed: Boolean = true,
        reduceMotion: Boolean = false,
        scale: Float = 1f,
        private val reserve: suspend () -> Boolean,
    ) {
        val state = HeaderAmbientState()
        private val visibleFlow = MutableStateFlow(visible)
        private val scaleFlow = MutableStateFlow(scale)
        private var active = false
        private var job: Job? = null

        var allowed: Boolean = allowed
            set(value) {
                field = value
                reconcile()
            }

        var reduceMotion: Boolean = reduceMotion
            set(value) {
                field = value
                reconcile()
            }

        var visible: Boolean
            get() = visibleFlow.value
            set(value) {
                visibleFlow.value = value
            }

        var scale: Float
            get() = scaleFlow.value
            set(value) {
                scaleFlow.value = value
            }

        val sessionMillis: Long get() = state.ambient.sessionMillis

        init {
            state.onDueChanged(due)
            reconcile()
        }

        fun setDue(due: Boolean) {
            state.onDueChanged(due)
            reconcile()
        }

        fun postDue(due: Boolean) {
            // Mirrors Compose's LaunchedEffect(due), which runs after the current turn once onStarted has latched.
            scope.launch {
                state.onDueChanged(due)
                reconcile()
            }
        }

        private fun reconcile() {
            val next = state.isActive(allowed, reduceMotion)
            if (next == active) return
            active = next
            job?.cancel()
            if (!active) {
                state.ambient.sessionMillis = -1L
                return
            }
            job = scope.launch {
                state.run(
                    scale = { scaleFlow.value },
                    visible = { visibleFlow.value },
                    awaitShowing = { showing -> combine(visibleFlow, scaleFlow) { _, _ -> showing() }.first { it } },
                    awaitHidden = { showing -> combine(visibleFlow, scaleFlow) { _, _ -> showing() }.first { !it } },
                    awaitFrameMillis = {
                        delay(FrameMillis)
                        scheduler.currentTime
                    },
                    reserve = {
                        val won = reserve()
                        if (!won) scope.launch { reconcile() }
                        won
                    },
                )
            }
        }

        fun close() {
            job?.cancel()
        }
    }

    @Test
    fun `PLAN-42 waits before starting and reduceMotion ends the session without replay`() = runTest {
        var starts = 0
        val header = HeaderHarness(
            scope = backgroundScope,
            scheduler = testScheduler,
            due = true,
            visible = true,
            reserve = { starts++; true },
        )
        runCurrent()
        header.sessionMillis shouldBe -1L

        advanceTimeBy(AmbientFirstDelayMillis - 100L)
        runCurrent()
        header.sessionMillis shouldBe -1L
        starts shouldBe 0

        advanceTimeBy(500L)
        runCurrent()
        header.sessionMillis shouldBeGreaterThan 0L
        starts shouldBe 1

        header.reduceMotion = true
        runCurrent()
        header.sessionMillis shouldBe -1L

        header.reduceMotion = false
        advanceTimeBy(AmbientFirstDelayMillis * 3)
        runCurrent()
        header.sessionMillis shouldBe -1L
        starts shouldBe 1
        header.close()
    }

    @Test
    fun `PLAN-43 plays one session to completion when due and stays idle for 10 minutes after`() = runTest {
        var starts = 0
        lateinit var header: HeaderHarness
        header = HeaderHarness(
            scope = backgroundScope,
            scheduler = testScheduler,
            due = true,
            visible = true,
            reserve = {
                starts++
                header.postDue(false)
                true
            },
        )
        runCurrent()

        advanceTimeBy(AmbientFirstDelayMillis + AmbientSessionMillis / 2)
        runCurrent()
        starts shouldBe 1
        header.sessionMillis shouldBeGreaterThan (AmbientSessionMillis / 3)

        advanceTimeBy(AmbientSessionMillis / 2 + 1_000L)
        runCurrent()
        header.sessionMillis shouldBe -1L
        starts shouldBe 1

        advanceTimeBy(10 * 60_000L)
        runCurrent()
        header.sessionMillis shouldBe -1L
        starts shouldBe 1
        header.close()
    }

    @Test
    fun `PLAN-44 two headers sharing due - the one that did not start gives up its grant`() = runTest {
        var starts = 0
        lateinit var a: HeaderHarness
        lateinit var b: HeaderHarness
        val reserve: suspend () -> Boolean = {
            starts++
            a.postDue(false)
            b.postDue(false)
            true
        }
        a = HeaderHarness(backgroundScope, testScheduler, due = true, visible = true, reserve = reserve)
        b = HeaderHarness(backgroundScope, testScheduler, due = true, visible = false, reserve = reserve)
        runCurrent()

        advanceTimeBy(AmbientFirstDelayMillis + 500L)
        runCurrent()
        starts shouldBe 1
        a.sessionMillis shouldBeGreaterThan 0L
        b.sessionMillis shouldBe -1L

        b.visible = true
        advanceTimeBy(AmbientFirstDelayMillis * 3)
        runCurrent()
        starts shouldBe 1
        b.sessionMillis shouldBe -1L
        a.close()
        b.close()
    }

    @Test
    fun `PLAN-45 two headers asking at the same moment - shared reservation lets only one play`() = runTest {
        var taken = false
        var starts = 0
        val reserve: suspend () -> Boolean = {
            if (taken) {
                false
            } else {
                taken = true
                starts++
                true
            }
        }
        val a = HeaderHarness(backgroundScope, testScheduler, due = true, visible = true, reserve = reserve)
        val b = HeaderHarness(backgroundScope, testScheduler, due = true, visible = true, reserve = reserve)
        runCurrent()

        advanceTimeBy(AmbientFirstDelayMillis + 2_000L)
        runCurrent()
        starts shouldBe 1
        val playingCount = listOf(a.sessionMillis, b.sessionMillis).count { it > 0L }
        playingCount shouldBe 1
        a.close()
        b.close()
    }

    @Test
    fun `PLAN-46 never starts when not due even after 5 minutes`() = runTest {
        var starts = 0
        val header = HeaderHarness(
            scope = backgroundScope,
            scheduler = testScheduler,
            due = false,
            visible = true,
            reserve = { starts++; true },
        )
        runCurrent()

        advanceTimeBy(5 * 60_000L)
        runCurrent()
        header.sessionMillis shouldBe -1L
        starts shouldBe 0
        header.close()
    }

    @Test
    fun `PLAN-47 waits while hidden without spending grant and pauses and resumes mid-session`() = runTest {
        var starts = 0
        val header = HeaderHarness(
            scope = backgroundScope,
            scheduler = testScheduler,
            due = true,
            visible = false,
            reserve = { starts++; true },
        )
        runCurrent()

        advanceTimeBy(AmbientFirstDelayMillis * 3)
        runCurrent()
        starts shouldBe 0

        header.visible = true
        advanceTimeBy(AmbientFirstDelayMillis + 500L)
        runCurrent()
        starts shouldBe 1

        advanceTimeBy(5_000L)
        runCurrent()
        val before = header.sessionMillis
        before shouldBeGreaterThan 0L

        header.visible = false
        advanceTimeBy(FrameMillis)
        runCurrent()
        val paused = header.sessionMillis
        advanceTimeBy(20_000L)
        runCurrent()
        header.sessionMillis shouldBe paused

        header.visible = true
        advanceTimeBy(1_000L)
        runCurrent()
        (header.sessionMillis > paused).shouldBeTrue()
        header.close()
    }

    private companion object {
        const val FrameMillis = 16L
    }
}
