package com.sailorkong.baduanjin

import java.io.File
import org.junit.Assert.*
import org.junit.Test

class ReferenceTest {
    private val assets =
        File("src/main/assets").takeIf { it.exists() } ?: File("app/src/main/assets")

    @Test
    fun oneAndSeveralCyclesUseOnlyTheirOwnKeyPoses() {
        val catalog = Catalog.read(File(assets, "holds.csv").reader())
        assertEquals(62, catalog.forCourse(Courses.full).size)
        for (form in 1..8) {
            assertEquals(if (form == 1) 1 else 2, catalog.forCourse(Courses.single(form)).size)
            val windows = catalog.forCourse(Courses.repeated(form))
            assertTrue(windows.zipWithNext().all { (a, b) -> a.end <= b.begin })
            assertTrue(windows.all { it.begin < it.time && it.end > it.time && it.form == form })
        }
    }
}
