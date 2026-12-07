package com.jd.app.sensor

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.ImageFormat
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.CaptureResult
import android.hardware.camera2.TotalCaptureResult
import android.hardware.camera2.params.OutputConfiguration
import android.hardware.camera2.params.SessionConfiguration
import android.media.Image
import android.media.ImageReader
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.jd.core.shared.CameraExposure
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Takes one settled front-camera frame and reports its automatic exposure and brightness (ISSUE-DEC1.3-O187), as a
 * second light meter when the light sensor reads 0 lx. The front camera faces the same way as the light sensor. No image
 * is kept: only the numbers leave this class. Plain Camera2, as one headless frame needs no preview or lifecycle.
 */
class CameraLightMeter(private val context: Context) {
    private val cameraManager = context.getSystemService(CameraManager::class.java)
    private val busy = AtomicBoolean(false)

    private val frontCameraId: String? by lazy {
        try {
            cameraManager?.cameraIdList?.firstOrNull {
                cameraManager.getCameraCharacteristics(it).get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_FRONT
            }
        } catch (e: Exception) {
            null
        }
    }

    val hasFrontCamera: Boolean get() = frontCameraId != null

    fun hasPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

    /**
     * Measures once on its own thread and calls [onResult] there with the exposure, or null and the reason. Returns false
     * without measuring while a measurement is running.
     */
    fun measure(onResult: (CameraExposure?, String?) -> Unit): Boolean {
        if (!busy.compareAndSet(false, true)) return false
        val id = frontCameraId
        val failure = when {
            id == null -> "no front camera"
            !hasPermission() -> "no camera permission"
            else -> null
        }
        if (failure != null || id == null) {
            busy.set(false)
            onResult(null, failure)
            return true
        }
        Attempt(id, onResult).start()
        return true
    }

    private inner class Attempt(private val id: String, private val onResult: (CameraExposure?, String?) -> Unit) {
        private val thread = HandlerThread("CameraLightMeter").also { it.start() }
        private val handler = Handler(thread.looper)
        private var device: CameraDevice? = null
        private var session: CameraCaptureSession? = null
        private var reader: ImageReader? = null
        private var firstFrameMs: Long? = null
        private var frames = 0
        private var lastLuma: Double? = null
        private var isDone = false

        @android.annotation.SuppressLint("MissingPermission") // Checked in measure(); a later refusal is caught.
        fun start() {
            handler.postDelayed({ finish(null, "timed out") }, CAMERA_TIMEOUT_MS)
            handler.post {
                try {
                    cameraManager.openCamera(id, stateCallback, handler)
                } catch (e: Exception) { // SecurityException without the camera service type, CameraAccessException.
                    finish(null, "open refused: ${e.message}")
                }
            }
        }

        private val stateCallback = object : CameraDevice.StateCallback() {
            override fun onOpened(camera: CameraDevice) {
                device = camera
                if (isDone) {
                    closeAll()
                    return
                }
                try {
                    configure(camera)
                } catch (e: Exception) {
                    finish(null, "configure failed: ${e.message}")
                }
            }

            override fun onDisconnected(camera: CameraDevice) {
                device = camera
                finish(null, "camera taken by another app")
            }

            override fun onError(camera: CameraDevice, error: Int) {
                device = camera
                finish(null, "camera error $error")
            }

            // The camera's last callback: only now may its thread end.
            override fun onClosed(camera: CameraDevice) {
                thread.quitSafely()
            }
        }

        private fun configure(camera: CameraDevice) {
            val sizes = cameraManager.getCameraCharacteristics(id)
                .get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)?.getOutputSizes(ImageFormat.YUV_420_888)
            val size = sizes?.minByOrNull { it.width * it.height } ?: return finish(null, "no YUV size")
            val imageReader = ImageReader.newInstance(size.width, size.height, ImageFormat.YUV_420_888, 2)
            reader = imageReader
            imageReader.setOnImageAvailableListener({ r -> r.acquireLatestImage()?.use { lastLuma = meanLuma(it) } }, handler)
            val callback = object : CameraCaptureSession.StateCallback() {
                override fun onConfigured(s: CameraCaptureSession) {
                    session = s
                    if (isDone) return finish(null, null)
                    try {
                        val request = camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                            addTarget(imageReader.surface)
                            set(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_AUTO)
                            set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
                        }.build()
                        s.setRepeatingRequest(request, captureCallback, handler)
                    } catch (e: Exception) {
                        finish(null, "request failed: ${e.message}")
                    }
                }

                override fun onConfigureFailed(s: CameraCaptureSession) {
                    session = s
                    finish(null, "session failed")
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val executor = Executor { handler.post(it) }
                camera.createCaptureSession(
                    SessionConfiguration(SessionConfiguration.SESSION_REGULAR, listOf(OutputConfiguration(imageReader.surface)), executor, callback)
                )
            } else {
                @Suppress("DEPRECATION")
                camera.createCaptureSession(listOf(imageReader.surface), callback, handler)
            }
        }

