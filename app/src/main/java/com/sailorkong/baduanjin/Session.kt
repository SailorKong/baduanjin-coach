package com.sailorkong.baduanjin

import com.sailorkong.baduanjin.Metric.*
import kotlin.math.*

data class EventResult(val hold: Hold, val rating: Rating?, val status: String, val person: Long?)

data class FormScore(
    val form: Int,
    val total: Float,
    val shape: Float,
    val rhythm: Float,
    val matched: Int,
    val scheduled: Int,
)

data class Summary(
    val forms: List<FormScore>,
    val coverage: Float,
    val notes: List<String>,
    val missing: Int,
    val uncertain: Int,
) {
    val scheduled
        get() = forms.sumOf { it.scheduled }

    val matched
        get() = forms.sumOf { it.matched }

    val shape
        get() = forms.map { it.shape }.avg()

    val rhythm
        get() = forms.map { it.rhythm }.avg()

    val total
        get() = forms.map { it.total }.avg()
}

private fun List<Float>.avg() = if (isEmpty()) 0f else average().toFloat()

private data class Tick(val time: Long, val data: Features, val person: Long)

// All methods run on one owner thread. The clock always advances independently of detections.
class Session(val course: Course, catalog: Catalog, private val template: Reference) {
    private val schedule = catalog.forCourse(course)
    private val observations = ArrayDeque<Tick>()
    private val results = mutableListOf<EventResult>()
    private var next = 0
    private var last = -1L
    private var validMs = 0L
    private var lastVisible = false
    private var expectedMs = 0L
    private var closed: Summary? = null
    val recent
        get() = results.lastOrNull()

    val current
        get() = schedule.getOrNull(next)

    val events
        get() = results.toList()

    fun accept(localMs: Long, frame: Features?, person: Long = 0) {
        if (closed != null || localMs < 0 || localMs > course.duration || localMs <= last) return
        val time = course.sourceMs(localMs)
        count(localMs)
        while (next < schedule.size && schedule[next].end <= time) resolve(schedule[next++])
        if (frame != null) {
            observations.addLast(Tick(time, frame, person))
        }
        while (observations.isNotEmpty() && observations.first().time < time - 10000) observations
            .removeFirst()
        last = localMs
        lastVisible = frame != null
    }

    private fun count(to: Long) {
        val from = course.sourceMs(max(0L, last))
        val until = course.sourceMs(to)
        val dt = (min(706000L, until) - max(42000L, from)).coerceAtLeast(0)
        expectedMs += dt
        if (lastVisible) validMs += min(dt, 200L)
    }

    private fun resolve(hold: Hold, until: Long = hold.end) {
        // Select the tracked person nearest the target time. A later entrant cannot erase
        // a captured pose or supply the other half of a different person's movement.
        val owner =
            observations
                .filter { it.time in hold.begin until until }
                .minByOrNull { abs(hold.time - it.time) }
                ?.person
        val history = observations.filter { it.person == owner }
        val ticks = history.filter { it.time in hold.begin until until }
        val target = template.hold(hold.time)
        val candidate = findMatch(ticks, hold, target, history)
        val match = candidate?.takeIf { movementObserved(hold, it, target, history) }
        val status =
            when {
                ticks.isEmpty() -> "未检测到人体"
                candidate == null -> "关键点不足"
                match == null -> "未完成动作"
                else -> "已匹配"
            }
        results.add(EventResult(hold, match, status, owner))
    }

