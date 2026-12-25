package com.sameh.carromoverlay

import android.graphics.Bitmap
import android.graphics.Color

data class DetectedBoard(
    val striker: Vec2,
    val pieces: List<Vec2>
)

object BoardDetector {
    fun detect(frame: Bitmap, boardRect: android.graphics.RectF): DetectedBoard? {
        val left = (frame.width * boardRect.left).toInt().coerceIn(0, frame.width - 1)
        val top = (frame.height * boardRect.top).toInt().coerceIn(0, frame.height - 1)
        val right = (frame.width * boardRect.right).toInt().coerceIn(left + 1, frame.width)
        val bottom = (frame.height * boardRect.bottom).toInt().coerceIn(top + 1, frame.height)

        val w = right - left
        val h = bottom - top
        if (w < 40 || h < 40) return null

        val step = 6
        val candidates = mutableListOf<Vec2>()

        var y = top
        while (y < bottom) {
            var x = left
            while (x < right) {
                val c = frame.getPixel(x, y)
                val r = Color.red(c)
                val g = Color.green(c)
                val b = Color.blue(c)
                val max = maxOf(r, g, b)
                val min = minOf(r, g, b)
                val sat = if (max == 0) 0f else (max - min).toFloat() / max

                // التقاط القطع الفاتحة (عاجي/أبيض) أو الحمراء الواضحة (الملكة)
                val isWhitePiece = r > 205 && g > 195 && b > 170 && sat < 0.25f
                val isRedQueen = r > 175 && g < 85 && b < 85

                if (isWhitePiece || isRedQueen) {
                    val nx = (x - left).toFloat() / w
                    val ny = (y - top).toFloat() / h
                    if (ny in 0.14f..0.88f) {
                        candidates += Vec2(nx, ny)
                    }
                }
                x += step
            }
            y += step
        }

        if (candidates.isEmpty()) return null

        // تجميع تقريبي لتقليل النقاط المتكررة لنفس القطعة
        val clustered = mutableListOf<Vec2>()
        for (pt in candidates) {
            if (clustered.none { kotlin.math.hypot(it.x - pt.x, it.y - pt.y) < 0.045f }) {
                clustered += pt
            }
        }

        val striker = clustered.maxByOrNull { it.y } ?: Vec2(0.5f, 0.82f)
        val targets = clustered.filter { it != striker && it.y < 0.76f }.take(14)

        return DetectedBoard(striker = striker, pieces = targets)
    }
}
