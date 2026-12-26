package com.sameh.carromoverlay

import android.graphics.Bitmap
import android.graphics.Color
import org.opencv.android.Utils
import org.opencv.core.Core
import org.opencv.core.Mat
import org.opencv.core.MatOfPoint
import org.opencv.core.Point
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc

enum class PieceColor { BLACK, WHITE, RED }

data class Piece(val pos: Vec2, val color: PieceColor)

data class DetectedBoard(
    val striker: Vec2,
    val pieces: List<Piece>
) {
    val piecePoints: List<Vec2> get() = pieces.map { it.pos }
}

object BoardDetector {

    // ===== عتبات HSV للقطع =====
    private val strikerLower = Scalar(35.0, 100.0, 100.0)   // أخضر
    private val strikerUpper = Scalar(85.0, 255.0, 255.0)

    private val blackLower = Scalar(0.0, 0.0, 0.0)          // أسود
    private val blackUpper = Scalar(180.0, 255.0, 60.0)

    private val whiteLower = Scalar(0.0, 0.0, 200.0)        // أبيض
    private val whiteUpper = Scalar(180.0, 30.0, 255.0)

    private val redLower1 = Scalar(0.0, 150.0, 100.0)       // أحمر (نطاق 1)
    private val redUpper1 = Scalar(10.0, 255.0, 255.0)
    private val redLower2 = Scalar(170.0, 150.0, 100.0)     // أحمر (نطاق 2)
    private val redUpper2 = Scalar(180.0, 255.0, 255.0)

    fun detect(frame: Bitmap, boardRect: android.graphics.RectF): DetectedBoard? {
        // تحويل Bitmap إلى Mat
        val srcMat = Mat()
        Utils.bitmapToMat(frame, srcMat)
        Imgproc.cvtColor(srcMat, srcMat, Imgproc.COLOR_RGBA2RGB)

        // قص منطقة الرقعة
        val left = (frame.width * boardRect.left).toInt().coerceIn(0, frame.width - 1)
        val top = (frame.height * boardRect.top).toInt().coerceIn(0, frame.height - 1)
        val right = (frame.width * boardRect.right).toInt().coerceIn(left + 1, frame.width)
        val bottom = (frame.height * boardRect.bottom).toInt().coerceIn(top + 1, frame.height)
        val roi = Mat(srcMat, org.opencv.core.Rect(left, top, right - left, bottom - top))

        // تحويل إلى HSV
        val hsvMat = Mat()
        Imgproc.cvtColor(roi, hsvMat, Imgproc.COLOR_RGB2HSV)

        // تطبيق فلاتر للضوضاء
        val blurred = Mat()
        Imgproc.GaussianBlur(hsvMat, blurred, Size(5.0, 5.0), 0.0)

        // كشف كل لون
        val strikerMask = Mat()
        Core.inRange(blurred, strikerLower, strikerUpper, strikerMask)

        val blackMask = Mat()
        Core.inRange(blurred, blackLower, blackUpper, blackMask)

        val whiteMask = Mat()
        Core.inRange(blurred, whiteLower, whiteUpper, whiteMask)

        val redMask1 = Mat()
        val redMask2 = Mat()
        Core.inRange(blurred, redLower1, redUpper1, redMask1)
        Core.inRange(blurred, redLower2, redUpper2, redMask2)
        val redMask = Mat()
        Core.bitwise_or(redMask1, redMask2, redMask)

        // كشف الدوائر باستخدام HoughCircles
        val strikerCircles = detectCircles(strikerMask, roi, minRadius = 15, maxRadius = 25)
        val blackCircles = detectCircles(blackMask, roi, minRadius = 12, maxRadius = 20)
        val whiteCircles = detectCircles(whiteMask, roi, minRadius = 12, maxRadius = 20)
        val redCircles = detectCircles(redMask, roi, minRadius = 12, maxRadius = 20)

        // تحويل الإحداثيات إلى نسبية (0..1)
        val w = roi.width().toFloat()
        val h = roi.height().toFloat()

        fun toVec2(p: Point) = Vec2((p.x / w).coerceIn(0f, 1f), (p.y / h).coerceIn(0f, 1f))

        val striker = strikerCircles.firstOrNull()?.let { toVec2(it) } ?: Vec2(0.5f, 0.85f)

        val pieces = mutableListOf<Piece>()
        pieces += blackCircles.map { Piece(toVec2(it), PieceColor.BLACK) }
        pieces += whiteCircles.map { Piece(toVec2(it), PieceColor.WHITE) }
        pieces += redCircles.map { Piece(toVec2(it), PieceColor.RED) }

        // إزالة القطع القريبة من المضرب
        val finalPieces = pieces.filter {
            kotlin.math.hypot(it.pos.x - striker.x, it.pos.y - striker.y) > 0.06f
        }.take(19)

        // تنظيف الذاكرة
        srcMat.release()
        roi.release()
        hsvMat.release()
        blurred.release()
        strikerMask.release()
        blackMask.release()
        whiteMask.release()
        redMask1.release()
        redMask2.release()
        redMask.release()

        if (finalPieces.isEmpty() && strikerCircles.isEmpty()) return null

        return DetectedBoard(striker = striker, pieces = finalPieces)
    }

    private fun detectCircles(mask: Mat, roi: Mat, minRadius: Int, maxRadius: Int): List<Point> {
        val circles = Mat()
        val gray = Mat()
        Imgproc.cvtColor(roi, gray, Imgproc.COLOR_RGB2GRAY)

        Imgproc.HoughCircles(
            gray,
            circles,
            Imgproc.HOUGH_GRADIENT,
            1.0,           // dp
            20.0,          // minDist بين الدوائر
            100.0,         // param1 (Canny threshold)
            30.0,          // param2 (accumulator threshold)
            minRadius,
            maxRadius
        )

        val result = mutableListOf<Point>()
        if (circles.cols() > 0) {
            for (i in 0 until circles.cols()) {
                val x = circles.get(0, i)[0].toFloat()
                val y = circles.get(0, i)[1].toFloat()
                result.add(Point(x.toDouble(), y.toDouble()))
            }
        }

        circles.release()
        gray.release()
        return result
    }
}
