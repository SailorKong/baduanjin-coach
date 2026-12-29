package com.sailorkong.baduanjin

import org.junit.Assert.*
import org.junit.Test

class ScoreTest {
    @Test
    fun shapeUsesSixtyPercentWristDistanceAndTimingCountsOnce() {
        val rule = Rule(listOf(Metric.LE), listOf(), mapOf(Metric.LW to 1.25f), .6f)
        val target = Features(FloatArray(Metric.entries.size))
        val actual =
            Features(
                target.values.copyOf().apply {
                    this[Metric.LE.ordinal] = 15f
                    this[Metric.LW.ordinal] = .5f
                }
            )
        val result = Score.compare(rule, target, actual, 650)!!
        assertEquals(84f, result.shape, .01f)
        assertEquals(90f, result.rhythm, .01f)
        assertEquals(85.8f, result.total, .01f)
        assertEquals(Score.timing(-300), Score.timing(300), .001f)
    }
}
