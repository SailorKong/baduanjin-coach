package com.sailorkong.baduanjin

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.display.DisplayManager
import android.os.SystemClock
import android.util.Log
import android.util.Size
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.mediapipe.framework.image.ByteBufferImageBuilder
import com.google.mediapipe.framework.image.MPImage
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarker
import java.nio.ByteBuffer
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

data class Frame(val bodies: List<Body>, val timestamp: Long, val model: String, val ms: Long)

private const val LOG = "JinCamera"

// Only the analyzer thread creates, invokes and releases the landmarker.
private class Vision(private val context: Context, startLite: Boolean) : AutoCloseable {
    private var lite = startLite
    private var detector: PoseLandmarker? = null
    private var pixels: ByteBuffer? = null
    private var previous = 0L
    private var slowFrames = 0

    private fun open(): PoseLandmarker {
        val options =
            PoseLandmarker.PoseLandmarkerOptions.builder()
                .setBaseOptions(
                    BaseOptions.builder()
                        .setModelAssetPath(
                            if (lite) "generated/lite.task" else "generated/full.task"
                        )
                        .build()
                )
                .setRunningMode(RunningMode.VIDEO)
                .setNumPoses(2)
                .setMinPoseDetectionConfidence(.5f)
                .setMinPosePresenceConfidence(.5f)
                .setMinTrackingConfidence(.5f)
                .setOutputSegmentationMasks(false)
                .build()
        return PoseLandmarker.createFromOptions(context, options)
    }

    private fun downshift() {
        detector?.close()
        detector = null
        lite = true
        Log.i(LOG, "Switched to Lite")
    }

    fun detect(image: ImageProxy): Frame? {
        val at = SystemClock.elapsedRealtime()
        if (at - previous < 44L) return null
        previous = at
        val w = image.width
        val h = image.height
        val plane = image.planes[0]
        val stride = plane.rowStride
        val src = plane.buffer.duplicate()
        val length = w * h * 4
        // CameraX delivers upright RGBA. Strip hardware row padding before inference.
        val buf =
            if (stride == w * 4 && src.isDirect && src.remaining() == length) src
            else {
                val dst =
                    pixels?.takeIf { it.capacity() == length }
                        ?: ByteBuffer.allocateDirect(length).also { pixels = it }
                dst.clear()
                for (row in 0 until h) {
                    src.limit(row * stride + w * 4)
                    src.position(row * stride)
                    dst.put(src)
                }
                dst.flip()
                dst
            }
        val name = if (lite) "Lite" else "Full"
        try {
            val task = detector ?: open().also { detector = it }
            val result =
                ByteBufferImageBuilder(buf, w, h, MPImage.IMAGE_FORMAT_RGBA).build().use {
                    task.detectForVideo(it, at)
                }
            val people =
                result.landmarks().map { list ->
                    Body(
                        list.map { p ->
                            Joint(
                                p.x(),
                                p.y(),
                                minOf(p.visibility().orElse(1f), p.presence().orElse(1f)),
                            )
                        },
                        w,
                        h,
                    )
                }
            val duration = SystemClock.elapsedRealtime() - at
            slowFrames = if (duration > 105) slowFrames + 1 else (slowFrames - 2).coerceAtLeast(0)
            if (!lite && slowFrames >= 28) downshift()
            return Frame(people, at, name, duration)
        } catch (e: RuntimeException) {
            if (lite) throw e
            Log.w(LOG, "Full model unavailable", e)
            downshift()
            return null
        }
    }

    override fun close() {
        detector?.close()
        detector = null
        pixels = null
    }
}

@Composable
fun rememberCameraPermission(): Pair<Boolean, () -> Unit> {
    val context = LocalContext.current
    fun permitted() =
        ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
    var granted by remember { mutableStateOf(permitted()) }
    val request =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
            granted = it
        }
    val lifecycle = LocalLifecycleOwner.current
    DisposableEffect(lifecycle) {
        val observer =
            androidx.lifecycle.LifecycleEventObserver { _, event ->
                if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) granted = permitted()
            }
        lifecycle.lifecycle.addObserver(observer)
        onDispose { lifecycle.lifecycle.removeObserver(observer) }
    }
    return granted to { request.launch(Manifest.permission.CAMERA) }
}

