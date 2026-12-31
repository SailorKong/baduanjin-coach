package com.sailorkong.baduanjin

import kotlin.math.abs
import org.junit.Assert.*
import org.junit.Test

class TrackingTest {
    private fun body(x: Float, size: Float) =
        Body(
            List(33) { i ->
                Joint(
                    x + (if (i % 2 == 0) -.09f else .09f) * size,
                    when (i) {
                        in 27..32 -> .85f
                        in 23..26 -> .85f - .35f * size
                        in 11..22 -> .85f - .6f * size
                        else -> .85f - .76f * size
                    },
                    .95f,
                )
            },
            800,
            600,
        )

    private fun Body.offset(index: Int, pixels: Float): Body {
        val point = points[index]
        val shifted = points.toMutableList()
        shifted[index] = point.copy(y = point.y + pixels / height)
        return copy(points = shifted)
    }

    @Test
    fun stationaryWristDoesNotFollowEveryFrameOfDetectorNoise() {
        val tracker = Tracker()
        val view = ViewMap.fill(800, 600, false, 800, 600)
        val pose = body(.5f, .9f)
        val shown = (0..24).map { i ->
            val noise = when {
                i == 0 -> 0f
                i % 2 == 0 -> 2.4f
                else -> -2.4f
            }
            val sample = pose.offset(15, noise)
            tracker.choose(i * 80L, listOf(sample), Ground(), view)!!.displayBody[15].y
        }
        val jitter = shown.zipWithNext { a, b -> abs(a - b) }.average()
        assertTrue("Mean wrist motion was $jitter px/frame", jitter < 1.5)
    }

    @Test
    fun movingWristAndQuietWristUseDifferentGainsWithoutRefilteringScores() {
        val tracker = Tracker()
        val view = ViewMap.fill(800, 600, false, 800, 600)
        val start = body(.5f, .9f)
        tracker.choose(0, listOf(start), Ground(), view)
        val next = start.offset(15, -40f).offset(16, 2f)
        val result = tracker.choose(60, listOf(next), Ground(), view)!!
        assertEquals(next[15].y, result.displayBody[15].y, .001f)
        assertTrue(result.displayBody[16].y - start[16].y in 0f..1f)
        assertEquals(start[15].y - 40f * .58f, result.scoringBody[15].y, .001f)
        assertEquals(start[16].y + 2f * .58f, result.scoringBody[16].y, .001f)
    }

    @Test
    fun isolatedKneeJumpIsDampedButAConfirmedChangeIsFollowed() {
        val start = body(.5f, .9f)
        val step = start.offset(25, -28f)
        val view = ViewMap.fill(800, 600, false, 800, 600)
        for (confirmed in listOf(false, true)) {
            val tracker = Tracker()
            fun knee(ms: Long, pose: Body) =
                tracker.choose(ms, listOf(pose), Ground(), view)!!.displayBody[25].y
            knee(0, start)
            knee(67, start)
            assertEquals(start[25].y, knee(134, step), 4f)
            val next = if (confirmed) step else start
            assertEquals(next[25].y, knee(201, next), 3f)
        }
    }

    @Test
    fun sustainedLegMovementDoesNotKeepTriggeringTheSpikeGuard() {
        val tracker = Tracker()
        val start = body(.5f, .9f)
        val view = ViewMap.fill(800, 600, false, 800, 600)
        tracker.choose(0, listOf(start), Ground(), view)
        for (frame in 1..4) {
            val pose = start.offset(25, -28f * frame)
            val shown = tracker.choose(frame * 67L, listOf(pose), Ground(), view)!!.displayBody
            if (frame >= 2) assertEquals(pose[25].y, shown[25].y, .001f)
        }
    }

    @Test
    fun gentleRiseFollowsTheTorsoAndSettlesWithoutMovingTheFeet() {
        val tracker = Tracker()
        val view = ViewMap.fill(800, 600, false, 800, 600)
        val start = body(.5f, .9f)
        var last = start
        var time = 0L
        val intervals = longArrayOf(40, 100, 60)
        for (frame in 0..24) {
            val dy = -21f * time.coerceAtMost(800) / 800
            val moving = listOf(11, 12, 23, 24).fold(start) { b, index -> b.offset(index, dy) }
            val shown = tracker.choose(time, listOf(moving), Ground(), view)!!.displayBody
            assertEquals(moving.centerY, shown.centerY, 4f)
            assertTrue(shown.centerY <= last.centerY + .001f)
            assertEquals(start.anchor(), shown.anchor())
            last = shown
            time += intervals[frame % intervals.size]
        }
        assertEquals(start.centerY - 21f, last.centerY, .15f)
    }

