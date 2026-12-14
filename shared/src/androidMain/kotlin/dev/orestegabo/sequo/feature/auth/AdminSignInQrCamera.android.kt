package dev.orestegabo.sequo.feature.auth

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.ImageFormat
import android.graphics.Matrix
import android.graphics.RectF
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.media.Image
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import android.util.Size
import android.view.Surface
import android.view.TextureView
import android.widget.FrameLayout
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import kotlin.math.abs

@Composable
internal actual fun AdminSignInQrCamera(
    modifier: Modifier,
    torchEnabled: Boolean,
    onTorchAvailable: (Boolean) -> Unit,
    onScan: (String) -> Unit,
    onUnavailable: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val scan by rememberUpdatedState(onScan)
    val unavailable by rememberUpdatedState(onUnavailable)
    val torchAvailable by rememberUpdatedState(onTorchAvailable)
    var permitted by remember(context) {
        mutableStateOf(context.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        permitted = granted
        if (!granted) unavailable()
    }
    val hasCamera = remember(context) { context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY) }
    LaunchedEffect(context) {
        when {
            !hasCamera -> unavailable()
            !permitted -> permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    if (!hasCamera || !permitted) {
        Box(modifier)
        return
    }

    val camera = remember(context) {
        AndroidAdminQrCamera(context, { scan(it) }, { unavailable() }, { torchAvailable(it) })
    }
    LaunchedEffect(camera, torchEnabled) { camera.setTorchEnabled(torchEnabled) }
    AndroidView(
        factory = { viewContext ->
            FrameLayout(viewContext).apply {
                clipChildren = true
                addView(camera.preview, FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT,
                ))
            }
        },
        modifier = modifier,
    )
    DisposableEffect(camera, lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> camera.resume()
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> camera.pause()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            camera.dispose()
        }
    }
}

