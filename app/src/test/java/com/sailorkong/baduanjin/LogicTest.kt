package com.sailorkong.baduanjin

import org.junit.Assert.*
import org.junit.Test

class LogicTest {
    @Test
    fun practiceDirectionDoesNotAffectPreviewOrSavedGround() {
        val primary = Ground().moved(0, P(.35f, .38f))
        val secondary = Ground().moved(2, P(.88f, .89f))
        val rear = Settings().withGround(primary)
        val front = rear.copy(front = true).withGround(secondary)
        assertEquals(primary, front.copy(front = false).zone)
        assertEquals(secondary, front.copy(mirrored = true).zone)
        assertFalse(front.mirrored)
        val foot = P(.32f, .81f)
        val normal = ViewMap.fill(1620, 1080, false, 1280, 720)
        val reflected = ViewMap.fill(1620, 1080, true, 1280, 720)
        assertEquals(1f - normal.display(foot).x, reflected.display(foot).x, .00001f)
        assertEquals(normal.display(foot).y, reflected.display(foot).y, .00001f)
    }

    @Test
    fun historyJsonRetainsBreakdownAndReportsTheUsersSide() {
        val scores = listOf(FormScore(2, 88f, 85f, 95f, 4, 6))
        val summary = Summary(scores, .52f, listOf("右开弓，左肩偏低"), 1, 1)
        val entry =
            Entry.from(
                Courses.repeated(2),
                Settings(front = false, mirrored = true),
                90000L,
                true,
                "Full",
                summary,
            )
        val actual = entry.decode()
        assertEquals(summary.copy(notes = listOf("左开弓，右肩偏低")), actual)
        assertEquals(10, entry.courseId)
        assertEquals(88f, entry.total, .01f)
        assertTrue(entry.mirror && !entry.front && entry.complete)
    }

    @Test
    fun mixedRuleDoesNotAwardMissingPositionData() {
        val user = Features(FloatArray(Metric.entries.size) { 100f })
        val ref = Features(user.values.copyOf())
        for ((form, label, missing) in
            listOf(
                Triple(4, "右后瞧", listOf(Metric.NOSE)),
                Triple(6, "攀足", listOf(Metric.LW, Metric.RW)),
                Triple(8, "回落", listOf(Metric.RISE)),
            )) {
            val rule = Hold(form, 1, 10000, label).rule
            val v = Features(user.values.copyOf())
            for (m in missing) v.values[m.ordinal] = Float.NaN
            assertNull(Score.compare(rule, ref, v, 0))
        }
    }

    @Test
    fun displacementDoesNotDependOnImageSizeOrCameraMirror() {
        val points = MutableList(33) { Joint(.5f, .5f, 1f) }
        points[0] = Joint(.5f, .16f, 1f)
        points[11] = Joint(.61f, .24f, 1f)
        points[12] = Joint(.39f, .24f, 1f)
        points[23] = Joint(.55f, .54f, 1f)
        points[24] = Joint(.45f, .54f, 1f)
        for (i in 27..32) points[i] = Joint(.5f, .96f, 1f)
        for (dim in listOf(720, 1440)) {
            val standing = Body(points, dim * 16 / 9, dim)
            val scale = Scale.from(standing)!!
            val up =
                standing.copy(
                    points = points.mapIndexed { i, k -> if (i < 25) k.copy(y = k.y - .04f) else k }
                )
            assertEquals(.05f, Features.measure(up, scale)[Metric.RISE], .0001f)
            assertEquals(.05f, Features.measure(up.mirror(), scale)[Metric.RISE], .0001f)
        }
    }
}
