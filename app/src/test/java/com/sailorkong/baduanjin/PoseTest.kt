package com.sailorkong.baduanjin

import org.junit.Assert.*
import org.junit.Test

class PoseTest {
    @Test
    fun elbowIsMeasuredInPixelsEvenOnWideFramesAndCanSwapSides() {
        val points = MutableList(33) { Joint(.5f, .5f, 1f) }
        points[11] = Joint(.4f, .3f, 1f)
        points[13] = Joint(.5f, .5f, 1f)
        points[15] = Joint(.6f, .3f, 1f)
        val pose = Body(points, 200, 100)
        val direct = Features.measure(pose, Scale(20f, 20f, 60f))
        assertEquals(90f, direct[Metric.LE], .01f)
        assertTrue(direct[Metric.RE].isNaN())
        val flip = Features.measure(pose.mirror(), Scale(20f, 20f, 60f))
        assertEquals(90f, flip[Metric.RE], .01f)
    }
}
