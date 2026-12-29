package com.sailorkong.baduanjin

import android.content.Intent
import android.net.Uri
import android.provider.Settings as AndroidSettings
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlin.math.*

@Composable
fun PermissionHelp(ask: () -> Unit) {
    val ctx = LocalContext.current
    Column(
        Modifier.fillMaxSize().background(Color(0xFF14312C)),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Label("需要摄像头来识别动作", 25, White, true)
        Spacer(Modifier.height(8.dp))
        Label("画面仅在本机处理，不会录制或上传", 16, White.copy(.8f))
        Spacer(Modifier.height(24.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Action("允许使用摄像头", ask, dark = true)
            Action(
                "打开系统设置",
                {
                    ctx.startActivity(
                        Intent(
                            AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.parse("package:" + ctx.packageName),
                        )
                    )
                },
                primary = false,
                dark = true,
            )
        }
    }
}

@Composable
fun Floor(zone: Ground, inside: Boolean, edit: ((Ground) -> Unit)? = null) {
    val current by rememberUpdatedState(zone)
    val send by rememberUpdatedState(edit)
    val gestures =
        if (edit == null) Modifier
        else
            Modifier.pointerInput(Unit) {
                var handle = -1
                val close = 32.dp.toPx()
                fun point(o: Offset) = P(o.x / size.width, o.y / size.height)
                fun pixel(p: P) = Offset(p.x * size.width, p.y * size.height)
                detectDragGestures(
                    onDragStart = { down ->
                        val v = current.vertices
                        val index = v.indices.minBy { (pixel(v[it]) - down).getDistance() }
                        handle =
                            when {
                                (pixel(v[index]) - down).getDistance() < close -> index
                                current.contains(point(down)) -> 4
                                else -> -1
                            }
                    },
                    onDrag = { change, amount ->
                        if (handle >= 0) {
                            change.consume()
                            val value =
                                if (handle == 4) current.shifted(point(amount))
                                else current.moved(handle, point(change.position))
                            send?.invoke(value)
                        }
                    },
                )
            }
    Canvas(Modifier.fillMaxSize().then(gestures)) {
        val vertices = zone.vertices.map { Offset(it.x * size.width, it.y * size.height) }
        val path =
            Path().apply {
                moveTo(vertices[0].x, vertices[0].y)
                vertices.drop(1).forEach { lineTo(it.x, it.y) }
                close()
            }
        val tint = if (inside) Color(0xFF74FACA) else Color(0xFFF2DA91)
        drawPath(path, tint.copy(if (edit != null) .15f else .06f))
        drawPath(
            path,
            tint.copy(.88f),
            style =
                Stroke(
                    2.dp.toPx(),
                    pathEffect =
                        if (edit == null)
                            PathEffect.dashPathEffect(floatArrayOf(11.dp.toPx(), 7.dp.toPx()))
                        else null,
                ),
        )
        if (edit != null)
            vertices.forEach { p ->
                drawCircle(Ink, 12.dp.toPx(), p)
                drawCircle(tint, 10.dp.toPx(), p)
                drawCircle(White, 5.dp.toPx(), p)
            }
    }
}

@Composable
fun Setup(initial: Settings, back: () -> Unit, save: (Settings) -> Unit) {
    var value by remember { mutableStateOf(initial) }
    var error by remember(value.front, value.lite) { mutableStateOf("") }
    val (permission, ask) = rememberCameraPermission()
    LaunchedEffect(Unit) { if (!permission) ask() }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val ratio = maxWidth / maxHeight
        Column(Modifier.fillMaxSize().padding(horizontal = 42.dp, vertical = 14.dp)) {
            Heading("跟练设置", back) { Action("保存设置", { save(value) }, icon = Icons.Default.Check) }
            Row(
                Modifier.fillMaxWidth().weight(1f).padding(vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(28.dp),
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Label("地面运动区域", 22, Ink, true)
                        Spacer(Modifier.weight(1f))
                        Label(
                            "重置区域",
                            16,
                            Pine,
                            true,
                            Modifier.clip(CircleShape)
                                .clickable { value = value.withGround(Ground()) }
                                .padding(horizontal = 15.dp, vertical = 10.dp),
                        )
                    }
                    Box(
                        Modifier.weight(1f, fill = false)
                            .fillMaxWidth()
                            .aspectRatio(ratio)
                            .clip(Shape)
                            .background(Dark)
                    ) {
                        if (permission) {
                            var bodies by
                                remember(value.front) { mutableStateOf(emptyList<Body>()) }
                            var view by remember { mutableStateOf(ViewMap(1, 1, false)) }
                            LiveCamera(
                                value.front,
                                value.lite,
                                true,
                                Modifier.fillMaxSize().onSizeChanged {
                                    view = ViewMap(it.width, it.height, value.front)
                                },
                                { error = it },
                            ) { frame ->
                                bodies = frame.bodies
                                error = ""
                            }
                            val anchors =
                                bodies.mapNotNull { body ->
                                    body.anchor()?.let { view.display(body, it) }
                                }
                            Floor(value.zone, anchors.any { value.zone.contains(it) }) {
                                value = value.withGround(it)
                            }
                            Canvas(Modifier.fillMaxSize()) {
                                anchors.forEach { p ->
                                    val at = Offset(p.x * size.width, p.y * size.height)
                                    drawCircle(White, 8.dp.toPx(), at)
                                    drawCircle(
                                        if (value.zone.contains(p)) Pine else Rust,
                                        5.dp.toPx(),
                                        at,
                                    )
                                }
                            }
                            if (error.isNotBlank())
                                Label(
                                    error,
                                    16,
                                    White,
                                    modifier =
                                        Modifier.align(Alignment.Center)
                                            .background(Dark)
                                            .padding(12.dp),
                                )
                        } else PermissionHelp(ask)
                    }
                    Label("拖动四角贴合地面，拖动框内可整体移动。双脚中心在框内时参与评价。", 15, Faint, lines = 2)
                }
                Column(
                    Modifier.width(332.dp)
                        .fillMaxHeight()
                        .clip(Shape)
                        .background(White)
                        .verticalScroll(rememberScrollState())
                        .padding(22.dp),
                    verticalArrangement = Arrangement.spacedBy(13.dp),
                ) {
                    Label("摄像头", 19, Ink, true)
                    Segments(
                        listOf("后置", "前置"),
                        if (value.front) 1 else 0,
                        { value = value.copy(front = it == 1) },
                    )
                    Label(if (value.front) "镜像预览，适合面对屏幕练习" else "非镜像预览，适合投屏练习", 14, Faint)
                    HorizontalDivider(color = Line)
                    Label("跟练方向", 19, Ink, true)
                    Segments(
                        listOf("同侧跟练", "镜像跟练"),
                        if (value.mirrored) 1 else 0,
                        { value = value.copy(mirrored = it == 1) },
                    )
                    Label(if (value.mirrored) "示范抬左手，你抬右手" else "示范抬左手，你也抬左手", 14, Faint)
                    HorizontalDivider(color = Line)
                    Label("识别模型", 19, Ink, true)
                    Segments(
                        listOf("标准 Full", "轻量 Lite"),
                        if (value.lite) 1 else 0,
                        { value = value.copy(lite = it == 1) },
                    )
                    Label("标准模式持续卡顿时自动切换轻量模型", 14, Faint, lines = 2)
                }
            }
        }
    }
}