    private fun movementObserved(
        h: Hold,
        r: Rating,
        target: Features,
        history: List<Tick>,
    ): Boolean {
        val t = h.time + r.offset
        val window = history.filter { it.time in t - 205..t + 205 }
        val actual = Features.median(window.map { it.data })
        val prior = history.filter { it.time in t - 6000..t - 220 }
        fun span(m: Metric): Float {
            val all = (prior + window).map { it.data[m] }.filter { it.isFinite() }.sorted()
            if (all.size < 3) return 0f
            return all[all.lastIndex - all.size / 12] - all[all.size / 12]
        }
        // Require the right side and a recognizable pose before timing can earn points.
        // A double arm raise passes through shoulder height without making a bow or a punch.
        fun sided(left: Metric, right: Metric, minimum: Float): Boolean {
            val direction = sign(target[left] - target[right])
            return direction * (actual[left] - actual[right]) >= minimum
        }
        // A forward fold can also produce an apparent shoulder angle near 180 degrees.
        val wristClearance = listOf(actual[LW], actual[RW]).mid()
        val handsHigh = !wristClearance.isFinite() || wristClearance > 1.9f
        return when (h.form) {
            1 -> handsHigh && min(actual[LS], actual[RS]) > 100f && max(span(LS), span(RS)) > 18f
            2 ->
                sided(LE, RE, 25f) &&
                    min(actual[LS], actual[RS]) > 35f &&
                    max(actual[LS], actual[RS]) < 145f &&
                    max(span(LS), span(RS)) > 14f
            3 ->
                sided(LS, RS, 40f) &&
                    max(actual[LS], actual[RS]) > 78f &&
                    max(span(LS), span(RS)) > 20f
            4 -> {
                val bentElbow = listOf(actual[LE], actual[RE]).any { it.isFinite() && it < 100f }
                val armsUp = listOf(actual[LS], actual[RS]).any { it.isFinite() && it > 85f }
                !bentElbow &&
                    !armsUp &&
                    abs(actual[TILT]) < 19f &&
                    actual[NOSE] * sign(target[NOSE]) > max(.08f, abs(target[NOSE]) * .28f) &&
                    span(NOSE) > .05f
            }
            5 ->
                actual[TILT] * sign(target[TILT]) > max(9f, abs(target[TILT]) * .25f) &&
                    abs(actual[TILT]) < 100f &&
                    span(TILT) > 6f
            6 ->
                if (h.label == "上举")
                    handsHigh &&
                        min(actual[LS], actual[RS]) > 80f &&
                        (max(span(LS), span(RS)) > 10f ||
                            (max(span(LW), span(RW)) > .4f && actual[LW] > 2f))
                else listOf(actual[LW], actual[RW]).mid() < 1.18f && max(span(LW), span(RW)) > .28f
            7 ->
                sided(LE, RE, 20f) &&
                    max(actual[LS], actual[RS]) < 70f &&
                    maxOf(span(LE), span(RE), span(LS), span(RS)) > 9f
            8 -> {
                // Raising the arms moves the shoulder midpoint even with both heels planted.
                if (!(max(actual[LS], actual[RS]) < 55f)) return false
                val base = prior.filter { it.time in t - 3500..t - 800 }.map { it.data[RISE] }
                if (h.label == "提踵") actual[RISE] > .012f && actual[RISE] - base.mid() > .009f
                else
                    results.lastOrNull()?.let { prev ->
                        prev.person == history.firstOrNull()?.person &&
                            prev.hold.form == 8 &&
                            prev.hold.cycle == h.cycle &&
                            prev.rating != null &&
                            prior.any { it.time > t - 3400 && it.data[RISE] - actual[RISE] > .011f }
                    } == true
            }
            else -> false
        }
    }

    // Fixed endpoints and a 100 ms band keep a short local DTW path from erasing the timing error.
    private fun pathCost(h: Hold, end: Long, history: List<Tick>): Float {
        val past = history.filter { it.time in end - 900..end }
        if (past.size < 5) return .035f
        val length = 8
        val d = Array(length + 1) { FloatArray(length + 1) { Float.POSITIVE_INFINITY } }
        d[0][0] = 0f
        for (i in 1..length) {
            val time = end - (length - i) * 100
            val q = past.minBy { abs(it.time - time) }
            if (abs(q.time - time) > 160) return .035f
            for (j in max(1, i - 1)..min(length, i + 1)) {
                val ref = template.at(h.time - (length - j) * 100)
                var n = 0
                var diff = 0f
                for (m in h.rule.metrics) {
                    val delta = abs(q.data[m] - ref[m])
                    if (delta.isFinite()) {
                        diff += (delta / if (m.relative) m.tolerance else 60f).coerceAtMost(1f)
                        n++
                    }
                }
                val cell = if (n > 0) diff / n else 1f
                d[i][j] = cell + minOf(d[i - 1][j - 1], d[i - 1][j] + .02f, d[i][j - 1] + .02f)
            }
        }
        return d[length][length] / length
    }

