package dev.orestegabo.sequo.feature.auth

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.UIKitInteropProperties
import androidx.compose.ui.viewinterop.UIKitView
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.readValue
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import platform.AVFoundation.*
import platform.CoreGraphics.CGRectZero
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.QuartzCore.CATransaction
import platform.UIKit.*
import platform.darwin.NSObject
import platform.darwin.NSObjectProtocol
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue
import platform.darwin.dispatch_queue_create

@OptIn(ExperimentalForeignApi::class)
@Composable
internal actual fun AdminSignInQrCamera(
    modifier: Modifier,
    torchEnabled: Boolean,
    onTorchAvailable: (Boolean) -> Unit,
    onScan: (String) -> Unit,
    onUnavailable: () -> Unit,
) {
    val scan = rememberUpdatedState(onScan)
    val unavailable = rememberUpdatedState(onUnavailable)
    val torchAvailable = rememberUpdatedState(onTorchAvailable)
    val camera = remember {
        IosAdminQrCamera({ scan.value(it) }, { unavailable.value() }, { torchAvailable.value(it) })
    }
    LaunchedEffect(camera, torchEnabled) { camera.setTorchEnabled(torchEnabled) }

    UIKitView(
        factory = { camera.preview },
        modifier = modifier,
        properties = UIKitInteropProperties(isInteractive = false, isNativeAccessibilityEnabled = false),
    )
    DisposableEffect(camera) {
        camera.attach()
        onDispose { camera.dispose() }
    }
}

