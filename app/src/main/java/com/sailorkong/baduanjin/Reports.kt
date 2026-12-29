package com.sailorkong.baduanjin

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.*

private fun date(epoch: Long) =
    SimpleDateFormat("yyyy.MM.dd  HH:mm", Locale.CHINA).format(Date(epoch))

@Composable
fun History(entries: List<Entry>, back: () -> Unit, open: (Entry) -> Unit) {
    Column(Modifier.fillMaxSize().padding(horizontal = 50.dp, vertical = 14.dp)) {
        Heading("练习记录", back, "共 ${entries.size} 条  ·  仅保留最近 10 次")
        if (entries.isEmpty()) {
            Column(
                Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(Icons.AutoMirrored.Filled.List, null, Modifier.size(58.dp), tint = Pine)
                Spacer(Modifier.height(14.dp))
                Label("还没有练习记录", 25, Ink, true)
                Spacer(Modifier.height(12.dp))
                Label("结束一次跟练后，可在这里回看评测结果", 17, Faint)
                Spacer(Modifier.height(30.dp))
                Action("返回首页", back)
            }
        } else
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(vertical = 10.dp),
            ) {
                items(entries, key = { it.id }) { item ->
                    val course = Courses.all[item.courseId]
                    Row(
                        Modifier.fillMaxWidth()
                            .clip(Shape)
                            .background(White)
                            .clickable { open(item) }
                            .padding(horizontal = 24.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (course.form > 0)
                            Poster(course.form, Modifier.size(66.dp).clip(CircleShape))
                        else
                            Icon(
                                painterResourceMark(),
                                null,
                                Modifier.size(66.dp).clip(CircleShape),
                                tint = Color.Unspecified,
                            )
                        Spacer(Modifier.width(22.dp))
                        Column(Modifier.weight(1.4f)) {
                            Label(course.title, 20, Ink, true)
                            Spacer(Modifier.height(6.dp))
                            Label(
                                "${course.mode.label}  ·  ${if(item.mirror) "镜像" else "同侧"}${if(!item.complete)"  ·  提前结束" else ""}",
                                15,
                                Faint,
                            )
                        }
                        Label(date(item.created), 16, Faint, modifier = Modifier.weight(1.15f))
                        Label(clock(item.duration), 18, Ink, modifier = Modifier.width(100.dp))
                        Label("${item.total.roundToInt()} 分", 23, Pine, true, Modifier.width(98.dp))
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Faint)
                    }
                }
            }
    }
}

@Composable
private fun painterResourceMark() = androidx.compose.ui.res.painterResource(R.drawable.mark)

@Composable
private fun Meter(title: String, score: Float, onDark: Boolean = false) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Label(title, 16, if (onDark) White else Ink, modifier = Modifier.weight(1f))
            Label(score.roundToInt().toString(), 18, if (onDark) Gold else Pine, true)
        }
        Box(
            Modifier.fillMaxWidth()
                .height(6.dp)
                .clip(CircleShape)
                .background(if (onDark) White.copy(.18f) else Mist)
        ) {
            if (score > 0f)
                Box(
                    Modifier.fillMaxWidth((score / 100).coerceIn(0f, 1f))
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .background(if (onDark) Gold else Pine)
                )
        }
    }
}

@Composable
fun Report(item: Entry, historic: Boolean, saved: Boolean, back: () -> Unit, again: () -> Unit) {
    val summary = remember(item) { item.decode() }
    val course = Courses.all[item.courseId]
    Column(Modifier.fillMaxSize().padding(horizontal = 44.dp, vertical = 14.dp)) {
        Heading(if (historic) "记录详情" else "练习结算", back, date(item.created)) {
            if (!saved) Label("本次记录保存失败", 16, Rust)
            Spacer(Modifier.width(15.dp))
            Action(if (historic) "全部记录" else "返回首页", back, primary = false)
            Spacer(Modifier.width(12.dp))
            Action("再练一次", again, icon = Icons.Default.Refresh)
        }
        Spacer(Modifier.height(12.dp))
        Row(
            Modifier.fillMaxWidth().weight(1f).padding(bottom = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Column(
                Modifier.fillMaxHeight().weight(.85f).clip(Shape).background(Ink).padding(26.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Label(course.title, 25, White, true)
                Spacer(Modifier.height(7.dp))
                Label(
                    "${course.mode.label}  ·  ${if(item.mirror)"镜像" else "同侧"}  ·  ${clock(item.duration)}${if(item.complete)"" else "  ·  提前结束"}",
                    16,
                    White.copy(.8f),
                )
                Box(
                    Modifier.weight(1f).fillMaxWidth().padding(vertical = 18.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Canvas(Modifier.fillMaxSize()) {
                        val diameter =
                            min(size.width, size.height).coerceAtMost(268.dp.toPx()) - 14.dp.toPx()
                        val origin = Offset(center.x - diameter / 2, center.y - diameter / 2)
                        val bounds = androidx.compose.ui.geometry.Size(diameter, diameter)
                        val pen = Stroke(8.dp.toPx(), cap = StrokeCap.Round)
                        drawArc(White.copy(.14f), -90f, 360f, false, origin, bounds, style = pen)
                        if (item.total > 0)
                            drawArc(
                                Gold,
                                -90f,
                                item.total * 3.6f,
                                false,
                                origin,
                                bounds,
                                style = pen,
                            )
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            item.total.roundToInt().toString(),
                            fontSize = 72.sp,
                            lineHeight = 76.sp,
                            color = White,
                            fontWeight = Bold,
                        )
                        Label("综合得分", 16, Gold, spacing = 3)
                    }
                }
                Meter("定式表现   70%", summary.shape, true)
                Spacer(Modifier.height(16.dp))
                Meter("跟练节奏   30%", summary.rhythm, true)
            }
            Column(
                Modifier.weight(1.55f).fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth().clip(Shape).background(White).padding(22.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Label("有效识别", 16, Faint)
                    Label("${(summary.coverage*100).roundToInt()}%", 25, Ink, true)
                    Label("匹配定式", 16, Faint)
                    Label("${summary.matched} / ${summary.scheduled}", 25, Ink, true)
                    Label("时长", 16, Faint)
                    Label(clock(item.duration), 25, Ink, true)
                }
                Column(
                    Modifier.fillMaxWidth()
                        .weight(1f)
                        .clip(Shape)
                        .background(White)
                        .verticalScroll(rememberScrollState())
                        .padding(22.dp)
                ) {
                    Label("各式得分", 20, Ink, true)
                    Spacer(Modifier.height(14.dp))
                    if (summary.forms.isEmpty()) Label("提前结束，尚未评到定式", 16, Faint)
                    summary.forms.chunked(2).forEach { pair ->
                        Row(
                            Modifier.fillMaxWidth().padding(bottom = 14.dp),
                            horizontalArrangement = Arrangement.spacedBy(24.dp),
                        ) {
                            pair.forEach { f ->
                                Box(Modifier.weight(1f)) { Meter(Courses.names[f.form], f.total) }
                            }
                        }
                    }
                    HorizontalDivider(color = Line)
                    Spacer(Modifier.height(14.dp))
                    Label("动作与节奏", 20, Ink, true)
                    Spacer(Modifier.height(7.dp))
                    summary.notes.forEach { note ->
                        Label(
                            "·  $note",
                            16,
                            Faint,
                            modifier = Modifier.padding(vertical = 2.dp),
                            lines = 2,
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Label(
                        "二维姿态估计  ·  ${if(item.front) "前置" else "后置"}  ·  ${item.model}  ·  评分版本 ${item.version}",
                        13,
                        Faint,
                    )
                }
            }
        }
    }
}
