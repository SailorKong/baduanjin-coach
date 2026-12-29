package com.sailorkong.baduanjin

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp
import kotlin.math.*

private val links =
    listOf(
        11 to 12,
        11 to 13,
        13 to 15,
        12 to 14,
        14 to 16,
        11 to 23,
        12 to 24,
        23 to 24,
        23 to 25,
        25 to 27,
        24 to 26,
        26 to 28,
        27 to 31,
        28 to 32,
    )
val Match = Color(0xFF7DF1C3)
private val Warm = Color(0xFFFFD980)
private val Off = Color(0xFFFF936F)

private fun color(score: Float?) =
    when {
        score == null -> White.copy(.75f)
        score >= 85f -> Match
        score >= 65f -> Warm
        else -> Off
    }

@Composable
fun Skeleton(
    t: Tracked?,
    view: ViewMap,
    ref: Features?,
    user: Features?,
    mirror: Boolean,
    metrics: List<Metric>,
) {
    if (t == null) return
    val body = t.body
    Canvas(Modifier.fillMaxSize()) {
        fun map(v: P): Offset {
            val p = view.display(body, v)
            return Offset(p.x * size.width, p.y * size.height)
        }
        fun point(j: Int): Offset? {
            val k = body.points[j]
            if (!k.visible) return null
            return map(P(k.x, k.y))
        }
        for ((a, b) in links) {
            val v = point(a) ?: continue
            val u = point(b) ?: continue
            drawLine(Ink.copy(.6f), v, u, 6.dp.toPx(), StrokeCap.Round)
            drawLine(Match.copy(.85f), v, u, 3.dp.toPx(), StrokeCap.Round)
        }
        for (j in listOf(11, 12, 13, 14, 15, 16, 23, 24, 25, 26, 27, 28)) {
            val v = point(j) ?: continue
            val left = (j % 2 == 1) xor mirror
            val m =
                when (j) {
                    11,
                    12 -> if (left) Metric.LS else Metric.RS
                    13,
                    14 -> if (left) Metric.LE else Metric.RE
                    25,
                    26 -> if (left) Metric.LK else Metric.RK
                    27,
                    28 -> if (left) Metric.LA else Metric.RA
                    else -> null
                }
            val highlighted = ref != null && user != null && m != null && m in metrics
            val tint =
                if (highlighted) {
                    val d = user!![m!!] - ref!![m]
                    if (d.isFinite()) color(Score.similarity(m, d)) else White
                } else White
            val radius = if (highlighted) 7.dp.toPx() else 4.dp.toPx()
            drawCircle(Ink.copy(.75f), radius + 1.6.dp.toPx(), v)
            drawCircle(tint, radius, v)
        }
        body.anchor()?.let { drawCircle(Match, 4.dp.toPx(), map(it)) }
    }
}

private fun fmt(m: Metric, f: Float, signed: Boolean = false): String {
    if (!f.isFinite()) return "—"
    val n = (f * (if (m.relative) 100 else 1)).roundToInt()
    return (if (signed && n > 0) "+" else "") + n + (if (m.relative) "%" else "°")
}

@Composable
fun ComparePanel(
    metrics: List<Metric>,
    user: Features?,
    ref: Features,
    settings: Settings,
    mode: String,
    label: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .width(314.dp)
            .background(Dark, Shape)
            .padding(horizontal = 18.dp, vertical = 15.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(9.dp).background(if (user == null) Warm else Match, CircleShape))
            Spacer(Modifier.width(8.dp))
            Label(if (user != null) "动作比对" else "未检测到人体", 17, White, true, Modifier.weight(1f))
            Label(mode, 13, White.copy(.7f))
        }
        if (label.isNotEmpty()) Label(label.flip(settings.mirrored), 15, Gold)
        Row(Modifier.fillMaxWidth()) {
            listOf("指标", "实际", "示范", "差值").forEachIndexed { i, s ->
                Label(
                    s,
                    14,
                    White.copy(.68f),
                    modifier = Modifier.weight(if (i == 0) 1.25f else 1f),
                )
            }
        }
        for (m in metrics) {
            val v = user?.get(m) ?: Float.NaN
            val diff = v - ref[m]
            val c = if (diff.isFinite()) color(Score.similarity(m, diff)) else White.copy(.6f)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Label(m.label.flip(settings.mirrored), 15, White, modifier = Modifier.weight(1.25f))
                Label(fmt(m, v), 18, c, true, Modifier.weight(1f))
                Label(fmt(m, ref[m]), 17, White, modifier = Modifier.weight(1f))
                Label(fmt(m, diff, true), 16, c, modifier = Modifier.weight(1f))
            }
        }
        if (metrics.any { it.relative }) Label("% 表示相对身体尺度的比例", 12, White.copy(.69f))
    }
}

fun activeMetrics(form: Int, hold: Hold?): List<Metric> =
    when (form) {
        4 -> listOf(Metric.NOSE, Metric.TILT, Metric.LINE)
        5 -> listOf(Metric.TILT, Metric.LK, Metric.RK, Metric.LINE)
        6 ->
            if (hold?.label == "攀足") listOf(Metric.LW, Metric.RW, Metric.LK, Metric.RK)
            else listOf(Metric.LS, Metric.RS, Metric.LE, Metric.RE)
        8 -> listOf(Metric.RISE, Metric.TILT, Metric.LK, Metric.RK)
        else -> listOf(Metric.LE, Metric.RE, Metric.LS, Metric.RS)
    }
