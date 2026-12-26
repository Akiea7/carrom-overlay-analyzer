package com.sameh.carromoverlay

import android.graphics.Bitmap
import android.graphics.Color

enum class PieceColor { BLACK, WHITE, RED }

data class Piece(val pos: Vec2, val color: PieceColor)

data class DetectedBoard(
    val striker: Vec2,
    val pieces: List<Piece>
) {
    val piecePoints: List<Vec2> get() = pieces.map { it.pos }
}

object BoardDetector {

    fun detect(frame: Bitmap, boardRect: android.graphics.RectF): DetectedBoard? {
        val left = (frame.width * boardRect.left).toInt().coerceIn(0, frame.width - 1)
        val top = (frame.height * boardRect.top).toInt().coerceIn(0, frame.height - 1)
        val right = (frame.width * boardRect.right).toInt().coerceIn(left + 1, frame.width)
        val bottom = (frame.height * boardRect.bottom).toInt().coerceIn(top + 1, frame.height)
        val w = right - left
        val h = bottom - top
        if (w < 40 || h < 40) return null

        val step = 2
        val hsv = FloatArray(3)

        val greenPts = mutableListOf<Vec2>()
        val blackPts = mutableListOf<Vec2>()
        val whitePts = mutableListOf<Vec2>()
        val redPts = mutableListOf<Vec2>()

        var y = top
        while (y < bottom) {
            var x = left
            while (x < right) {
                val c = frame.getPixel(x, y)
                Color.colorToHSV(c, hsv)
                val hue = hsv[0]
                val sat = hsv[1]
                val val_ = hsv[2]
                val nx = (x - left).toFloat() / w
                val ny = (y - top).toFloat() / h

                when {
                    // المضرب الأخضر (مشبع)
                    hue in 70f..160f && sat > 0.45f && val_ > 0.35f -> greenPts += Vec2(nx, ny)
                    // الملكة الحمراء
                    (hue < 15f || hue > 345f) && sat > 0.5f && val_ > 0.35f -> redPts += Vec2(nx, ny)
                    // أسود نقي (أغمق من الظلال)
                    val_ < 0.22f && sat < 0.4f -> blackPts += Vec2(nx, ny)
                    // أبيض نقي (أفتح من الخشب)
                    val_ > 0.82f && sat < 0.18f -> whitePts += Vec2(nx, ny)
                }
                x += step
            }
            y += step
        }

        // تجميع + فلترة ذكية (حجم + استدارة + كثافة)
        fun findBlobs(pts: List<Vec2>, minCount: Int, maxCount: Int, minDist: Float): List<Vec2> {
            val centers = mutableListOf<FloatArray>() // x,y,count,minX,maxX,minY,maxY
            for (pt in pts) {
                var idx = -1
                for (i in centers.indices) {
                    if (kotlin.math.hypot(centers[i][0] - pt.x, centers[i][1] - pt.y) < minDist) {
                        idx = i; break
                    }
                }
                if (idx == -1) {
                    centers.add(floatArrayOf(pt.x, pt.y, 1f, pt.x, pt.x, pt.y, pt.y))
                } else {
                    val c = centers[idx]
                    c[0] = (c[0] * c[2] + pt.x) / (c[2] + 1f)
                    c[1] = (c[1] * c[2] + pt.y) / (c[2] + 1f)
                    c[2] += 1f
                    c[3] = minOf(c[3], pt.x); c[4] = maxOf(c[4], pt.x)
                    c[5] = minOf(c[5], pt.y); c[6] = maxOf(c[6], pt.y)
                }
            }
            return centers.filter { c ->
                val count = c[2]
                if (count < minCount || count > maxCount) return@filter false
                val bw = c[4] - c[3]
                val bh = c[6] - c[5]
                if (bw <= 0f || bh <= 0f) return@filter false
                val aspect = bw / bh
                if (aspect < 0.6f || aspect > 1.6f) return@filter false  // ليست دائرية
                val density = count / (bw * bh)
                density > 0.5f  // الدائرة الكاملة ~0.78، الخطوط الرفيعة أقل
            }.map { Vec2(it[0], it[1]) }
        }

        val greenBlobs = findBlobs(greenPts, 20, 400, 0.04f)
        val blackBlobs = findBlobs(blackPts, 15, 300, 0.035f)
        val whiteBlobs = findBlobs(whitePts, 15, 300, 0.035f)
        val redBlobs  = findBlobs(redPts,  10, 200, 0.035f)

        val striker = greenBlobs.firstOrNull() ?: Vec2(0.5f, 0.85f)

        val pieces = mutableListOf<Piece>()
        pieces += blackBlobs.map { Piece(it, PieceColor.BLACK) }
        pieces += whiteBlobs.map { Piece(it, PieceColor.WHITE) }
        pieces += redBlobs.map  { Piece(it, PieceColor.RED) }

        val finalPieces = pieces.filter {
            kotlin.math.hypot(it.pos.x - striker.x, it.pos.y - striker.y) > 0.06f
        }.take(19)

        if (finalPieces.isEmpty() && greenBlobs.isEmpty()) return null
        return DetectedBoard(striker = striker, pieces = finalPieces)
    }
}
