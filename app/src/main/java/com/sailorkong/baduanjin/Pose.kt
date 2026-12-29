package com.sailorkong.baduanjin

import kotlin.math.*

data class Joint(val x: Float, val y: Float, val confidence: Float) {
    val visible
        get() = confidence >= .32f && x in -.08f..1.08f && y in -.08f..1.08f
}

data class Body(val points: List<Joint>, val width: Int, val height: Int) {
    operator fun get(i: Int): P {
        val k = points[i]
        return if (k.visible) P(k.x * width, k.y * height) else P(Float.NaN, Float.NaN)
    }

    val shoulder
        get() = (get(11) + get(12)) * .5f

    val pelvis
        get() = (get(23) + get(24)) * .5f

    val centerY
        get() = (shoulder.y + pelvis.y) * .5f

    fun mirror() =
        Body(
            List(33) { i ->
                val k =
                    points[
                        when (i) {
                            0 -> 0
                            in 1..3 -> i + 3
                            in 4..6 -> i - 3
                            else -> if (i % 2 == 1) i + 1 else i - 1
                        }]
                k.copy(x = 1f - k.x)
            },
            width,
            height,
        )

    fun anchor(): P? {
        fun foot(j: Int): P? {
            val ankle = get(27 + j)
            val heel = get(29 + j)
            val toe = get(31 + j)
            return when {
                toe.x.isFinite() && heel.x.isFinite() -> (toe + heel) * .5f
                toe.x.isFinite() -> toe
                heel.x.isFinite() -> heel
                ankle.x.isFinite() -> ankle + P(0f, height * .022f)
                else -> null
            }
        }
        val l = foot(0)
        val r = foot(1)
        val v = if (l != null && r != null) (l + r) * .5f else l ?: r ?: return null
        return P(v.x / width, v.y / height)
    }
}

fun List<Float>.mid(): Float {
    val values = filter { it.isFinite() }.sorted()
    if (values.isEmpty()) return Float.NaN
    return (values[values.size / 2] + values[(values.size - 1) / 2]) * .5f
}

data class Scale(
    val shoulderWidth: Float,
    val torso: Float,
    val height: Float,
    val centerY: Float = Float.NaN,
    val nose: Float = 0f,
) {
    companion object {
        fun from(p: Body): Scale? {
            val sw = (p[11] - p[12]).length()
            val body = (p.shoulder - p.pelvis).length()
            if (!(sw > p.height * .035f && body > p.height * .06f)) return null
            val height = (p.anchor()?.y?.times(p.height)?.minus(p[0].y) ?: Float.NaN)
            return Scale(
                sw,
                body,
                if (height > body * 1.6f) height else body * 2.7f,
                p.centerY,
                (p[0].x - p.shoulder.x).takeIf { it.isFinite() } ?: 0f,
            )
        }

        fun median(items: List<Scale>) =
            Scale(
                items.map { it.shoulderWidth }.mid(),
                items.map { it.torso }.mid(),
                items.map { it.height }.mid(),
                items.map { it.centerY }.mid(),
                items.map { it.nose }.mid(),
            )
    }
}

enum class Metric(val label: String, val tolerance: Float = 0f) {
    LE("左肘"),
    RE("右肘"),
    LS("左肩"),
    RS("右肩"),
    LH("左髋"),
    RH("右髋"),
    LK("左膝"),
    RK("右膝"),
    LA("左踝"),
    RA("右踝"),
    TILT("躯干侧倾"),
    LINE("双肩倾斜"),
    NOSE("转头偏移", .45f),
    LW("左腕踝距", 1.25f),
    RW("右腕踝距", 1.25f),
    RISE("身体起伏", .055f);

    val relative
        get() = tolerance > 0f
}

data class Features(val values: FloatArray) {
    operator fun get(m: Metric) = values[m.ordinal]

    companion object {
        fun measure(p: Body, scale: Scale): Features {
            fun degrees(rad: Double) = Math.toDegrees(rad).toFloat()
            fun angle(a: Int, b: Int, c: Int): Float {
                val u = p[a] - p[b]
                val v = p[c] - p[b]
                val denominator = u.length() * v.length()
                if (!(denominator > 1e-4f)) return Float.NaN
                return degrees(
                    acos(((u.x * v.x + u.y * v.y) / denominator).coerceIn(-1f, 1f).toDouble())
                )
            }
            val trunk = p.shoulder - p.pelvis
            val shoulders = p[11] - p[12]
            return Features(
                floatArrayOf(
                    angle(11, 13, 15),
                    angle(12, 14, 16),
                    angle(13, 11, 23),
                    angle(14, 12, 24),
                    angle(11, 23, 25),
                    angle(12, 24, 26),
                    angle(23, 25, 27),
                    angle(24, 26, 28),
                    angle(25, 27, 31),
                    angle(26, 28, 32),
                    degrees(atan2(trunk.x.toDouble(), -trunk.y.toDouble())),
                    degrees(atan2(shoulders.y.toDouble(), abs(shoulders.x.toDouble()))),
                    (p[0].x - p.shoulder.x - scale.nose) / scale.shoulderWidth,
                    (p[15] - p[27]).length() / scale.torso,
                    (p[16] - p[28]).length() / scale.torso,
                    (scale.centerY - p.centerY) / scale.height,
                )
            )
        }

        fun median(frames: List<Features>) =
            Features(FloatArray(Metric.entries.size) { i -> frames.map { it.values[i] }.mid() })
    }
}
