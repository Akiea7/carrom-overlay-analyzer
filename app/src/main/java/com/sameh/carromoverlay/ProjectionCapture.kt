package com.sameh.carromoverlay

import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.os.Handler
import android.os.HandlerThread
import android.view.Surface

class ProjectionCapture(
    private val projection: MediaProjection,
    private val width: Int = 540,
    private val height: Int = 960,
    private val dpi: Int = 240,
    private val onProjectionStopped: (() -> Unit)? = null
) {
    private val reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
    private var virtualDisplay: VirtualDisplay? = null
    private var captureThread: HandlerThread? = null
    private var captureHandler: Handler? = null
    private var callbackRegistered = false

    @Volatile
    var lastState: String = "IDLE"
        private set

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            lastState = "PROJ_STOPPED"
            virtualDisplay?.release()
            virtualDisplay = null
            onProjectionStopped?.invoke()
        }
    }

    fun start(onFrameReady: (ImageReader) -> Unit) {
        if (captureThread == null) {
            captureThread = HandlerThread("ProjectionCaptureThread").apply { start() }
            captureHandler = Handler(captureThread!!.looper)
        }
        if (!callbackRegistered) {
            try {
                projection.registerCallback(projectionCallback, captureHandler)
                callbackRegistered = true
            } catch (_: Throwable) {
            }
        }
        virtualDisplay?.release()
        try {
            virtualDisplay = projection.createVirtualDisplay(
                "CarromCapture",
                width,
                height,
                dpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                reader.surface,
                null,
                captureHandler
            )
            lastState = "VD_OK"
        } catch (t: Throwable) {
            lastState = "VD_ERR:${t.javaClass.simpleName}"
            return
        }
        reader.setOnImageAvailableListener({ ir ->
            lastState = "IMG_CB"
            try {
                onFrameReady(ir)
            } catch (_: Throwable) {
            }
        }, captureHandler)
    }

    fun setSurface(surface: Surface?) {
        virtualDisplay?.release()
        virtualDisplay = projection.createVirtualDisplay(
            "CarromCapture",
            width,
            height,
            dpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            surface ?: reader.surface,
            null,
            captureHandler
        )
    }

    fun stop() {
        virtualDisplay?.release()
        virtualDisplay = null
        reader.setOnImageAvailableListener(null, null)
        reader.close()
        if (callbackRegistered) {
            try {
                projection.unregisterCallback(projectionCallback)
            } catch (_: Throwable) {
            }
            callbackRegistered = false
        }
        captureThread?.quitSafely()
        captureThread = null
        captureHandler = null
        try {
            projection.stop()
        } catch (_: Throwable) {
        }
        lastState = "STOPPED"
    }
}
