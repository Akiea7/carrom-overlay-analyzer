package com.sameh.carromoverlay

import android.graphics.Bitmap
import android.graphics.Color

enum class PieceColor { BLACK, WHITE, RED }

data class Piece(val pos: Vec2, val color: PieceColor)

data class DetectedBoard(
    val striker: Vec2,
    val pieces: List<Piece>
) {
    // واجهة متوافقة مع الكود القديم (لرسم القطع فقط كنقاط)
    val piecePoints: List<Vec2> get() = pieces.map { it.pos }
}

object BoardDetector {

    // عتبات HSV قابلة للضبط لاحقاً حسب اللعبة
    private const val STRIKER_HUE_MIN = 75f   // أخضر
    private const val STRIKER_HUE_MAX = 170f
    private const val STRIKER_SAT_MIN = 0.45f
    private const val STRIKER_VAL_MIN = 0.35f

    private const val BLACK_VAL_MAX = 0.20f
    private const val WHITE_VAL_MIN = 0.72f
    private const val WHITE_SAT_MAX = 0.28f
    private const val RED_SAT_MIN = 0.55f
    private const val RED_VAL_MIN = 0.35f

    fun detect(frame: Bitmap, boardRect: android.graphics.RectF): DetectedBoard? {
        val left = (frame.width * boardRect.left).toInt().coerceIn(0, frame.width - 1)
        val top = (frame.height * boardRect.top).toInt().coerceIn(0, frame.height - 1)
        val right = (frame.width * boardRect.right).toInt().coerceIn(left + 1, frame.width)
        val bottom = (frame.height * boardRect.bottom).toInt().coerceIn(top + 1, frame.height)
        val w = right - left
        val h = bottom - top
        if (w < 40 || h < 40) return null

        val step = 4 // خطوة أدق من 6
        val hsv = FloatArray(3)

        // ثلاث مجموعات: المضرب الأخضر، القطع السوداء، القطع البيضاء/الحمراء
        val strikerPts = mutableListOf<Vec2>()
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

                // إحداثيات نسبية داخل الرقعة
                val nx = (x - left).toFloat() / w
                val ny = (y - top).toFloat() / h

                when {
                    // المضرب: أخضر مشبع
                    hue in STRIKER_HUE_MIN..STRIKER_HUE_MAX &&
                        sat > STRIKER_SAT_MIN && val_ > STRIKER_VAL_MIN ->
                        strikerPts += Vec2(nx, ny)

                    // قطع سوداء: سطوع منخفض جداً
                    val_ < BLACK_VAL_MAX ->
                        blackPts += Vec2(nx, ny)

                    // ملكة حمراء
                    (hue < 15f || hue > 345f) &&
                        sat > RED_SAT_MIN && val_ > RED_VAL_MIN ->
                        redPts += Vec2(nx, ny)

                    // قطع بيضاء/عاجية
                    val_ > WHITE_VAL_MIN && sat < WHITE_SAT_MAX ->
                        whitePts += Vec2(nx, ny)
                }
                x += step
            }
            y += step
        }

        // تجميع النقاط المتقاربة إلى مركز قطعة واحدة
        fun cluster(pts: List<Vec2>, minDist: Float): List<Vec2> {
            val out = mutableListOf<Vec2>()
            val sums = mutableListOf<FloatArray>() // x,y,count
            for (pt in pts) {
                var idx = -1
                for (i in out.indices) {
                    if (kotlin.math.hypot(out[i].x - pt.x, out[i].y - pt.y) < minDist) {
                        idx = i; break
                    }
                }
                if (idx == -1) {
                    out += pt
                    sums.add(floatArrayOf(pt.x, pt.y, 1f))
                } else {
                    sums[idx][0] += pt.x
                    sums[idx][1] += pt.y
                    sums[idx][2] += 1f
                    out[idx] = Vec2(sums[idx][0] / sums[idx][2], sums[idx][1] / sums[idx][2])
                }
            }
            // تجاهل المجموعات الصغيرة (ضوضاء)
            return out.filterIndexed { i, _ -> sums[i][2] >= 3f }
        }

        val strikerCluster = cluster(strikerPts, 0.05f)
        val blackCluster = cluster(blackPts, 0.04f)
        val whiteCluster = cluster(whitePts, 0.04f)
        val redCluster = cluster(redPts, 0.04f)

        // المضرب = أكبر تجمع أخضر (أو افتراضي أسفل الرقعة)
        val striker = strikerCluster.firstOrNull() ?: Vec2(0.5f, 0.85f)

        val pieces = mutableListOf<Piece>()
        pieces += blackCluster.map { Piece(it, PieceColor.BLACK) }
        pieces += whiteCluster.map { Piece(it, PieceColor.WHITE) }
        pieces += redCluster.map { Piece(it, PieceColor.RED) }

        // إزالة القطع التي تتطابق مع موقع المضرب (المضرب أخضر لكن قد يخطئ)
        val finalPieces = pieces.filter {
            kotlin.math.hypot(it.pos.x - striker.x, it.pos.y - striker.y) > 0.06f
        }.take(19) // أقصى عدد قطع في الكاروم

        if (finalPieces.isEmpty() && strikerCluster.isEmpty()) return null

        return DetectedBoard(striker = striker, pieces = finalPieces)
    }
}
