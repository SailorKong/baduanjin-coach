package com.sailorkong.baduanjin

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*

val Paper = Color(0xFFF7F5EF)
val Ink = Color(0xFF163F37)
val Pine = Color(0xFF296354)
val Faint = Color(0xFF61746A)
val Line = Color(0xFFD9DED5)
val Rust = Color(0xFFAF4C34)
val Gold = Color(0xFFDDCA98)
val Mist = Color(0xFFE7EEE8)
val Dark = Color(0xE6162E29)
val White = Color.White
val BrushFont = FontFamily(Font(R.font.brush))
val Bold = FontWeight.SemiBold
val Shape = RoundedCornerShape(19.dp)

@Composable
fun Label(
    text: String,
    size: Int = 16,
    color: Color = Ink,
    bold: Boolean = false,
    modifier: Modifier = Modifier,
    spacing: Int = 0,
    lines: Int = 1,
) {
    Text(
        text,
        modifier,
        color,
        fontSize = size.sp,
        letterSpacing = spacing.sp,
        fontWeight = if (bold) Bold else FontWeight.Normal,
        maxLines = lines,
        lineHeight = (size * 1.4f).sp,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
fun Action(
    title: String,
    click: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = true,
    icon: ImageVector? = null,
    dark: Boolean = false,
) {
    val bg =
        if (primary) (if (dark) Color(0xFFE0EED7) else Ink)
        else if (dark) Dark else White.copy(.88f)
    val fg = if (primary) (if (dark) Ink else White) else if (dark) White else Ink
    Row(
        modifier
            .height(56.dp)
            .clip(CircleShape)
            .background(bg)
            .then(if (primary) Modifier else Modifier.border(1.dp, fg.copy(.2f), CircleShape))
            .clickable(onClick = click)
            .padding(horizontal = 23.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(icon, null, Modifier.size(23.dp), tint = fg)
        Label(title, 18, fg, true)
    }
}

@Composable
fun Back(click: () -> Unit, dark: Boolean = false) {
    Box(
        Modifier.size(50.dp)
            .clip(CircleShape)
            .background(if (dark) Dark else White)
            .clickable(onClick = click),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回", tint = if (dark) White else Ink)
    }
}

@Composable
fun Heading(
    title: String,
    back: () -> Unit,
    detail: String = "",
    end: @Composable RowScope.() -> Unit = {},
) {
    Row(Modifier.fillMaxWidth().height(82.dp), verticalAlignment = Alignment.CenterVertically) {
        Back(back)
        Spacer(Modifier.width(18.dp))
        Label(title, 28, Ink, true)
        if (detail.isNotEmpty()) {
            Spacer(Modifier.width(16.dp))
            Label(detail, 15, Faint)
        }
        Spacer(Modifier.weight(1f))
        end()
    }
}

@Composable
fun Poster(form: Int, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val image =
        remember(form) {
            runCatching {
                    ctx.assets.open("generated/form$form.jpg").use {
                        android.graphics.BitmapFactory.decodeStream(it).asImageBitmap()
                    }
                }
                .getOrNull()
        }
    if (image != null) Image(image, null, modifier, contentScale = ContentScale.Fit)
    else
        Box(modifier.background(Mist), contentAlignment = Alignment.Center) {
            Label(Courses.numbers[form], 24)
        }
}

@Composable
fun Home(full: () -> Unit, forms: () -> Unit, history: () -> Unit, settings: () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize().background(Paper)) {
        Image(
            painterResource(R.drawable.ink_morning),
            null,
            Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
            alignment = Alignment.BottomEnd,
        )
        val inset = maxWidth * .074f
        Row(
            Modifier.fillMaxWidth().padding(start = inset, end = 44.dp, top = 29.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painterResource(R.drawable.mark),
                null,
                Modifier.size(38.dp).clip(RoundedCornerShape(10.dp)),
                tint = Color.Unspecified,
            )
            Spacer(Modifier.width(13.dp))
            Label("健身气功", 19, Ink, true, spacing = 4)
            Spacer(Modifier.weight(1f))
            Action("练习记录", history, primary = false, icon = Icons.AutoMirrored.Filled.List)
            Spacer(Modifier.width(12.dp))
            Action("设置", settings, primary = false, icon = Icons.Default.Settings)
        }
        Column(Modifier.align(Alignment.CenterStart).padding(start = inset).offset(y = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "八段锦",
                    fontFamily = BrushFont,
                    fontSize = 112.sp,
                    lineHeight = 126.sp,
                    color = Ink,
                    letterSpacing = 4.sp,
                )
                Spacer(Modifier.width(12.dp))
                Box(
                    Modifier.offset(y = 10.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(Rust)
                        .padding(horizontal = 5.dp, vertical = 6.dp)
                ) {
                    Text(
                        "导\n引",
                        fontFamily = BrushFont,
                        fontSize = 21.sp,
                        lineHeight = 22.sp,
                        color = Paper,
                    )
                }
            }
            Label(
                "智能跟练与动作测评",
                21,
                Pine,
                modifier = Modifier.padding(start = 8.dp, top = 8.dp),
                spacing = 5,
            )
            Spacer(Modifier.height(56.dp))
            Row(
                Modifier.padding(start = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Action(
                    "完整跟练",
                    full,
                    Modifier.width(190.dp).height(68.dp),
                    icon = Icons.Default.PlayArrow,
                )
                Action("单式跟练", forms, Modifier.width(178.dp).height(68.dp), primary = false)
            }
            Row(Modifier.padding(start = 6.dp, top = 14.dp)) {
                Box(Modifier.width(190.dp), contentAlignment = Alignment.Center) {
                    Label("约 12 分钟", 15, Faint)
                }
                Box(Modifier.width(192.dp), contentAlignment = Alignment.Center) {
                    Label("单遍  /  重复", 15, Faint)
                }
            }
        }
    }
}

@Composable
fun Segments(
    options: List<String>,
    selected: Int,
    choose: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier.height(52.dp).clip(CircleShape).background(Color(0xFFE3E9E2)).padding(4.dp)) {
        options.forEachIndexed { i, text ->
            val active = selected == i
            Box(
                Modifier.weight(1f)
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .background(if (active) Ink else Color.Transparent)
                    .clickable { choose(i) },
                contentAlignment = Alignment.Center,
            ) {
                Label(text, 16, if (active) White else Pine, active)
            }
        }
    }
}

@Composable
fun Forms(
    back: () -> Unit,
    start: (Course) -> Unit,
    repeat: Boolean,
    setRepeat: (Boolean) -> Unit,
) {
    Column(Modifier.fillMaxSize().padding(horizontal = 44.dp, vertical = 14.dp)) {
        Heading("单式跟练", back) {
            Segments(
                listOf("单遍练习", "重复练习"),
                if (repeat) 1 else 0,
                { setRepeat(it == 1) },
                Modifier.width(264.dp),
            )
        }
        Spacer(Modifier.height(10.dp))
        for (r in 0..1) {
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                for (i in 1 + r * 4..4 + r * 4) {
                    val course = if (repeat) Courses.repeated(i) else Courses.single(i)
                    Column(
                        Modifier.weight(1f)
                            .fillMaxHeight()
                            .clip(Shape)
                            .background(White)
                            .clickable { start(course) }
                    ) {
                        Box(Modifier.weight(1f).fillMaxWidth().background(Color(0xFFE7ECE8))) {
                            Poster(
                                i,
                                Modifier.fillMaxHeight().aspectRatio(1f).align(Alignment.Center),
                            )
                            Box(
                                Modifier.align(Alignment.TopStart)
                                    .padding(12.dp)
                                    .clip(RoundedCornerShape(7.dp))
                                    .background(Ink.copy(.9f))
                                    .padding(horizontal = 9.dp, vertical = 4.dp)
                            ) {
                                Label("第${Courses.numbers[i]}式", 13, White, true)
                            }
                        }
                        Row(
                            Modifier.fillMaxWidth().height(68.dp).padding(horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Label(course.title, 18, Ink, true, Modifier.weight(1f))
                            Label(clock(course.duration), 15, Faint)
                        }
                    }
                }
            }
            Spacer(Modifier.height(18.dp))
        }
    }
}
