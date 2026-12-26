package com.sameh.carromoverlay

import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.view.Surface

class ProjectionCapture(
    private val projection: MediaProjection,
    private val width: Int = 540,
    private val height: Int = 960,
    private val dpi: Int = 240
) {
    private val reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
    private var virtualDisplay: VirtualDisplay? = null

    fun start(onFrameReady: (ImageReader) -> Unit) {
        virtualDisplay = projection.createVirtualDisplay(
            "CarromCapture",
            width,
            height,
            dpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            reader.surface,
            null,
            null
        )
        reader.setOnImageAvailableListener({ ir -> onFrameReady(ir) }, null)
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
            null
        )
    }

    fun stop() {
        virtualDisplay?.release()
        reader.close()
        projection.stop()
    }
}