    @Test
    fun quietPointSettlesByElapsedTimeAcrossResolutionsAndFrameRates() {
        fun settle(factor: Int, interval: Long, front: Boolean): Float {
            val tracker = Tracker()
            val first = body(.5f, .9f).copy(width = 800 * factor, height = 600 * factor)
            val next = first.offset(15, 2f * factor)
            val map = ViewMap.fill(1620, 1080, front, first.width, first.height)
            tracker.choose(0, listOf(first), Ground(), map)
            var shown = first
            for (ms in interval..120L step interval) {
                shown = tracker.choose(ms, listOf(next), Ground(), map)!!.displayBody
            }
            return (shown[15].y - first[15].y) / factor
        }
        val oneFrame = settle(1, 120, false)
        assertTrue(oneFrame in .5f..1.5f)
        assertEquals(oneFrame, settle(2, 40, true), .001f)
        assertEquals(oneFrame, settle(1, 60, false), .001f)
    }

    @Test
    fun lostVisibilityMissingDetectionsAndStreamChangesDiscardOldDisplayPoints() {
        val tracker = Tracker()
        val start = body(.5f, .9f)
        val next = start.offset(15, 3f)
        fun pick(time: Long, pose: Body?) =
            tracker.choose(
                time,
                listOfNotNull(pose),
                Ground(),
                ViewMap.fill(800, 600, false, pose?.width ?: 800, pose?.height ?: 600),
            )?.displayBody
        assertEquals(start, pick(0, start))
        val points = start.points.toMutableList()
        points[15] = Joint(Float.NaN, Float.NaN, .1f)
        val hidden = start.copy(points = points)
        assertFalse(pick(60, hidden)!!.points[15].visible)
        assertEquals(next[15], pick(120, next)!![15])
        assertNull(pick(180, null))
        assertEquals(start, pick(240, start))
        assertEquals(next, pick(500, next))
        val resized = start.copy(width = 1600, height = 1200)
        assertEquals(resized, pick(560, resized))
    }

    @Test
    fun drawnPoseAndGroundMarkerUseTheCurrentFrameWhenTheSubjectMoves() {
        val tracker = Tracker()
        val view = ViewMap.fill(800, 600, false, 800, 600)
        val first = body(.42f, .9f)
        val next = body(.53f, .9f)
        tracker.choose(0, listOf(first), Ground(), view)
        val person = tracker.choose(80, listOf(next), Ground(), view)!!
        assertEquals(next.anchor()!!.x, person.displayBody.anchor()!!.x, .0001f)
        assertEquals(next[11].x, person.displayBody[11].x, .001f)
        assertEquals(.4838f, person.scoringBody.anchor()!!.x, .0001f)
        assertSame(view, person.view)
    }

    @Test
    fun practiceAndSetupAgreeOnTheSameOffCenterSubject() {
        val person =
            Body(List(33) { Joint(.545f, if (it >= 27) .77f else .515f, 1f) }, 1920, 1080)
        val zone =
            Ground(listOf(P(.36f, .66f), P(.68f, .66f), P(.76f, .82f), P(.3f, .82f)))
        for (front in listOf(false, true)) {
            val setup = ViewMap.fill(900, 600, front, person.width, person.height)
            val practice = ViewMap.fill(1620, 1080, front, person.width, person.height)
            val drawn = Tracker().choose(0, listOf(person), zone, practice)!!
            val marker = setup.display(person.anchor()!!)
            val feet = drawn.view.display(drawn.displayBody.anchor()!!)
            assertEquals(marker.x, feet.x, .00001f)
            assertEquals(marker.y, feet.y, .00001f)
            assertEquals(if (front) 723.6f else 896.4f, feet.x * 1620, .001f)
            assertEquals(831.6f, feet.y * 1080, .001f)
            val shoulder = drawn.displayBody.points[11]
            assertEquals(556.2f, drawn.view.display(P(shoulder.x, shoulder.y)).y * 1080, .001f)
        }
    }

    @Test
    fun offCenterCropControlsBothTheFootMarkerAndTheGroundDecision() {
        val subject = body(.4f, .8f)
        val left = Ground(listOf(P(.1f, .75f), P(.35f, .75f), P(.35f, .95f), P(.1f, .95f)))
        // Entire 800x600 buffer is analyzed. Only its rightmost 600x600 is visible.
        val rear = ViewMap.fill(900, 900, false, 800, 600, left = 200)
        val front = ViewMap.fill(900, 900, true, 800, 600, left = 200)
        val chosen = Tracker().choose(0, listOf(subject), left, rear)!!
        val foot = chosen.view.display(chosen.displayBody.anchor()!!)
        assertEquals(.2f, foot.x, .0001f)
        assertTrue(left.contains(foot))
        assertNull(Tracker().choose(0, listOf(subject), left, front))
    }

    @Test
    fun followsOnePersonInsideZoneAndReacquiresAfterTheyLeave() {
        val tracker = Tracker()
        val a = body(.3f, .85f)
        val b = body(.72f, .75f)
        val c = body(.015f, 1f)
        val view = ViewMap.fill(800, 600, false, 800, 600)
        fun pick(t: Long, vararg ppl: Body) = tracker.choose(t, ppl.toList(), Ground(), view)
        val start = pick(0, a, b, c)!!
        assertTrue(start.displayBody.anchor()!!.x < .4f)
        val still = pick(100, a, body(.72f, 1f))!!
        assertEquals(start.id, still.id)
        assertNull(pick(200, b))
        assertNull(pick(250))
        assertNotEquals(start.id, pick(850, b)!!.id)
    }
}
