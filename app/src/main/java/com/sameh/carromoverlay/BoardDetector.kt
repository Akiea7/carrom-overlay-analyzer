package com.sameh.carromoverlay

import android.content.Context
import android.graphics.Bitmap
import android.graphics.RectF
import org.opencv.android.Utils
import org.opencv.core.Core
import org.opencv.core.Mat
import org.opencv.core.MatOfPoint
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Point
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import org.tensorflow.lite.Interpreter
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.MappedByteBuffer
import java.nio.channels.FileChannel
import kotlin.math.PI
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

enum class PieceColor { BLACK, WHITE, RED }

data class Piece(val pos: Vec2, val color: PieceColor)

data class DetectedBoard(
    val striker: Vec2,
    val pieces: List<Piece>
) {
    val piecePoints: List<Vec2> get() = pieces.map { it.pos }
}

private data class BoxCand(
    val x1: Float,
    val y1: Float,
    val x2: Float,
    val y2: Float,
    val score: Float,
    val clsId: Int
)

object BoardDetector {

    private const val MODEL_ASSET = "best.tflite"
    private const val INPUT_SIZE = 512
    private const val NUM_CLASSES = 4
    private const val CONF_THR = 0.35f
    private const val IOU_THR = 0.45f

    @Volatile
    var lastStatus: String = "INIT"

    @Volatile
    private var interpreter: Interpreter? = null
    private var modelLoadFailed = false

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

    fun detect(frame: Bitmap, boardRect: RectF, appContext: Context? = null): DetectedBoard? {
        val left = (frame.width * boardRect.left).toInt().coerceIn(0, frame.width - 1)
        val top = (frame.height * boardRect.top).toInt().coerceIn(0, frame.height - 1)
        val right = (frame.width * boardRect.right).toInt().coerceIn(left + 1, frame.width)
        val bottom = (frame.height * boardRect.bottom).toInt().coerceIn(top + 1, frame.height)
        if (right - left < 40 || bottom - top < 40) {
            lastStatus = "ROI_SMALL"
            return null
        }

        val roiBitmap = Bitmap.createBitmap(frame, left, top, right - left, bottom - top)
        val tfliteResult = if (appContext != null) {
            try {
                detectWithTflite(roiBitmap, appContext)
            } catch (t: Throwable) {
                lastStatus = "TFLITE_ERR:${t.javaClass.simpleName}"
                null
            }
        } else {
            lastStatus = "NO_CTX"
            null
        }
        if (tfliteResult != null) {
            if (roiBitmap != frame) roiBitmap.recycle()
            return tfliteResult
        }

        val fallback = detectWithOpenCv(roiBitmap)
        if (roiBitmap != frame) roiBitmap.recycle()
        return fallback
    }

    private fun getInterpreter(context: Context): Interpreter? {
        if (modelLoadFailed) return null
        interpreter?.let { return it }
        synchronized(this) {
            interpreter?.let { return it }
            return try {
                val mapped = loadAssetModel(context, MODEL_ASSET)
                val opts = Interpreter.Options().apply { numThreads = 4 }
                Interpreter(mapped, opts).also {
                    interpreter = it
                    lastStatus = "TFLITE_READY"
                }
            } catch (_: Throwable) {
                modelLoadFailed = true
                lastStatus = "NO_ASSET"
                null
            }
        }
    }

    private fun loadAssetModel(context: Context, assetName: String): MappedByteBuffer {
        val afd = context.assets.openFd(assetName)
        FileInputStream(afd.fileDescriptor).use { fis ->
            val channel = fis.channel
            return channel.map(FileChannel.MapMode.READ_ONLY, afd.startOffset, afd.declaredLength)
        }
    }

    private fun detectWithTflite(roi: Bitmap, context: Context): DetectedBoard? {
        val interp = getInterpreter(context) ?: return null
        val scaled = Bitmap.createScaledBitmap(roi, INPUT_SIZE, INPUT_SIZE, true)
        val inputBuf = bitmapToInputBuffer(scaled)
        if (scaled != roi) scaled.recycle()

        val outShape = interp.getOutputTensor(0).shape()
        if (outShape.size != 3) {
            lastStatus = "SHAPE_ERR"
            return null
        }
        val dim1 = outShape[1]
        val dim2 = outShape[2]
        val output = Array(1) { Array(dim1) { FloatArray(dim2) } }
        interp.run(inputBuf, output)

        val candidates = mutableListOf<BoxCand>()
        val channelFirst = dim1 == (4 + NUM_CLASSES) && dim2 > dim1
        val numBoxes = if (channelFirst) dim2 else dim1

        for (i in 0 until numBoxes) {
            val cx: Float
            val cy: Float
            val wBox: Float
            val hBox: Float
            val clsScores = FloatArray(NUM_CLASSES)

            if (channelFirst) {
                cx = output[0][0][i]
                cy = output[0][1][i]
                wBox = output[0][2][i]
                hBox = output[0][3][i]
                for (c in 0 until NUM_CLASSES) clsScores[c] = output[0][4 + c][i]
            } else {
                cx = output[0][i][0]
                cy = output[0][i][1]
                wBox = output[0][i][2]
                hBox = output[0][i][3]
                for (c in 0 until NUM_CLASSES) clsScores[c] = output[0][i][4 + c]
            }

            var bestCls = 0
            var bestScore = clsScores[0]
            for (c in 1 until NUM_CLASSES) {
                if (clsScores[c] > bestScore) {
                    bestScore = clsScores[c]
                    bestCls = c
                }
            }
            if (bestScore < CONF_THR) continue

            val normScale = if (cx > 2f || cy > 2f || wBox > 2f || hBox > 2f) INPUT_SIZE.toFloat() else 1f
            val ncx = cx / normScale
            val ncy = cy / normScale
            val nw = wBox / normScale
            val nh = hBox / normScale

            candidates.add(
                BoxCand(
                    x1 = (ncx - nw / 2f).coerceIn(0f, 1f),
                    y1 = (ncy - nh / 2f).coerceIn(0f, 1f),
                    x2 = (ncx + nw / 2f).coerceIn(0f, 1f),
                    y2 = (ncy + nh / 2f).coerceIn(0f, 1f),
                    score = bestScore,
                    clsId = bestCls
                )
            )
        }

        val kept = nms(candidates, IOU_THR)
        lastStatus = "TFLITE:${kept.size}"
        if (kept.isEmpty()) return null

        var strikerPos: Vec2? = null
        val pieces = mutableListOf<Piece>()

        for (b in kept) {
            val pt = Vec2(((b.x1 + b.x2) * 0.5f), ((b.y1 + b.y2) * 0.5f))
            when (b.clsId) {
                0 -> pieces += Piece(pt, PieceColor.BLACK)
                1 -> pieces += Piece(pt, PieceColor.RED)
                2 -> if (strikerPos == null || b.score > 0.5f) strikerPos = pt
                3 -> pieces += Piece(pt, PieceColor.WHITE)
            }
        }

        val striker = strikerPos ?: Vec2(0.5f, 0.85f)
        val filtered = pieces.filter { hypot(it.pos.x - striker.x, it.pos.y - striker.y) > 0.04f }.take(19)
        if (filtered.isEmpty() && strikerPos == null) return null
        return DetectedBoard(striker = striker, pieces = filtered)
    }

