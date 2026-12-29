package com.sailorkong.baduanjin

import android.content.Context
import android.os.SystemClock
import android.view.TextureView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.*
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import kotlin.math.*
import kotlinx.coroutines.delay

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
private fun localPlayer(context: Context): ExoPlayer {
    val loadControl =
        DefaultLoadControl.Builder().setBufferDurationsMs(3000, 10000, 500, 1000).build()
    return ExoPlayer.Builder(context).setLoadControl(loadControl).build()
}

private enum class Stage {
    READY,
    COUNT,
    ACTIVE,
    PAUSE,
    DONE,
}

@Composable
fun Practice(
    course: Course,
    settings: Settings,
    templates: Templates,
    back: () -> Unit,
    finish: (Entry) -> Unit,
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val (permission, ask) = rememberCameraPermission()
    LaunchedEffect(Unit) { if (!permission) ask() }
    var view by remember { mutableStateOf(ViewMap(1, 1, settings.front)) }
    val tracker = remember { Tracker() }
    val measurement = remember { Measurement(settings.mirrored) }
    val session = remember { Session(course, templates.catalog, templates.reference) }
    val holds = remember { templates.catalog.forCourse(course) }
    var stage by remember { mutableStateOf(Stage.READY) }
    var left by remember { mutableIntStateOf(3) }
    var time by remember { mutableLongStateOf(0L) }
    var locked by remember { mutableStateOf<Tracked?>(null) }
    var user by remember { mutableStateOf<Features?>(null) }
    var displayUser by remember { mutableStateOf<Features?>(null) }
    var sampleAt by remember { mutableLongStateOf(-100L) }
    var lastFrame by remember { mutableLongStateOf(0L) }
    var model by remember { mutableStateOf(if (settings.lite) "Lite" else "Full") }
    var videoError by remember { mutableStateOf(false) }
    var cameraError by remember { mutableStateOf("") }
    var confirming by remember { mutableStateOf(false) }
    var wasPlaying by remember { mutableStateOf(false) }
    var videoReady by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf("") }
    val player =
        remember(course) {
            // Local playback only. The raw resource uses a bounded file descriptor;
            // it doesn't map the entire video into the process as the player reads it.
            localPlayer(context).apply {
                val clip =
                    MediaItem.ClippingConfiguration.Builder()
                        .setStartPositionMs(course.start)
                        .setEndPositionMs(course.end)
                        .build()
                setMediaItem(
                    MediaItem.Builder()
                        .setUri("android.resource://${context.packageName}/raw/master")
                        .setClippingConfiguration(clip)
                        .build()
                )
                playWhenReady = false
            }
        }
    fun end(complete: Boolean) {
        if (stage == Stage.DONE) return
        stage = Stage.DONE
        player.pause()
        val ms =
            if (complete) course.duration else player.currentPosition.coerceIn(0, course.duration)
        val report = session.finish(ms)
        finish(Entry.from(course, settings, ms, complete, model, report))
    }
    fun pause() {
        if (stage == Stage.ACTIVE) {
            player.pause()
            stage = Stage.PAUSE
        }
    }
    fun resume() {
        stage = Stage.ACTIVE
        player.play()
    }
    fun requestEnd() {
        wasPlaying = stage == Stage.ACTIVE
        pause()
        confirming = true
    }
    fun cancelEnd() {
        confirming = false
        if (wasPlaying && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) resume()
    }
    BackHandler {
        when (stage) {
            Stage.READY -> back()
            Stage.COUNT -> stage = Stage.READY
            Stage.ACTIVE,
            Stage.PAUSE -> requestEnd()
            Stage.DONE -> Unit
        }
    }
    DisposableEffect(player, lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                if (stage == Stage.COUNT) stage = Stage.READY
                pause()
                wasPlaying = false
            }
        }
        val listener =
            object : Player.Listener {
                override fun onPlaybackStateChanged(state: Int) {
                    if (state == Player.STATE_READY) videoReady = true
                    if (state == Player.STATE_ENDED && stage == Stage.ACTIVE) end(true)
                }

                override fun onPlayerError(error: PlaybackException) {
                    videoError = true
                    android.util.Log.e("JinPlayer", "Local video unavailable", error)
                }
            }
        lifecycle.addObserver(observer)
        player.addListener(listener)
        player.prepare()
        onDispose {
            lifecycle.removeObserver(observer)
            player.removeListener(listener)
            player.release()
        }
    }
    LaunchedEffect(stage) {
        if (stage == Stage.COUNT) {
            for (i in 3 downTo 1) {
                left = i
                delay(1000)
            }
            resume()
        }
        if (stage == Stage.ACTIVE) {
            while (stage == Stage.ACTIVE) {
                val ms = player.currentPosition.coerceIn(0, course.duration)
                time = ms
                val now = SystemClock.elapsedRealtime()
                if (now - lastFrame > 450) {
                    locked = null
                    user = null
                    displayUser = null
                    session.accept(ms, null)
                }
                delay(60)
            }
        }
    }
    // Stop displaying a frozen pose if the camera stops sending frames.
    LaunchedEffect(permission) {
        while (permission) {
            delay(200)
            if (SystemClock.elapsedRealtime() - lastFrame > 450) {
                locked = null
                user = null
                displayUser = null
            }
        }
    }
    val source = course.sourceMs(time)
    val closing = source >= 706000L
    val form = if (closing) 0 else Courses.currentForm(source)
    val preparing = stage == Stage.READY || stage == Stage.COUNT
    val current =
        remember(form, source / 200) {
            holds.filter { it.form == form }.minByOrNull { abs(source - it.time) }
        }
    val ref = remember(source / 160) { templates.reference.at(source) }
    val metrics = remember(form, current) { activeMetrics(form, current) }
    val finishedForm = if (closing) 8 else form - 1
    LaunchedEffect(finishedForm) {
        if (course.form == 0 && finishedForm > 0 && stage == Stage.ACTIVE) {
            val previous = session.events.filter { it.hold.form == finishedForm }
            if (previous.isNotEmpty()) {
                val score = previous.map { it.rating?.total ?: 0f }.average().roundToInt()
                notice = "第${Courses.numbers[finishedForm]}式完成  ·  $score 分"
                delay(2300)
                notice = ""
            }
        }
    }

    Box(
        Modifier.fillMaxSize().background(Color(0xFF162922)).onSizeChanged {
            view = ViewMap(it.width, it.height, settings.front)
        }
    ) {
        if (permission && stage != Stage.DONE) {
            LiveCamera(
                settings.front,
                settings.lite,
                true,
                Modifier.fillMaxSize(),
                { cameraError = it },
            ) { frame ->
                val now = SystemClock.elapsedRealtime()
                lastFrame = now
                model = frame.model
                val picked = tracker.choose(frame.timestamp, frame.bodies, settings.zone, view)
                locked = picked
                val ms =
                    (player.currentPosition - (now - frame.timestamp).coerceIn(0, 300)).coerceIn(
                        0,
                        course.duration,
                    )
                user =
                    picked?.let {
                        measurement.update(
                            it,
                            if (stage == Stage.ACTIVE) course.sourceMs(ms) else null,
                        )
                    }
                if (stage == Stage.ACTIVE && ms - sampleAt >= 88) {
                    sampleAt = ms
                    displayUser = user
                    session.accept(ms, user, picked?.id ?: 0L)
                }
            }
            if (preparing) Floor(settings.zone, locked != null)
            Skeleton(locked, view, if (preparing) null else ref, user, settings.mirrored, metrics)
            if (preparing) {
                Row(
                    Modifier.align(Alignment.TopStart).padding(24.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Back({ if (stage == Stage.COUNT) stage = Stage.READY else back() }, true)
                    Column(
                        Modifier.background(Dark, Shape)
                            .padding(horizontal = 18.dp, vertical = 12.dp)
                    ) {
                        Label(course.title, 21, White, true)
                        Label(
                            "${course.mode.label}  ·  ${clock(course.duration)}  ·  ${settings.practiceTitle}",
                            15,
                            Gold,
                        )
                    }
                }
                Label(
                    if (cameraError.isNotEmpty()) cameraError
                    else if (locked != null) "已识别人体" else "请将双脚站入框内",
                    16,
                    if (locked != null) Match else Gold,
                    true,
                    Modifier.align(Alignment.TopEnd)
                        .padding(24.dp)
                        .background(Dark, CircleShape)
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                )
                if (stage == Stage.READY) {
                    Box(Modifier.align(Alignment.BottomEnd).padding(end = 32.dp, bottom = 30.dp)) {
                        if (videoReady)
                            Action(
                                "开始跟练",
                                {
                                    left = 3
                                    stage = Stage.COUNT
                                },
                                Modifier.width(220.dp).height(68.dp),
                                icon = Icons.Default.PlayArrow,
                                dark = true,
                            )
                        else
                            Label(
                                "读取示范视频…",
                                18,
                                White,
                                modifier = Modifier.background(Dark, CircleShape).padding(18.dp),
                            )
                    }
                } else
                    Box(
                        Modifier.align(Alignment.Center).size(162.dp).background(Dark, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(left.toString(), fontSize = 90.sp, color = White, fontWeight = Bold)
                    }
            } else {
                Column(
                    Modifier.align(Alignment.TopStart)
                        .padding(20.dp)
                        .width(300.dp)
                        .clip(Shape)
                        .background(Dark)
                ) {
                    AndroidView(
                        factory = { ctx ->
                            TextureView(ctx).also { player.setVideoTextureView(it) }
                        },
                        modifier = Modifier.fillMaxWidth().aspectRatio(16 / 9f),
                        onRelease = { /* The player's owner releases the surface with the player. */
                        },
                    )
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Label("示范", 15, White, true)
                        Spacer(Modifier.weight(1f))
                        Label(settings.practiceTitle, 14, Gold)
                    }
                }
                Column(
                    Modifier.align(Alignment.TopCenter)
                        .padding(top = 12.dp)
                        .width(348.dp)
                        .background(Dark, Shape)
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Label(Courses.phase(source), 18, White, true, Modifier.weight(1f))
                        Label("${clock(time)}  /  ${clock(course.duration)}", 15, White)
                    }
                    Spacer(Modifier.height(7.dp))
                    LinearProgressIndicator(
                        progress = { time.toFloat() / course.duration },
                        modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
                        color = Match,
                        trackColor = White.copy(.28f),
                    )
                }
                ComparePanel(
                    metrics,
                    displayUser,
                    ref,
                    settings,
                    model,
                    current?.let { "第 ${it.cycle} 遍  ·  ${it.label}" }.orEmpty(),
                    Modifier.align(Alignment.TopEnd).padding(20.dp),
                )
                if (notice.isNotEmpty() || cameraError.isNotEmpty()) {
                    Label(
                        cameraError.ifEmpty { notice },
                        18,
                        Gold,
                        true,
                        Modifier.align(Alignment.BottomCenter)
                            .padding(bottom = 112.dp)
                            .background(Dark, CircleShape)
                            .padding(15.dp),
                    )
                }
                if (stage == Stage.PAUSE)
                    Box(
                        Modifier.fillMaxSize().background(Color.Black.copy(.38f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Label("已暂停", 38, White, true)
                    }
                Row(
                    Modifier.align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(start = 30.dp, end = 30.dp, bottom = 24.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Action(
                        if (stage == Stage.PAUSE) "继续跟练" else "暂停",
                        { if (stage == Stage.PAUSE) resume() else pause() },
                        Modifier.width(146.dp),
                        dark = true,
                    )
                    Action("结束", ::requestEnd, Modifier.width(128.dp), primary = false, dark = true)
                }
            }
        } else if (!permission) {
            PermissionHelp(ask)
            Box(Modifier.padding(24.dp)) { Back(back, true) }
        }
        if (confirming)
            AlertDialog(
                onDismissRequest = ::cancelEnd,
                title = { Text("提前结束练习？") },
                text = { Text("将保存已练习部分，并查看本次结算。") },
                confirmButton = {
                    TextButton(
                        onClick = {
                            confirming = false
                            end(false)
                        }
                    ) {
                        Text("结束并结算")
                    }
                },
                dismissButton = { TextButton(onClick = ::cancelEnd) { Text("取消") } },
            )
        if (videoError)
            AlertDialog(
                onDismissRequest = back,
                title = { Text("无法播放本地示范视频") },
                text = { Text("请返回后重试，或检查安装包是否包含完整素材。") },
                confirmButton = { TextButton(onClick = back) { Text("返回") } },
            )
    }
}
