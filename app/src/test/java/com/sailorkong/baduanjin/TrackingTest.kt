package com.sailorkong.baduanjin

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

    @Test
    fun drawnPoseAndGroundMarkerUseTheCurrentFrameWhenTheSubjectMoves() {
        val tracker = Tracker()
        val view = ViewMap.fill(800, 600, false, 800, 600)
        val first = body(.42f, .9f)
        val next = body(.53f, .9f)
        tracker.choose(0, listOf(first), Ground(), view)
        val person = tracker.choose(80, listOf(next), Ground(), view)!!
        assertEquals(next.anchor()!!.x, person.body.anchor()!!.x, .0001f)
        assertEquals(next[11].x, person.body[11].x, .001f)
        assertEquals(.4838f, person.smoothed.anchor()!!.x, .0001f)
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
            val feet = drawn.view.display(drawn.body.anchor()!!)
            assertEquals(marker.x, feet.x, .00001f)
            assertEquals(marker.y, feet.y, .00001f)
            assertEquals(if (front) 723.6f else 896.4f, feet.x * 1620, .001f)
            assertEquals(831.6f, feet.y * 1080, .001f)
            val shoulder = drawn.body.points[11]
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
        val foot = chosen.view.display(chosen.body.anchor()!!)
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
        assertTrue(start.body.anchor()!!.x < .4f)
        val still = pick(100, a, body(.72f, 1f))!!
        assertEquals(start.id, still.id)
        assertNull(pick(200, b))
        assertNull(pick(250))
        assertNotEquals(start.id, pick(850, b)!!.id)
    }
}
