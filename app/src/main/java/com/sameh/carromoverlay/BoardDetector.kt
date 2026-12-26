package com.sameh.carromoverlay

import android.graphics.Bitmap
import org.opencv.android.Utils
import org.opencv.core.Core
import org.opencv.core.Mat
import org.opencv.core.MatOfPoint
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Point
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import kotlin.math.PI

enum class PieceColor { BLACK, WHITE, RED }

data class Piece(val pos: Vec2, val color: PieceColor)

data class DetectedBoard(
    val striker: Vec2,
    val pieces: List<Piece>
) {
    val piecePoints: List<Vec2> get() = pieces.map { it.pos }
}

object BoardDetector {

    private val strikerLower = Scalar(35.0, 80.0, 80.0)
    private val strikerUpper = Scalar(85.0, 255.0, 255.0)
    private val blackLower = Scalar(0.0, 0.0, 0.0)
    private val blackUpper = Scalar(180.0, 90.0, 70.0)
    private val whiteLower = Scalar(0.0, 0.0, 210.0)
    private val whiteUpper = Scalar(180.0, 40.0, 255.0)
    private val redLower1 = Scalar(0.0, 120.0, 80.0)
    private val redUpper1 = Scalar(10.0, 255.0, 255.0)
    private val redLower2 = Scalar(170.0, 120.0, 80.0)
    private val redUpper2 = Scalar(180.0, 255.0, 255.0)

    fun detect(frame: Bitmap, boardRect: android.graphics.RectF): DetectedBoard? {
        val left = (frame.width * boardRect.left).toInt().coerceIn(0, frame.width - 1)
        val top = (frame.height * boardRect.top).toInt().coerceIn(0, frame.height - 1)
        val right = (frame.width * boardRect.right).toInt().coerceIn(left + 1, frame.width)
        val bottom = (frame.height * boardRect.bottom).toInt().coerceIn(top + 1, frame.height)
        if (right - left < 40 || bottom - top < 40) return null

        val src = Mat()
        Utils.bitmapToMat(frame, src)
        Imgproc.cvtColor(src, src, Imgproc.COLOR_RGBA2RGB)
        val roi = Mat(src, org.opencv.core.Rect(left, top, right - left, bottom - top))
        src.release()

        val hsv = Mat()
        Imgproc.cvtColor(roi, hsv, Imgproc.COLOR_RGB2HSV)
        Imgproc.GaussianBlur(hsv, hsv, Size(5.0, 5.0), 0.0)
        val w = roi.width().toFloat()
        val h = roi.height().toFloat()

        val mStriker = Mat(); val mBlack = Mat(); val mWhite = Mat(); val mRed = Mat()
        Core.inRange(hsv, strikerLower, strikerUpper, mStriker)
        Core.inRange(hsv, blackLower, blackUpper, mBlack)
        Core.inRange(hsv, whiteLower, whiteUpper, mWhite)
        val r1 = Mat(); val r2 = Mat()
        Core.inRange(hsv, redLower1, redUpper1, r1)
        Core.inRange(hsv, redLower2, redUpper2, r2)
        Core.bitwise_or(r1, r2, mRed)
        r1.release(); r2.release()

        val kernel = Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, Size(3.0, 3.0))
        for (m in listOf(mStriker, mBlack, mWhite, mRed)) {
            Imgproc.morphologyEx(m, m, Imgproc.MORPH_OPEN, kernel)
            Imgproc.morphologyEx(m, m, Imgproc.MORPH_CLOSE, kernel)
        }
        kernel.release()

        val strikerPts = findCenters(mStriker, 250.0, 4000.0, 0.40)
        val blackPts = findCenters(mBlack, 180.0, 3000.0, 0.40)
        val whitePts = findCenters(mWhite, 180.0, 3000.0, 0.40)
        val redPts = findCenters(mRed, 150.0, 2500.0, 0.35)

        hsv.release(); roi.release()
        mStriker.release(); mBlack.release(); mWhite.release(); mRed.release()

        val striker = strikerPts.firstOrNull()?.let {
            Vec2((it.x / w).toFloat(), (it.y / h).toFloat())
        } ?: Vec2(0.5f, 0.85f)

        val pieces = mutableListOf<Piece>()
        pieces += blackPts.map { Piece(Vec2((it.x / w).toFloat(), (it.y / h).toFloat()), PieceColor.BLACK) }
        pieces += whitePts.map { Piece(Vec2((it.x / w).toFloat(), (it.y / h).toFloat()), PieceColor.WHITE) }
        pieces += redPts.map  { Piece(Vec2((it.x / w).toFloat(), (it.y / h).toFloat()), PieceColor.RED) }

        val finalPieces = pieces.filter {
            kotlin.math.hypot(it.pos.x - striker.x, it.pos.y - striker.y) > 0.06f
        }.take(19)

        if (finalPieces.isEmpty() && strikerPts.isEmpty()) return null
        return DetectedBoard(striker = striker, pieces = finalPieces)
    }

    private fun findCenters(mask: Mat, minArea: Double, maxArea: Double, minCirc: Double): List<Point> {
        // ===== استخدام MatOfPoint (المتوقع من findContours) =====
        val contours = mutableListOf<MatOfPoint>()
        val hierarchy = Mat()
        Imgproc.findContours(mask, contours, hierarchy, Imgproc.RETR_EXTERNAL, Imgproc.CHAIN_APPROX_SIMPLE)
        hierarchy.release()
        val out = mutableListOf<Point>()
        for (c in contours) {
            val area = Imgproc.contourArea(c)
            if (area < minArea || area > maxArea) continue
            // ===== تحويل إلى MatOfPoint2f للدوال التي تحتاجها =====
            val c2f = MatOfPoint2f(*c.toArray())
            val per = Imgproc.arcLength(c2f, true)
            if (per < 1e-3) continue
            val circularity = 4 * PI * area / (per * per)
            if (circularity < minCirc) continue
            val mom = Imgproc.moments(c2f)
            if (mom.m00 < 1e-3) continue
            out.add(Point(mom.m10 / mom.m00, mom.m01 / mom.m00))
            c2f.release()
        }
        for (c in contours) c.release()
        return out
    }
}
