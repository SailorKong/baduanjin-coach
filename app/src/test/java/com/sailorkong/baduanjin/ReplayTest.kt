package com.sailorkong.baduanjin

import java.io.File
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

class ReplayTest {
    private val assets =
        File("src/main/assets").takeIf { it.exists() } ?: File("app/src/main/assets")
    private val catalog = Catalog.read(File(assets, "holds.csv").reader())
    private val reference by lazy {
        val file = File(assets, "generated/features.bin")
        assumeTrue("Requires local demonstration template", file.isFile)
        Reference.read(file.inputStream())
    }

    private fun run(
        course: Course,
        delay: Long = 0,
        input: (Long) -> Features? = { reference.at(it) },
    ): Summary {
        val session = Session(course, catalog, reference)
        for (ms in 0 until course.duration step 100L) {
            session.accept(ms, input(course.sourceMs(ms - delay)))
        }
        return session.finish(course.duration)
    }

    @Test
    fun replayAllSeventeenPrograms() {
        for (c in Courses.all) {
            val r = run(c)
            println(
                "course=" + c.id + " total=" + r.total + " scored=" + r.matched + "/" + r.scheduled
            )
            assertEquals("missed form in course " + c.id, r.scheduled, r.matched)
            assertTrue("low score for " + c.id, r.total >= 97f)
        }
    }

    @Test
    fun standingStillCannotEarnAHeelRaiseOrARelease() {
        val score = run(Courses.repeated(8)) { reference.at(657000) }
        assertEquals(0, score.matched)
        assertEquals(0f, score.total, .01f)
    }

    @Test
    fun oneSecondDelayPreservesShapeButCostsRhythm() {
        val score = run(Courses.full, 1000)
        println("delayed " + score.forms)
        assertTrue(score.shape > 94)
        assertTrue(score.rhythm in 68f..82f)
        assertTrue(score.forms.all { it.rhythm < 84f })
    }

    @Test
    fun noPersonIsACompleteSessionWithNoScore() {
        val score = run(Courses.full) { null }
        assertEquals(8, score.forms.size)
        assertEquals(62, score.missing)
        assertEquals(0f, score.total, 0f)
        assertEquals(0f, score.coverage, 0f)
    }

    @Test
    fun finishingBeforeFirstHoldIsIdempotentAndCountsOnlyActiveTime() {
        val session = Session(Courses.full, catalog, reference)
        for (t in 0L..47000L step 100L) session.accept(
            t,
            if (t in 42000L until 44500L) reference.at(t) else null,
        )
        val stopped = session.finish(47000L)
        assertTrue(stopped.forms.isEmpty())
        assertEquals(.5f, stopped.coverage, .001f)
        assertEquals(stopped, session.finish(Courses.full.duration))
    }

    @Test
    fun stationaryReplaysMustNotGetCreditForAnyForm() {
        for (course in (1..8).map(Courses::repeated)) {
            val score = run(course) { reference.at(course.start) }
            assertEquals("Form " + course.form, 0, score.matched)
            assertEquals(0f, score.total, .01f)
        }
    }

    @Test
    fun sparseSamplesAndShortDropoutsStillFollowTheRoutine() {
        val session = Session(Courses.full, catalog, reference)
        for (t in 0L until Courses.full.duration step 150L) {
            session.accept(t, if (t % 3150L == 0L) null else reference.at(t))
        }
        val result = session.finish(Courses.full.duration)
        println("Sparse replay: " + result.matched + " holds, score " + result.total)
        assertTrue(result.matched >= 60)
        assertTrue(result.total >= 94f)
        assertTrue(result.coverage in 0.94f..0.96f)
    }

    @Test
    fun poseDataThroughTrackingAndCalibrationMatchesEveryFormInBothDirections() {
        val raw = File("reference/pose.bin").takeIf { it.isFile } ?: File("app/reference/pose.bin")
        assumeTrue(raw.isFile)
        val buffer =
            java.nio.ByteBuffer.wrap(raw.readBytes()).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        fun body(ms: Long): Body {
            // AAC runs slightly longer than the final picture. Hold the final available frame.
            val last = (buffer.limit() - 20) / (33 * 16) - 1
            buffer.position(20 + (ms / 40).toInt().coerceAtMost(last) * 33 * 16)
            return Body(
                List(33) { Joint(buffer.float, buffer.float, minOf(buffer.float, buffer.float)) },
                1280,
                720,
            )
        }
        for (mirror in listOf(false, true)) {
            val tracker = Tracker()
            val measurement = Measurement(mirror)
            val session = Session(Courses.full, catalog, reference)
            val ground = Ground()
            val view = ViewMap(1620, 1080, false)
            for (t in 0 until Courses.full.duration step 50L) {
                val source = body(t)
                val tracked =
                    tracker.choose(t, listOf(if (mirror) source.mirror() else source), ground, view)
                val frame = tracked?.let { measurement.update(it, t) }
                if (t % 100 == 0L) session.accept(t, frame, tracked?.id ?: 0)
            }
            val score = session.finish(Courses.full.duration)
            println(
                "XY replay mirror=" + mirror + " total=" + score.total + " matched=" + score.matched
            )
            assertEquals(62, score.matched)
            assertTrue(score.total > 95f)
        }
    }
}