        private val captureCallback = object : CameraCaptureSession.CaptureCallback() {
            override fun onCaptureCompleted(s: CameraCaptureSession, request: CaptureRequest, result: TotalCaptureResult) {
                if (isDone) return
                val nowMs = SystemClock.elapsedRealtime()
                val firstMs = firstFrameMs ?: nowMs.also { firstFrameMs = it }
                frames++
                val ae = result.get(CaptureResult.CONTROL_AE_STATE)
                val converged = ae == CaptureResult.CONTROL_AE_STATE_CONVERGED || ae == CaptureResult.CONTROL_AE_STATE_FLASH_REQUIRED ||
                    ae == CaptureResult.CONTROL_AE_STATE_LOCKED
                // In darkness the exposure never converges: its longest time is the answer.
                val settled = (converged && frames >= CAMERA_MIN_FRAMES) || nowMs - firstMs >= CAMERA_SETTLE_MS
                val luma = lastLuma ?: return
                if (!settled) return
                val exposureNs = result.get(CaptureResult.SENSOR_EXPOSURE_TIME) ?: return finish(null, "no exposure time")
                val sensitivity = result.get(CaptureResult.SENSOR_SENSITIVITY) ?: return finish(null, "no sensitivity")
                val boost = result.get(CaptureResult.CONTROL_POST_RAW_SENSITIVITY_BOOST) ?: 100
                val fNumber = result.get(CaptureResult.LENS_APERTURE)
                    ?: cameraManager.getCameraCharacteristics(id).get(CameraCharacteristics.LENS_INFO_AVAILABLE_APERTURES)?.firstOrNull()
                    ?: DEFAULT_F_NUMBER
                finish(CameraExposure(exposureNs, sensitivity * boost / 100, fNumber.toDouble(), luma), null)
            }
        }

        /** Closes everything once, then reports; a null [failure] with no exposure reports nothing new. */
        private fun finish(exposure: CameraExposure?, failure: String?) {
            if (isDone) {
                closeAll()
                return
            }
            isDone = true
            handler.removeCallbacksAndMessages(null)
            val wasOpen = device != null
            closeAll()
            // An open camera still calls back after close(); onClosed ends the thread then. A camera that never opened
            // may still open late: onOpened closes it, so its onClosed ends the thread too, else this delayed quit.
            if (!wasOpen) handler.postDelayed({ if (device == null) thread.quitSafely() }, CAMERA_TIMEOUT_MS)
            busy.set(false)
            onResult(exposure, failure ?: if (exposure == null) "stopped" else null)
        }

        private fun closeAll() {
            runCatching { session?.close() }
            runCatching { device?.close() }
            runCatching { reader?.close() }
            session = null
            device = null
            reader = null
        }
    }

    private companion object {
        const val CAMERA_TIMEOUT_MS = 5_000L
        const val CAMERA_SETTLE_MS = 2_500L
        const val CAMERA_MIN_FRAMES = 5
        const val DEFAULT_F_NUMBER = 2.0f
        const val SAMPLE_STEP = 4

        /** The average of every [SAMPLE_STEP]th luma value in every [SAMPLE_STEP]th row. */
        fun meanLuma(image: Image): Double {
            val plane = image.planes[0]
            val buffer = plane.buffer
            var sum = 0L
            var count = 0
            for (y in 0 until image.height step SAMPLE_STEP) {
                val row = y * plane.rowStride
                for (x in 0 until image.width step SAMPLE_STEP) {
                    val index = row + x * plane.pixelStride
                    if (index >= buffer.limit()) continue
                    sum += buffer.get(index).toInt() and 0xff
                    count++
                }
            }
            return if (count == 0) 0.0 else sum.toDouble() / count
        }
    }
}