@Suppress("DEPRECATION")
private class AndroidAdminQrCamera(
    context: Context,
    private val onScan: (String) -> Unit,
    private val onUnavailable: () -> Unit,
    private val onTorchAvailable: (Boolean) -> Unit,
) : TextureView.SurfaceTextureListener {
    val preview = TextureView(context).also { it.surfaceTextureListener = this }
    private val manager = context.getSystemService(CameraManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private var decoderThread: HandlerThread? = null
    private var device: CameraDevice? = null
    private var session: CameraCaptureSession? = null
    private var repeatingRequest: CaptureRequest.Builder? = null
    private var flashAvailable = false
    private var torchRequested = false
    private var reader: ImageReader? = null
    private var previewSurface: Surface? = null
    private var previewSize: Size? = null
    private var sensorRotation = 0
    private var front = false
    private var generation = 0
    private var active = false
    private var opening = false
    private var finished = false

    fun setTorchEnabled(enabled: Boolean) {
        if (torchRequested == enabled) return
        torchRequested = enabled
        if (flashAvailable) updateRepeatingRequest()
    }

    fun resume() {
        active = true
        if (preview.isAvailable) open()
    }

    fun pause() {
        active = false
        close()
    }

    fun dispose() {
        pause()
        preview.surfaceTextureListener = null
    }

    override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) = open()
    override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) = transformPreview()
    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit

    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
        close()
        return true
    }

    @SuppressLint("MissingPermission")
    private fun open() {
        if (!active || opening || finished || device != null) return
        val texture = preview.surfaceTexture ?: return
        val version = ++generation
        opening = true
        try {
            val service = checkNotNull(manager)
            val cameraId = service.cameraIdList.firstOrNull {
                service.getCameraCharacteristics(it).get(CameraCharacteristics.LENS_FACING) ==
                    CameraCharacteristics.LENS_FACING_BACK
            } ?: service.cameraIdList.first()
            val characteristics = service.getCameraCharacteristics(cameraId)
            flashAvailable = characteristics.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            val sizeMap = checkNotNull(characteristics.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP))
            val layouts = sizeMap.getOutputSizes(SurfaceTexture::class.java)
            val imageSizes = sizeMap.getOutputSizes(ImageFormat.YUV_420_888)
            val analysisSize = imageSizes.minBy { abs(it.width * it.height - 640 * 480) }
            val analysisRatio = analysisSize.width.toFloat() / analysisSize.height
            val previewChoice = layouts.minBy { layout ->
                abs(layout.width.toFloat() / layout.height - analysisRatio) * 1_000_000 +
                    abs(layout.width * layout.height - 1280 * 720)
            }
            previewSize = previewChoice
            sensorRotation = characteristics.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 0
            front = characteristics.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_FRONT
            texture.setDefaultBufferSize(previewChoice.width, previewChoice.height)
            transformPreview()
            val output = Surface(texture).also { previewSurface = it }
            val decoder = HandlerThread("SequoQrDecoder").also { it.start(); decoderThread = it }
            val analyzer = ImageReader.newInstance(analysisSize.width, analysisSize.height, ImageFormat.YUV_420_888, 2)
                .also { reader = it }
            listen(analyzer, Handler(decoder.looper), version)
            val focusMode = characteristics.get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES)
                ?.takeIf { CameraCharacteristics.CONTROL_AF_MODE_CONTINUOUS_PICTURE in it }
                ?.let { CameraCharacteristics.CONTROL_AF_MODE_CONTINUOUS_PICTURE }
            service.openCamera(cameraId, object : CameraDevice.StateCallback() {
                override fun onOpened(camera: CameraDevice) {
                    if (version != generation) {
                        camera.close()
                        return
                    }
                    opening = false
                    device = camera
                    configure(camera, output, analyzer.surface, focusMode, version)
                }

                override fun onDisconnected(camera: CameraDevice) {
                    camera.close()
                    fail(version)
                }

                override fun onError(camera: CameraDevice, error: Int) {
                    camera.close()
                    fail(version)
                }
            }, main)
        } catch (_: Exception) {
            fail(version)
        }
    }

    private fun configure(
        camera: CameraDevice,
        output: Surface,
        analysis: Surface,
        focusMode: Int?,
        version: Int,
    ) {
        try {
            val request = camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                addTarget(output)
                addTarget(analysis)
                if (focusMode != null) {
                    set(CaptureRequest.CONTROL_AF_MODE, focusMode)
                }
                if (flashAvailable) {
                    set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
                }
            }
            camera.createCaptureSession(listOf(output, analysis), object : CameraCaptureSession.StateCallback() {
                override fun onConfigured(value: CameraCaptureSession) {
                    if (generation != version) {
                        value.close()
                        return
                    }
                    session = value
                    repeatingRequest = request
                    updateRepeatingRequest()
                }

                override fun onConfigureFailed(value: CameraCaptureSession) {
                    value.close()
                    fail(version)
                }
            }, main)
        } catch (_: Exception) {
            fail(version)
        }
    }

    private fun updateRepeatingRequest() {
        val capture = session ?: return
        val request = repeatingRequest ?: return
        try {
            if (flashAvailable) {
                val mode = if (torchRequested) CaptureRequest.FLASH_MODE_TORCH else CaptureRequest.FLASH_MODE_OFF
                request.set(CaptureRequest.FLASH_MODE, mode)
            }
            capture.setRepeatingRequest(request.build(), null, main)
        } catch (_: Exception) {
            if (!flashAvailable) {
                fail(generation)
                return
            }
            flashAvailable = false
            try {
                request.set(CaptureRequest.FLASH_MODE, null)
                capture.setRepeatingRequest(request.build(), null, main)
            } catch (_: Exception) {
                fail(generation)
                return
            }
        }
        onTorchAvailable(flashAvailable)
    }

    private fun listen(source: ImageReader, worker: Handler, version: Int) {
        var lastFrameAt = 0L
        val decoder = QRCodeReader()
        val hints = mapOf(DecodeHintType.TRY_HARDER to true)
        source.setOnImageAvailableListener({ input ->
            val image = try {
                input.acquireLatestImage()
            } catch (_: IllegalStateException) {
                null
            }
            image?.use {
                val now = SystemClock.elapsedRealtime()
                if (now - lastFrameAt < 120L) return@use
                lastFrameAt = now
                val code = try {
                    decoder.decode(bitmap(it), hints).text
                } catch (_: ReaderException) {
                    null
                } catch (_: IllegalStateException) {
                    null
                }
                if (code != null && adminLoginQrToken(code) != null) {
                    main.post {
                        if (version == generation && active && !finished) {
                            finished = true
                            close()
                            onScan(code)
                        }
                    }
                }
            }
        }, worker)
    }

    private fun bitmap(image: Image): BinaryBitmap {
        val width = image.width
        val height = image.height
        val plane = image.planes[0]
        val data = plane.buffer
        val start = data.position()
        val luminance = ByteArray(width * height)
        for (row in 0 until height) {
            data.position(start + row * plane.rowStride)
            data.get(luminance, row * width, width)
        }
        return BinaryBitmap(HybridBinarizer(PlanarYUVLuminanceSource(
            luminance, width, height, 0, 0, width, height, false,
        )))
    }

    private fun transformPreview() {
        val size = previewSize ?: return
        if (preview.width == 0 || preview.height == 0) return
        val degrees = when (preview.display?.rotation) {
            Surface.ROTATION_90 -> 90
            Surface.ROTATION_180 -> 180
            Surface.ROTATION_270 -> 270
            else -> 0
        }
        val rotation = (sensorRotation + if (front) degrees else 360 - degrees) % 360
        val rotated = rotation == 90 || rotation == 270
        val width = if (rotated) size.height else size.width
        val height = if (rotated) size.width else size.height
        val scale = maxOf(preview.width.toFloat() / width, preview.height.toFloat() / height)
        val centerX = preview.width / 2f
        val centerY = preview.height / 2f
        val matrix = Matrix().apply {
            setRectToRect(
                RectF(0f, 0f, preview.width.toFloat(), preview.height.toFloat()),
                RectF(centerX - size.width / 2f, centerY - size.height / 2f, centerX + size.width / 2f, centerY + size.height / 2f),
                Matrix.ScaleToFit.FILL,
            )
            postRotate(rotation.toFloat(), centerX, centerY)
            postScale(if (front) -scale else scale, scale, centerX, centerY)
        }
        preview.setTransform(matrix)
    }

    private fun fail(version: Int) {
        if (version != generation || finished) return
        finished = true
        close()
        if (active) onUnavailable()
    }

    private fun close() {
        generation++
        opening = false
        session?.close()
        session = null
        repeatingRequest = null
        flashAvailable = false
        torchRequested = false
        onTorchAvailable(false)
        device?.close()
        device = null
        val oldReader = reader
        reader = null
        oldReader?.setOnImageAvailableListener(null, null)
        val oldDecoder = decoderThread
        decoderThread = null
        // Let any decode already using an Image finish before releasing its buffers.
        if (oldDecoder != null) {
            Handler(oldDecoder.looper).post { oldReader?.close() }
            oldDecoder.quitSafely()
        } else {
            oldReader?.close()
        }
        previewSurface?.release()
        previewSurface = null
    }
}