@Suppress("DEPRECATION")
@Composable
fun LiveCamera(
    front: Boolean,
    lite: Boolean,
    enabled: Boolean,
    modifier: Modifier,
    onError: (String) -> Unit,
    onFrame: (Frame) -> Unit,
) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val latestError by rememberUpdatedState(onError)
    val latestFrame by rememberUpdatedState(onFrame)
    val previewView =
        remember(context, front) {
            PreviewView(context).apply {
                implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                scaleType = PreviewView.ScaleType.FILL_CENTER
            }
        }
    key(previewView) { AndroidView(factory = { previewView }, modifier = modifier) }
    if (!enabled) return
    DisposableEffect(owner, previewView, front, lite) {
        val main = ContextCompat.getMainExecutor(context)
        val future = ProcessCameraProvider.getInstance(context)
        val active = AtomicBoolean(true)
        val worker = Executors.newSingleThreadExecutor()
        val vision = Vision(context.applicationContext, lite)
        val preview = Preview.Builder().setTargetResolution(Size(1920, 1080)).build()
        val analysis =
            ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .setTargetResolution(Size(1280, 720))
                .setOutputImageRotationEnabled(true)
                .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                .build()
        // A landscape tablet can be turned over without recreating the activity.
        val displays = context.getSystemService(DisplayManager::class.java)
        val orientation =
            object : DisplayManager.DisplayListener {
                override fun onDisplayAdded(id: Int) = Unit

                override fun onDisplayRemoved(id: Int) = Unit

                override fun onDisplayChanged(id: Int) {
                    val display = previewView.display ?: return
                    if (!active.get() || id != display.displayId) return
                    if (analysis.targetRotation != display.rotation)
                        analysis.targetRotation = display.rotation
                    if (preview.targetRotation != display.rotation)
                        preview.targetRotation = display.rotation
                }
            }
        displays.registerDisplayListener(orientation, null)
        var provider: ProcessCameraProvider? = null
        var failures = 0
        future.addListener(
            {
                if (active.get()) {
                    try {
                        val camera = future.get()
                        provider = camera
                        // One foreground camera for the entire app. Remove stale Preview and
                        // Analysis
                        // together before re-binding during rapid lens / model changes.
                        camera.unbindAll()
                        previewView.display?.let { orientation.onDisplayChanged(it.displayId) }
                        preview.setSurfaceProvider(previewView.surfaceProvider)
                        val selector =
                            if (front) CameraSelector.DEFAULT_FRONT_CAMERA
                            else CameraSelector.DEFAULT_BACK_CAMERA
                        analysis.setAnalyzer(worker) { proxy ->
                            try {
                                if (active.get() && failures < 4) {
                                    val frame = vision.detect(proxy)
                                    if (frame != null) {
                                        failures = 0
                                        main.execute { if (active.get()) latestFrame(frame) }
                                    }
                                }
                            } catch (e: Exception) {
                                Log.e(LOG, "Frame failed", e)
                                if (++failures >= 4)
                                    main.execute { if (active.get()) latestError("姿态检测暂不可用，请返回重试") }
                            } catch (e: LinkageError) {
                                failures = 4
                                Log.e(LOG, "Runtime unavailable", e)
                                main.execute { if (active.get()) latestError("设备不支持当前姿态模型") }
                            } finally {
                                proxy.close()
                            }
                        }
                        camera.bindToLifecycle(owner, selector, preview, analysis)
                    } catch (e: Exception) {
                        Log.e(LOG, "Camera unavailable", e)
                        latestError("摄像头不可用，请检查权限或切换镜头")
                    }
                }
            },
            main,
        )
        onDispose {
            active.set(false)
            displays.unregisterDisplayListener(orientation)
            analysis.clearAnalyzer()
            provider?.let {
                if (it.isBound(analysis) || it.isBound(preview)) it.unbind(analysis, preview)
            }
            worker.execute {
                runCatching { vision.close() }.onFailure { Log.e(LOG, "Release", it) }
            }
            worker.shutdown()
        }
    }
}
