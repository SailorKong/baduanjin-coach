package com.sailorkong.baduanjin

import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min

/** A causal filter for drawing, independent of person selection and scoring. */
internal class OverlayFilter {
    // Keep two observations and one output, never a chain of previous frames.
    private class Sample(val raw: Body, val shown: Body, val older: Body?, val interval: Long) {
        fun expectedStep(i: Int, elapsedMs: Long): P {
            if (older == null || !older.points[i].visible) return P(0f, 0f)
            return (raw[i] - older[i]) * (elapsedMs.toFloat() / interval)
        }
    }

    private var previous: Sample? = null

    fun reset() {
        previous = null
    }

    fun update(raw: Body, elapsedMs: Long): Body {
        val last = previous?.takeIf {
            elapsedMs in 1L..200L && it.raw.width == raw.width && it.raw.height == raw.height
        }
        val shown = if (last == null) raw else smooth(raw, last, elapsedMs)
        previous = Sample(raw, shown, last?.raw, elapsedMs)
        return shown
    }

    private fun smooth(raw: Body, last: Sample, elapsedMs: Long): Body {
        // Distances use source pixels before crop and mirroring. Bound the reference
        // length for deep bends and fall back when shoulders or hips are occluded.
        val torso = (raw.shoulder - raw.pelvis).length()
        val scale =
            if (torso.isFinite()) torso.coerceIn(raw.height * .07f, raw.height * .5f)
            else raw.height * .15f
        val shift = ((raw.shoulder - last.raw.shoulder) + (raw.pelvis - last.raw.pelvis)) * .5f
        // Exponential decay depends on time, not on a fixed number of frames.
        // Normalize plausible step sizes to a 67 ms interval (about 15 fps).
        val retention = exp(-elapsedMs / 195f)
        val stepScale = scale * (elapsedMs / 67f).coerceIn(.75f, 2f)

        val points = raw.points.mapIndexed { i, joint ->
            val prior = last.shown.points[i]
            if (!joint.visible || !prior.visible) return@mapIndexed joint
            val point = raw[i]
            val from = last.shown[i]
            val delta = point - from
            val distance = delta.length()
            if (distance == 0f) return@mapIndexed joint
            fun alongMotion(p: P) = (p.x * delta.x + p.y * delta.y) / distance

            // Two observations pulling in the same direction catch up faster.
            // Alternating offsets around a held pose do not get this extra gain.
            val along = alongMotion(last.raw[i] - from)
            val motion = (distance + along.coerceIn(0f, distance)) / scale
            val leg = i >= 25
            val quiet = if (leg) .05f else .035f
            val fast = if (leg) .22f else .155f
            val t = ((motion - quiet) / (fast - quiet)).coerceIn(0f, 1f)
            var keep = retention * (1f - t * t * (3f - 2f * t))

            // Look for isolated jumps relative to the trunk. Allow much faster
            // gestures at the elbows and wrists than at the knees and feet.
            val limit =
                stepScale * when (i) {
                    in 13..22 -> .50f
                    in 25..32 -> .10f
                    else -> .17f
                }
            if (distance > limit && along < .35f * distance) {
                val step = point - last.raw[i]
                val relative = if (shift.x.isFinite()) step - shift else step
                val jump = minOf(distance, step.length(), relative.length())
                if (jump > limit) {
                    val strength = ((jump - limit) / (.5f * limit)).coerceAtMost(1f)
                    val expected = alongMotion(last.expectedStep(i, elapsedMs))
                    keep =
                        if (expected >= .40f * distance) {
                            // Sustained fast movement should stay on the current frame.
                            keep * (1f - strength)
                        } else {
                            // Never hold an unconfirmed jump more than 19% of a torso back.
                            max(keep, strength * min(.88f, .19f * scale / distance))
                        }
                }
            }
            joint.copy(
                x = joint.x + (prior.x - joint.x) * keep,
                y = joint.y + (prior.y - joint.y) * keep,
            )
        }
        return raw.copy(points = points)
    }
}
