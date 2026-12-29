package com.sailorkong.baduanjin

import kotlin.math.*

// Match PreviewView.FILL_CENTER. Front camera reflection affects display only.
data class ViewMap(val w: Int, val h: Int, val front: Boolean) {
    fun display(body: Body, point: P): P {
        val k = max(w.toFloat() / body.width, h.toFloat() / body.height)
        val x = .5f + (point.x - .5f) * k * body.width / w
        val y = .5f + (point.y - .5f) * k * body.height / h
        return P(if (front) 1 - x else x, y)
    }
}

data class Tracked(val body: Body, val id: Long)

class Tracker {
    private data class Option(val body: Body, val ground: P, val priority: Float)

    private var last: P? = null
    private var seen = -1000L
    private var previous: Body? = null
    private var id = 0L

    fun choose(ms: Long, candidates: List<Body>, area: Ground, view: ViewMap): Tracked? {
        val old = last?.takeIf { ms - seen < 550 }
        val options =
            candidates.mapNotNull { body ->
                val raw = body.anchor() ?: return@mapNotNull null
                val feet = view.display(body, raw)
                val close = old != null && (old - feet).length() < .16f
                if (!area.contains(feet, if (close) .025f else 0f)) return@mapNotNull null
                val joints = body.points.filter { it.visible }
                if (joints.size < 8) return@mapNotNull null
                val areaFraction =
                    (joints.maxOf { it.x } - joints.minOf { it.x }) *
                        (joints.maxOf { it.y } - joints.minOf { it.y })
                val confidence = joints.map { it.confidence }.average().toFloat()
                Option(body, feet, areaFraction * .75f + confidence * .25f)
            }
        val chosen =
            if (old == null) options.maxByOrNull { it.priority }
            else
                options
                    .filter { (it.ground - old).length() < .18f }
                    .maxByOrNull { it.priority * .18f - (it.ground - old).length() }
        if (chosen == null) return null
        if (old == null) {
            id++
            previous = null
        }
        val prior = previous
        val b = chosen.body
        val alpha = if (ms - seen > 200) 1f else .58f
        val smoothed =
            if (prior == null || prior.width != b.width || prior.height != b.height) b
            else
                b.copy(
                    points =
                        b.points.mapIndexed { i, k ->
                            val before = prior.points[i]
                            if (!before.visible || !k.visible) k
                            else
                                Joint(
                                    before.x + (k.x - before.x) * alpha,
                                    before.y + (k.y - before.y) * alpha,
                                    k.confidence,
                                )
                        }
                )
        seen = ms
        previous = smoothed
        last = old?.let { it * .35f + chosen.ground * .65f } ?: chosen.ground
        return Tracked(smoothed, id)
    }
}

// Take scales from the entrant's upright stance. Re-zero the rise signal during the
// eighth form's neutral opening so that a changed standing position does not look like a heel rise.
class Measurement(private val mirror: Boolean) {
    private var target = -1L
    private val first = mutableListOf<Scale>()
    private val neutral = mutableListOf<Float>()
    private var baseline: Scale? = null

    fun update(tracked: Tracked, time: Long?): Features? {
        if (tracked.id != target) {
            target = tracked.id
            first.clear()
            neutral.clear()
            baseline = null
        }
        val body = if (mirror) tracked.body.mirror() else tracked.body
        if (first.size < 14 && body.pelvis.y > body.shoulder.y) {
            Scale.from(body)?.let { value ->
                first += value
                baseline = Scale.median(first)
            }
        }
        if (
            time != null && time in 655600L..658100L && body.centerY.isFinite() && neutral.size < 80
        ) {
            neutral += body.centerY
            baseline = baseline?.copy(centerY = neutral.mid())
        }
        return Features.measure(body, baseline ?: return null)
    }
}
