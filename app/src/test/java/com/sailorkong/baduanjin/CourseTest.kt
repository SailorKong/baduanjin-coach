package com.sailorkong.baduanjin

import org.junit.Assert.*
import org.junit.Test

class CourseTest {
    @Test
    fun singleAndRepeatedClipsUseLocalTime() {
        val second = Courses.single(2)
        assertEquals(135000L, second.sourceMs(0))
        assertEquals(35000L, second.duration)
        assertEquals(90000L, Courses.repeated(2).duration)
        assertEquals(0L, second.localMs(135000))
        assertEquals(17, Courses.all.size)
    }
}
