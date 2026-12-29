package com.sailorkong.baduanjin

import com.sailorkong.baduanjin.Metric.*
import java.io.Reader

data class Hold(
    val form: Int,
    val cycle: Int,
    val time: Long,
    val label: String,
    val begin: Long = time - 1500,
    val end: Long = time + 1500,
) {
    val rule: Rule =
        when (form) {
            1,
            3 -> Rule(listOf(LS, RS, LE, RE), listOf(TILT))
            2 -> Rule(listOf(LE, RE, LS, RS), listOf(LK, RK, TILT))
            4 -> Rule(listOf(LINE, TILT), listOf(LE, RE), mapOf(NOSE to .45f), .6f)
            5 -> Rule(listOf(TILT, LK, RK), listOf(LINE))
            6 ->
                if (label == "上举") Rule(listOf(LS, RS, LE, RE), listOf(LK, RK))
                else
                    Rule(
                        listOf(LS, RS, LK, RK),
                        listOf(LE, RE),
                        mapOf(LW to 1.25f, RW to 1.25f),
                        .6f,
                    )
            7 -> Rule(listOf(LE, RE, LS, RS), listOf(LK, RK))
            8 -> Rule(listOf(LK, RK, TILT), listOf(LA, RA), mapOf(RISE to .055f), .7f)
            else -> error("Unknown form")
        }
}

class Catalog(private val all: List<Hold>) {
    fun forCourse(course: Course): List<Hold> {
        val active =
            all.filter {
                it.time in course.start until course.end &&
                    (course.form == 0 || it.form == course.form) &&
                    (course.mode != Mode.SINGLE || it.cycle == 1)
            }
        return active.mapIndexed { i, hold ->
            val form = Courses.repeated(hold.form)
            val before = active.getOrNull(i - 1)?.let { (hold.time + it.time) / 2 } ?: 0L
            val after = active.getOrNull(i + 1)?.let { (hold.time + it.time) / 2 } ?: course.end
            hold.copy(
                begin = maxOf(before, hold.begin, form.start, course.start),
                end = minOf(after, hold.end, form.end, course.end),
            )
        }
    }

    companion object {
        fun read(reader: Reader): Catalog =
            reader.buffered().use { r ->
                val sorted =
                    r.readLines()
                        .drop(1)
                        .filter { it.isNotBlank() }
                        .map {
                            val (form, rep, t, label) = it.split(',')
                            Hold(form.toInt(), rep.toInt(), t.toLong(), label)
                        }
                require(
                    sorted.isNotEmpty() && sorted.zipWithNext().all { (a, b) -> a.time < b.time }
                )
                Catalog(sorted)
            }
    }
}