    private fun bitmapToInputBuffer(bitmap: Bitmap): ByteBuffer {
        val buf = ByteBuffer.allocateDirect(1 * INPUT_SIZE * INPUT_SIZE * 3 * 4)
        buf.order(ByteOrder.nativeOrder())
        val pixels = IntArray(INPUT_SIZE * INPUT_SIZE)
        bitmap.getPixels(pixels, 0, INPUT_SIZE, 0, 0, INPUT_SIZE, INPUT_SIZE)
        for (px in pixels) {
            buf.putFloat(((px shr 16) and 0xFF) / 255f)
            buf.putFloat(((px shr 8) and 0xFF) / 255f)
            buf.putFloat((px and 0xFF) / 255f)
        }
        buf.rewind()
        return buf
    }

    private fun nms(boxes: List<BoxCand>, iouThr: Float): List<BoxCand> {
        val sorted = boxes.sortedByDescending { it.score }
        val selected = mutableListOf<BoxCand>()
        for (cand in sorted) {
            var overlap = false
            for (chosen in selected) {
                if (iou(cand, chosen) > iouThr) {
                    overlap = true
                    break
                }
            }
            if (!overlap) selected += cand
        }
        return selected
    }

    private fun iou(a: BoxCand, b: BoxCand): Float {
        val ix1 = max(a.x1, b.x1)
        val iy1 = max(a.y1, b.y1)
        val ix2 = min(a.x2, b.x2)
        val iy2 = min(a.y2, b.y2)
        val inter = max(0f, ix2 - ix1) * max(0f, iy2 - iy1)
        if (inter <= 0f) return 0f
        val areaA = max(0f, a.x2 - a.x1) * max(0f, a.y2 - a.y1)
        val areaB = max(0f, b.x2 - b.x1) * max(0f, b.y2 - b.y1)
        return inter / (areaA + areaB - inter + 1e-6f)
    }

    private fun detectWithOpenCv(roi: Bitmap): DetectedBoard? {
        val w = roi.width.toFloat()
        val h = roi.height.toFloat()
        val src = Mat()
        Utils.bitmapToMat(roi, src)
        Imgproc.cvtColor(src, src, Imgproc.COLOR_RGBA2RGB)

        val hsv = Mat()
        Imgproc.cvtColor(src, hsv, Imgproc.COLOR_RGB2HSV)
        Imgproc.GaussianBlur(hsv, hsv, Size(5.0, 5.0), 0.0)
        src.release()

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

        hsv.release()
        mStriker.release(); mBlack.release(); mWhite.release(); mRed.release()

        val striker = strikerPts.firstOrNull()?.let {
            Vec2((it.x / w).toFloat(), (it.y / h).toFloat())
        } ?: Vec2(0.5f, 0.85f)

        val pieces = mutableListOf<Piece>()
        pieces += blackPts.map { Piece(Vec2((it.x / w).toFloat(), (it.y / h).toFloat()), PieceColor.BLACK) }
        pieces += whitePts.map { Piece(Vec2((it.x / w).toFloat(), (it.y / h).toFloat()), PieceColor.WHITE) }
        pieces += redPts.map  { Piece(Vec2((it.x / w).toFloat(), (it.y / h).toFloat()), PieceColor.RED) }

        val finalPieces = pieces.filter {
            hypot(it.pos.x - striker.x, it.pos.y - striker.y) > 0.06f
        }.take(19)

        lastStatus = "CV:${finalPieces.size}"
        if (finalPieces.isEmpty() && strikerPts.isEmpty()) return null
        return DetectedBoard(striker = striker, pieces = finalPieces)
    }

    private fun findCenters(mask: Mat, minArea: Double, maxArea: Double, minCirc: Double): List<Point> {
        val contours = mutableListOf<MatOfPoint>()
        val hierarchy = Mat()
        Imgproc.findContours(mask, contours, hierarchy, Imgproc.RETR_EXTERNAL, Imgproc.CHAIN_APPROX_SIMPLE)
        hierarchy.release()
        val out = mutableListOf<Point>()
        for (c in contours) {
            val area = Imgproc.contourArea(c)
            if (area < minArea || area > maxArea) continue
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