@OptIn(ExperimentalForeignApi::class, ExperimentalAtomicApi::class)
private class IosAdminQrCamera(
    private val onScan: (String) -> Unit,
    private val onUnavailable: () -> Unit,
    private val onTorchAvailable: (Boolean) -> Unit,
) {
    private val session = AVCaptureSession()
    private val metadata = AVCaptureMetadataOutput()
    val preview = QrPreview(session)
    private val queue = dispatch_queue_create("dev.orestegabo.sequo.qr-camera", null)
    private val center = NSNotificationCenter.defaultCenter
    private val observers = mutableListOf<NSObjectProtocol>()

    // Main-queue state. AVFoundation session configuration and start/stop use one serial queue.
    private var active = false
    private var disposed = false
    private var finished = false
    private var authorized = false
    private val captureRequested = AtomicBoolean(false)
    private val torchRequested = AtomicBoolean(false)
    private var configured = false
    private var captureDevice: AVCaptureDevice? = null

    private val delegate = object : NSObject(), AVCaptureMetadataOutputObjectsDelegateProtocol {
        override fun captureOutput(
            output: AVCaptureOutput,
            didOutputMetadataObjects: List<*>,
            fromConnection: AVCaptureConnection,
        ) {
            if (!active || disposed || finished) return
            val code = didOutputMetadataObjects.asSequence()
                .filterIsInstance<AVMetadataMachineReadableCodeObject>()
                .filter { it.type == AVMetadataObjectTypeQRCode }
                .mapNotNull { it.stringValue }
                .firstOrNull { adminLoginQrToken(it) != null } ?: return
            finished = true
            stop()
            onScan(code)
        }
    }

    fun attach() {
        active = UIApplication.sharedApplication.applicationState == UIApplicationState.UIApplicationStateActive
        observe(UIApplicationDidBecomeActiveNotification) {
            active = true
            start()
        }
        observe(UIApplicationWillResignActiveNotification) {
            active = false
            stop()
        }
        observe(AVCaptureSessionRuntimeErrorNotification, session) { if (active) fail() }
        observe(AVCaptureSessionWasInterruptedNotification, session) { if (active) fail() }

        if (AVCaptureDevice.defaultDeviceWithMediaType(AVMediaTypeVideo) == null) {
            fail()
            return
        }
        when (AVCaptureDevice.authorizationStatusForMediaType(AVMediaTypeVideo)) {
            AVAuthorizationStatusAuthorized -> {
                authorized = true
                start()
            }
            AVAuthorizationStatusNotDetermined -> AVCaptureDevice.requestAccessForMediaType(AVMediaTypeVideo) { granted ->
                dispatch_async(dispatch_get_main_queue()) {
                    if (!disposed && !finished) {
                        authorized = granted
                        if (granted) start() else fail()
                    }
                }
            }
            else -> fail()
        }
    }

    private fun observe(name: String?, source: Any? = null, action: () -> Unit) {
        observers += center.addObserverForName(name, source, NSOperationQueue.mainQueue) {
            if (!disposed && !finished) action()
        }
    }

    fun setTorchEnabled(enabled: Boolean) {
        torchRequested.store(enabled)
        dispatch_async(queue) {
            if (captureRequested.load() && session.running) {
                val available = applyTorch(torchRequested.load())
                dispatch_async(dispatch_get_main_queue()) {
                    if (active && !disposed && !finished) onTorchAvailable(available)
                }
            }
        }
    }

    private fun start() {
        if (!active || !authorized || disposed || finished) return
        captureRequested.store(true)
        dispatch_async(queue) {
            if (!captureRequested.load()) return@dispatch_async
            if (!configured) {
                configured = configure()
                if (!configured) {
                    dispatch_async(dispatch_get_main_queue()) { fail() }
                    return@dispatch_async
                }
            }
            if (!captureRequested.load()) return@dispatch_async
            if (!session.running) session.startRunning()
            val running = session.running
            val torchAvailable = running && applyTorch(captureRequested.load() && torchRequested.load())
            dispatch_async(dispatch_get_main_queue()) {
                if (!disposed && !finished && active) {
                    if (!running) {
                        fail()
                    } else {
                        onTorchAvailable(torchAvailable)
                        preview.setNeedsLayout()
                    }
                }
            }
        }
    }

    private fun configure(): Boolean {
        val camera = AVCaptureDevice.defaultDeviceWithMediaType(AVMediaTypeVideo) ?: return false
        val input = AVCaptureDeviceInput.deviceInputWithDevice(camera, error = null) ?: return false
        session.beginConfiguration()
        try {
            if (!session.canAddInput(input) || !session.canAddOutput(metadata)) return false
            session.addInput(input)
            session.addOutput(metadata)
            if (session.canSetSessionPreset(AVCaptureSessionPresetHigh)) session.sessionPreset = AVCaptureSessionPresetHigh
        } finally {
            session.commitConfiguration()
        }
        if (AVMetadataObjectTypeQRCode !in metadata.availableMetadataObjectTypes) return false
        metadata.setMetadataObjectsDelegate(delegate, dispatch_get_main_queue())
        metadata.metadataObjectTypes = listOf(AVMetadataObjectTypeQRCode)
        captureDevice = camera
        return true
    }

    private fun applyTorch(enabled: Boolean): Boolean {
        val camera = captureDevice ?: return false
        if (!camera.hasTorch) return false
        val available = camera.torchAvailable && camera.isTorchModeSupported(AVCaptureTorchModeOn)
        val mode = if (enabled && available) AVCaptureTorchModeOn else AVCaptureTorchModeOff
        if (camera.torchMode == mode) return available
        if (!camera.isTorchModeSupported(mode) || !camera.lockForConfiguration(null)) return false
        return try {
            if (mode == AVCaptureTorchModeOn) {
                camera.setTorchModeOnWithLevel(AVCaptureMaxAvailableTorchLevel, null)
            } else {
                camera.torchMode = AVCaptureTorchModeOff
                available
            }
        } finally {
            camera.unlockForConfiguration()
        }
    }

    private fun stop() {
        captureRequested.store(false)
        torchRequested.store(false)
        onTorchAvailable(false)
        dispatch_async(queue) {
            applyTorch(false)
            if (session.running) session.stopRunning()
        }
    }

    private fun fail() {
        if (disposed || finished) return
        finished = true
        stop()
        onUnavailable()
    }

    fun dispose() {
        disposed = true
        captureRequested.store(false)
        torchRequested.store(false)
        observers.forEach { center.removeObserver(it) }
        observers.clear()
        preview.detach()
        dispatch_async(queue) {
            metadata.setMetadataObjectsDelegate(null, null)
            applyTorch(false)
            if (session.running) session.stopRunning()
        }
    }
}

@OptIn(ExperimentalForeignApi::class)
@Suppress("DEPRECATION")
private class QrPreview(session: AVCaptureSession) : UIView(frame = CGRectZero.readValue()) {
    private val captureLayer = AVCaptureVideoPreviewLayer(session = session).also {
        it.videoGravity = AVLayerVideoGravityResizeAspectFill
        layer.addSublayer(it)
    }

    override fun layoutSubviews() {
        super.layoutSubviews()
        CATransaction.begin()
        CATransaction.setDisableActions(true)
        captureLayer.frame = bounds
        val orientation = when (window?.windowScene?.interfaceOrientation) {
            UIInterfaceOrientationLandscapeLeft -> AVCaptureVideoOrientationLandscapeLeft
            UIInterfaceOrientationLandscapeRight -> AVCaptureVideoOrientationLandscapeRight
            UIInterfaceOrientationPortraitUpsideDown -> AVCaptureVideoOrientationPortraitUpsideDown
            else -> AVCaptureVideoOrientationPortrait
        }
        captureLayer.connection?.let { connection ->
            if (connection.supportsVideoOrientation) connection.videoOrientation = orientation
        }
        CATransaction.commit()
    }

    fun detach() {
        captureLayer.removeFromSuperlayer()
    }
}
