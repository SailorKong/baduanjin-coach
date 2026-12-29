package com.sailorkong.baduanjin

import kotlin.math.abs

data class Rule(
    val main: List<Metric>,
    val extra: List<Metric> = emptyList(),
    val positions: Map<Metric, Float> = emptyMap(),
    val positionWeight: Float = 0f,
) {
    val metrics = main + extra + positions.keys

    init {
        require(main.isNotEmpty() && positionWeight in 0f..1f)
        require(positions.isEmpty() == (positionWeight == 0f))
        require(positions.values.all { it > 0f })
    }
}

data class Deviation(val metric: Metric, val difference: Float, val score: Float)

data class Rating(val shape: Float, val rhythm: Float, val offset: Long, val worst: Deviation?) {
    val total
        get() = .7f * shape + .3f * rhythm
}

object Score {
    private val angleX = floatArrayOf(5f, 10f, 15f, 20f, 30f, 45f, 60f)
    private val positionX = floatArrayOf(.1f, .2f, .3f, .4f, .6f, .8f, 1f)
    private val scores = floatArrayOf(100f, 95f, 90f, 80f, 65f, 40f, 0f)
    private val timeX = floatArrayOf(300f, 500f, 800f, 1000f, 1500f)
    private val timeY = floatArrayOf(100f, 95f, 85f, 75f, 60f)

    private fun interpolate(x: Float, xs: FloatArray, ys: FloatArray): Float {
        if (x <= xs[0]) return ys[0]
        for (i in 1..xs.lastIndex) if (x <= xs[i]) {
            val fraction = (x - xs[i - 1]) / (xs[i] - xs[i - 1])
            return ys[i - 1] + fraction * (ys[i] - ys[i - 1])
        }
        return 0f
    }

    fun timing(ms: Long) = interpolate(abs(ms).toFloat(), timeX, timeY)

    fun similarity(m: Metric, diff: Float, tolerance: Float = m.tolerance) =
        if (m.relative) interpolate(abs(diff) / tolerance, positionX, scores)
        else interpolate(abs(diff), angleX, scores)

    fun compare(rule: Rule, ref: Features, user: Features, offset: Long): Rating? {
        var worst: Deviation? = null
        fun group(ms: Collection<Metric>): Float? {
            var n = 0
            var sum = 0f
            for (m in ms) {
                val d = user[m] - ref[m]
                if (!d.isFinite()) continue
                val score = similarity(m, d, rule.positions[m] ?: m.tolerance)
                if (score < (worst?.score ?: 101f)) worst = Deviation(m, d, score)
                n++
                sum += score
            }
            return if (n > 0 && n * 2 >= ms.size) sum / n else null
        }
        val primary = group(rule.main) ?: return null
        val auxiliary = group(rule.extra)
        val angle = if (auxiliary == null) primary else .8f * primary + .2f * auxiliary
        val location =
            if (rule.positionWeight > 0f) group(rule.positions.keys) ?: return null else 0f
        val shape = angle * (1 - rule.positionWeight) + location * rule.positionWeight
        return Rating(shape, timing(offset), offset, worst)
    }
}