    private fun findMatch(
        ticks: List<Tick>,
        hold: Hold,
        target: Features,
        history: List<Tick>,
    ): Rating? {
        if (ticks.size < 3) return null
        var cost = Double.POSITIVE_INFINITY
        var choice: Rating? = null
        for (tick in ticks) {
            val local = ticks.filter { abs(it.time - tick.time) <= 205 }
            if (local.size < 3 || local.last().time - local.first().time < 140) continue
            val actual = Features.median(local.map { it.data })
            val offset = tick.time - hold.time
            val result = Score.compare(hold.rule, target, actual, offset) ?: continue
            val distance =
                hold.rule.metrics
                    .mapNotNull { metric ->
                        val diff = abs(actual[metric] - target[metric])
                        if (!diff.isFinite()) null
                        else
                            (diff / if (metric.relative) metric.tolerance else 60f).coerceAtMost(1f)
                    }
                    .avg()
            val value =
                distance +
                    (100 - result.shape) * .01 +
                    abs(offset) * .000006 +
                    .85 * pathCost(hold, tick.time, history)
            if (value < cost) {
                cost = value
                choice = result
            }
        }
        return choice
    }

    fun finish(at: Long): Summary {
        closed?.let {
            return it
        }
        val end = at.coerceIn(0L, course.duration)
        if (end > last) count(end)
        val stop = course.sourceMs(end)
        while (next < schedule.size && schedule[next].time <= stop) {
            val h = schedule[next++]
            resolve(h, min(stop, h.end))
        }
        observations.clear()
        val forms =
            results
                .groupBy { it.hold.form }
                .map { (form, items) ->
                    val cycles = items.groupBy { it.hold.cycle }.values
                    fun aggregate(fn: (Rating) -> Float) =
                        cycles.map { reps -> reps.map { it.rating?.let(fn) ?: 0f }.avg() }.avg()
                    FormScore(
                        form,
                        aggregate { it.total },
                        aggregate { it.shape },
                        aggregate { it.rhythm },
                        items.count { it.rating != null },
                        items.size,
                    )
                }
        val notes = mutableListOf<String>()
        val missing = results.count { it.status == "未检测到人体" }
        val uncertain = results.count { it.status == "关键点不足" }
        val missed = results.count { it.status == "未完成动作" }
        if (missed > 0) notes.add("有 ${missed} 个定式未匹配到对应动作")
        if (missing > 0) notes.add("有 ${missing} 个定式未检测到人体")
        if (uncertain > 0) notes.add("有 ${uncertain} 个定式关键点不足")
        results
            .filter { (it.rating?.worst?.score ?: 100f) < 95f }
            .sortedBy { it.rating!!.worst!!.score }
            .distinctBy { it.hold.form }
            .take(2)
            .forEach { e ->
                val d = e.rating!!.worst!!
                val unit =
                    if (d.metric.relative) "${(abs(d.difference)*100).roundToInt()}%"
                    else "${abs(d.difference).roundToInt()}°"
                notes.add(
                    "第${Courses.numbers[e.hold.form]}式 · ${e.hold.label}，${d.metric.label}与示范相差 $unit"
                )
            }
        results
            .mapNotNull { it.rating }
            .maxByOrNull { abs(it.offset) }
            ?.let {
                if (abs(it.offset) > 500)
                    notes.add(
                        "最大节奏偏差  ${if(it.offset>0)"滞后" else "提前"} ${(abs(it.offset)/100f).roundToInt()/10f} 秒"
                    )
            }
        if (notes.isEmpty()) notes.add(if (results.isEmpty()) "尚未到达首个定式" else "已完成定式与示范接近")
        return Summary(
                forms,
                if (expectedMs > 0) validMs.toFloat() / expectedMs else 0f,
                notes.take(4),
                missing,
                uncertain,
            )
            .also { closed = it }
    }
}
