package com.sailorkong.baduanjin

import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

class ReplayTest {
    private val assets = File("src/main/assets").takeIf{it.exists()} ?: File("app/src/main/assets")
    private val catalog = Catalog.read(File(assets,"holds.csv").reader())
    private val reference by lazy {
        val file=File(assets,"generated/features.bin")
        assumeTrue("Requires local demonstration template",file.isFile)
        Reference.read(file.inputStream())
    }
    private fun run(course: Course, delay: Long=0, input: (Long)->Features? = {reference.at(it)}): Summary {
        val session=Session(course,catalog,reference)
        for (ms in 0 until course.duration step 100L) {
            session.accept(ms, input(course.sourceMs(ms-delay)))
        }
        return session.finish(course.duration)
    }
    @Test fun replayAllSeventeenPrograms() {
        for(c in Courses.all) {
            val r=run(c)
            println("course="+c.id+" total="+r.total+" scored="+r.matched+"/"+r.scheduled)
            assertEquals("missed form in course "+c.id,r.scheduled,r.matched)
            assertTrue("low score for "+c.id,r.total>=97f)
        }
    }

    @Test fun standingStillCannotEarnAHeelRaiseOrARelease() {
        val score=run(Courses.repeated(8)) { reference.at(657000) }
        assertEquals(0,score.matched)
        assertEquals(0f,score.total,.01f)
    }

    @Test fun oneSecondDelayPreservesShapeButCostsRhythm() {
        val score=run(Courses.full,1000)
        println("delayed "+score.forms)
        assertTrue(score.shape > 94)
        assertTrue(score.rhythm in 68f..82f)
        assertTrue(score.forms.all { it.rhythm < 84f })
    }
    @Test fun noPersonIsACompleteSessionWithNoScore() {
        val score=run(Courses.full) { null }
        assertEquals(8,score.forms.size)
        assertEquals(62,score.missing)
        assertEquals(0f,score.total,0f)
        assertEquals(0f,score.coverage,0f)
    }
}
