package com.sailorkong.baduanjin

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class Page {
    HOME,
    FORMS,
    SETTINGS,
    RECORDS,
    PRACTICE,
    REPORT,
}

data class Templates(val catalog: Catalog, val reference: Reference)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        WindowCompat.getInsetsController(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        setContent {
            MaterialTheme(
                colorScheme =
                    lightColorScheme(
                        primary = Ink,
                        surface = Paper,
                        onSurface = Ink,
                        background = Paper,
                    )
            ) {
                BoxWithConstraints(Modifier.fillMaxSize().background(Paper)) {
                    val factor = minOf(constraints.maxWidth / 1070f, constraints.maxHeight / 670f)
                    CompositionLocalProvider(LocalDensity provides Density(factor, 1f)) { App() }
                }
            }
        }
    }

    @Composable
    private fun App() {
        val context = LocalContext.current
        val prefs = remember { Prefs(context) }
        var settings by remember { mutableStateOf(prefs.load()) }
        val dao = remember { HistoryDb.open(context).results() }
        val scope = rememberCoroutineScope()
        val records by
            remember { dao.recent() }.collectAsStateWithLifecycle(initialValue = emptyList())
        var page by remember { mutableStateOf(Page.HOME) }
        var course by remember { mutableStateOf(Courses.full) }
        var repeat by remember { mutableStateOf(false) }
        var opened by remember { mutableStateOf<Entry?>(null) }
        var historic by remember { mutableStateOf(false) }
        var saved by remember { mutableStateOf(true) }
        var templates by remember { mutableStateOf<Templates?>(null) }
        var error by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) {
            runCatching {
                    withContext(Dispatchers.IO) {
                        Templates(
                            Catalog.read(assets.open("holds.csv").reader()),
                            Reference.read(assets.open("generated/features.bin")),
                        )
                    }
                }
                .onSuccess { templates = it }
                .onFailure { error = true }
        }
        DisposableEffect(page) {
            if (page == Page.PRACTICE || page == Page.SETTINGS)
                window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            onDispose { window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
        }
        fun home() {
            page = Page.HOME
        }
        fun start(value: Course) {
            course = value
            page = Page.PRACTICE
        }
        fun back() {
            page =
                when {
                    page == Page.REPORT && historic -> Page.RECORDS
                    page == Page.PRACTICE && course.form > 0 -> Page.FORMS
                    else -> Page.HOME
                }
        }
        BackHandler(page != Page.HOME && page != Page.PRACTICE) { back() }
        when (page) {
            Page.HOME ->
                Home(
                    { start(Courses.full) },
                    { page = Page.FORMS },
                    { page = Page.RECORDS },
                    { page = Page.SETTINGS },
                )
            Page.FORMS -> Forms(::home, ::start, repeat) { repeat = it }
            Page.SETTINGS ->
                Setup(settings, ::home) { value ->
                    settings = value
                    prefs.save(value)
                    home()
                }
            Page.RECORDS ->
                History(records, ::home) {
                    historic = true
                    opened = it
                    saved = true
                    page = Page.REPORT
                }
            Page.PRACTICE -> {
                val data = templates
                if (data == null)
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(20.dp),
                        ) {
                            Text(if (error) "本地示范资源不完整，请安装含素材的版本" else "正在读取示范数据…")
                            Action("返回首页", ::home)
                        }
                        BackHandler { home() }
                    }
                else
                    Practice(course, settings, data, ::back) { result ->
                        opened = result
                        historic = false
                        saved = true
                        page = Page.REPORT
                        scope.launch {
                            runCatching { dao.record(result) }.onFailure { saved = false }
                        }
                    }
            }
            Page.REPORT ->
                opened?.let { item ->
                    Report(item, historic, saved, ::back) { start(Courses.all[item.courseId]) }
                }
        }
    }
}
