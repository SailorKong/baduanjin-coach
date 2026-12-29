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
    fun followsOnePersonInsideZoneAndReacquiresAfterTheyLeave() {
        val tracker = Tracker()
        val a = body(.3f, .85f)
        val b = body(.72f, .75f)
        val c = body(.015f, 1f)
        val view = ViewMap(800, 600, false)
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
