package com.sailorkong.baduanjin

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.hardware.display.DisplayManager
import android.os.SystemClock
import android.util.Log
import android.util.Size
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.IntSize
import androidx.core.content.ContextCompat
import androidx.core.graphics.createBitmap
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.mediapipe.framework.image.ByteBufferImageBuilder
import com.google.mediapipe.framework.image.MPImage
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarker
import java.nio.ByteBuffer
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

data class Frame(val bodies: List<Body>, val timestamp: Long, val model: String, val ms: Long)

private const val LOG = "JinCamera"

// Only the analyzer thread creates, invokes and releases the landmarker.
private class Vision(private val context: Context, startLite: Boolean) : AutoCloseable {
    private var lite = startLite
    private var detector: PoseLandmarker? = null
    private var pixels: ByteBuffer? = null
    private var slowFrames = 0
    val model: String
        get() = if (lite) "Lite" else "Full"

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

    fun rgba(image: ImageProxy): ByteBuffer {
        val w = image.width
        val h = image.height
        val plane = image.planes[0]
        val stride = plane.rowStride
        val src = plane.buffer.slice()
        val length = w * h * 4
        // CameraX delivers upright RGBA. Strip hardware row padding before inference.
        if (stride == w * 4 && src.isDirect && src.remaining() == length) return src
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
        return dst
    }

    fun detect(buf: ByteBuffer, w: Int, h: Int, at: Long): Frame? {
        val name = model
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

private class PreviewFrame(val bitmap: Bitmap, val view: ViewMap) {
    val image = bitmap.asImageBitmap()
}

// At most one frame being composed and one being prepared. Release the old bitmap
// only when Compose has replaced its drawing instructions, never when merely posted.
private class PreviewBuffers {
    val spare = AtomicReference<Bitmap?>()
    val pending = AtomicBoolean(false)
    var current by mutableStateOf<PreviewFrame?>(null)
}

@Suppress("DEPRECATION")
@Composable
fun LiveCamera(
    front: Boolean,
    lite: Boolean,
    modifier: Modifier,
    onError: (String) -> Unit,
    onFrame: (Frame, ViewMap) -> Unit,
) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val host = LocalView.current
    val latestError by rememberUpdatedState(onError)
    val latestFrame by rememberUpdatedState(onFrame)
    var viewport by remember { mutableStateOf(IntSize.Zero) }
    val buffers = remember(owner, front, lite, host) { PreviewBuffers() }

    // A second camera stream can have a different field of view, even at the same
    // aspect ratio. Present the exact upright pixels passed to the pose detector.
    val current = buffers.current
    DisposableEffect(current) {
        if (current != null) buffers.pending.set(false)
        onDispose { buffers.spare.set(current?.bitmap) }
    }
    Canvas(modifier.clipToBounds().onSizeChanged { viewport = it }) {
        if (current == null) return@Canvas
        val map = current.view
        withTransform({
            translate(map.origin.x * size.width, map.origin.y * size.height)
            scale(
                map.span.x * size.width / current.image.width,
                map.span.y * size.height / current.image.height,
                Offset.Zero,
            )
        }) {
            drawImage(current.image)
        }
    }
    DisposableEffect(owner, front, lite, host) {
        val main = ContextCompat.getMainExecutor(context)
        val future = ProcessCameraProvider.getInstance(context)
        val active = AtomicBoolean(true)
        val worker = Executors.newSingleThreadExecutor()
        val vision = Vision(context.applicationContext, lite)
        val analysis =
            ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .setTargetResolution(Size(1920, 1080))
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
                    val display = host.display ?: return
                    if (!active.get() || id != display.displayId) return
                    if (analysis.targetRotation != display.rotation)
                        analysis.targetRotation = display.rotation
                }
            }
        displays.registerDisplayListener(orientation, null)
        var provider: ProcessCameraProvider? = null
        var failures = 0
        var lastCapture = 0L
        analysis.setAnalyzer(worker) { proxy ->
            try {
                val at = SystemClock.elapsedRealtime()
                if (!active.get() || at - lastCapture < 30) return@setAnalyzer
                lastCapture = at
                val w = proxy.width
                val h = proxy.height
                val crop = proxy.cropRect
                if (crop.isEmpty) return@setAnalyzer
                val rgba = vision.rgba(proxy)
                val detection =
                    if (failures < 4) vision.detect(rgba.duplicate(), w, h, at) else null
                if (detection != null) failures = 0
                // Inference can overlap composition of the previous frame. Only the
                // bitmap copy needs the UI to have handed back the previous buffer.
                if (!active.get() || buffers.pending.get()) return@setAnalyzer
                // A model fallback or failure must not carry old joints onto fresh pixels.
                val frame = detection ?: Frame(emptyList(), at, vision.model, 0L)
                val bitmap =
                    buffers.spare.getAndSet(null)?.takeIf { it.width == w && it.height == h }
                        ?: createBitmap(w, h)
                bitmap.copyPixelsFromBuffer(rgba)
                buffers.pending.set(true)
                main.execute {
                    val size = viewport
                    if (!active.get() || size.width <= 0 || size.height <= 0) {
                        buffers.pending.set(false)
                        return@execute
                    }
                    val view =
                        ViewMap.fill(
                            size.width, size.height, front, w, h,
                            crop.left, crop.top, crop.right, crop.bottom,
                        )
                    buffers.current = PreviewFrame(bitmap, view)
                    latestFrame(frame, view)
                }
            } catch (e: Exception) {
                Log.e(LOG, "Frame failed", e)
                if (++failures == 4)
                    main.execute { if (active.get()) latestError("姿态检测暂不可用，请返回重试") }
            } catch (e: LinkageError) {
                failures = 4
                Log.e(LOG, "Runtime unavailable", e)
                main.execute { if (active.get()) latestError("设备不支持当前姿态模型") }
            } finally {
                proxy.close()
            }
        }
        future.addListener(
            {
                if (active.get()) {
                    try {
                        val camera = future.get()
                        provider = camera
                        camera.unbindAll()
                        host.display?.let { orientation.onDisplayChanged(it.displayId) }
                        val selector =
                            if (front) CameraSelector.DEFAULT_FRONT_CAMERA
                            else CameraSelector.DEFAULT_BACK_CAMERA
                        camera.bindToLifecycle(owner, selector, analysis)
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
            provider?.let { if (it.isBound(analysis)) it.unbind(analysis) }
            worker.execute {
                runCatching { vision.close() }.onFailure { Log.e(LOG, "Release", it) }
            }
            worker.shutdown()
        }
    }
}
