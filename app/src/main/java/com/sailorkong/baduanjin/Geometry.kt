package com.sailorkong.baduanjin

import kotlin.math.abs
import kotlin.math.hypot

data class P(val x: Float, val y: Float) {
    operator fun plus(p: P) = P(x + p.x, y + p.y)

    operator fun minus(p: P) = P(x - p.x, y - p.y)

    operator fun times(t: Float) = P(x * t, y * t)

    fun length() = hypot(x, y)

    fun clamp() = P(x.coerceIn(0f, 1f), y.coerceIn(0f, 1f))
}

// Coordinates are fractions of the displayed view, after crop, rotation and preview mirroring.
data class Ground(
    val vertices: List<P> = listOf(P(.21f, .53f), P(.79f, .53f), P(.98f, .987f), P(.02f, .987f))
) {
    init {
        require(valid(vertices))
    }

    private val matrix = homography(vertices)

    fun project(p: P): P {
        val m = matrix
        val d = m[6] * p.x + m[7] * p.y + 1
        return P(
            ((m[0] * p.x + m[1] * p.y + m[2]) / d).toFloat(),
            ((m[3] * p.x + m[4] * p.y + m[5]) / d).toFloat(),
        )
    }

    fun contains(p: P, margin: Float = 0f): Boolean {
        val q = project(p)
        return q.x in -margin - .00001f..1.00001f + margin &&
            q.y in -margin - .00001f..1.00001f + margin
    }

    fun moved(index: Int, p: P): Ground {
        val points = vertices.toMutableList().also { it[index] = p.clamp() }
        return if (valid(points)) Ground(points) else this
    }

    fun shifted(d: P): Ground {
        val delta =
            P(
                d.x.coerceIn(-vertices.minOf { it.x }, 1f - vertices.maxOf { it.x }),
                d.y.coerceIn(-vertices.minOf { it.y }, 1f - vertices.maxOf { it.y }),
            )
        return Ground(vertices.map { (it + delta).clamp() })
    }

    companion object {
        fun valid(v: List<P>): Boolean =
            v.size == 4 &&
                v.all { it.x in 0f..1f && it.y in 0f..1f } &&
                v[1].x - v[0].x > .1f &&
                v[2].x - v[3].x > .1f &&
                v[3].y - v[0].y > .08f &&
                v[2].y - v[1].y > .08f &&
                v.indices.all { i ->
                    val a = v[(i + 1) % 4] - v[i]
                    val b = v[(i + 2) % 4] - v[(i + 1) % 4]
                    a.x * b.y - a.y * b.x > .012f
                }

        // Solve the eight independent coefficients of H with h33 = 1.
        private fun homography(v: List<P>): DoubleArray {
            val rows =
                Array(8) { i ->
                    val x = v[i / 2].x.toDouble()
                    val y = v[i / 2].y.toDouble()
                    val u = if (i / 2 in 1..2) 1.0 else 0.0
                    val w = if (i >= 4) 1.0 else 0.0
                    if (i % 2 == 0) doubleArrayOf(x, y, 1.0, 0.0, 0.0, 0.0, -u * x, -u * y, u)
                    else doubleArrayOf(0.0, 0.0, 0.0, x, y, 1.0, -w * x, -w * y, w)
                }
            for (i in 0..7) {
                val k = (i..7).maxBy { abs(rows[it][i]) }
                val temp = rows[i]
                rows[i] = rows[k]
                rows[k] = temp
                val div = rows[i][i]
                if (abs(div) < 1e-10) return DoubleArray(8) { Double.NaN }
                for (j in i..8) rows[i][j] /= div
                for (r in 0..7) if (r != i) {
                    val factor = rows[r][i]
                    for (j in i..8) rows[r][j] -= rows[i][j] * factor
                }
            }
            return DoubleArray(8) { rows[it][8] }
        }
    }
}
