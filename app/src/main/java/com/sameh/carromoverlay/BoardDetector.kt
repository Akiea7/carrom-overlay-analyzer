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

    // ===== عتبات HSV موسعة جداً لتطابق لعبة يلا لودو =====
    
    // المضرب الأخضر: نطاق واسع (40-175 درجة) مع تشبع متوسط
    private const val STRIKER_HUE_MIN = 40f
    private const val STRIKER_HUE_MAX = 175f
    private const val STRIKER_SAT_MIN = 0.30f  // أقل من السابق
    private const val STRIKER_VAL_MIN = 0.30f  // أقل من السابق

    // القطع السوداء: سطوع منخفض (أقل من 0.40 بدلاً من 0.20)
    private const val BLACK_VAL_MAX = 0.40f
    private const val BLACK_SAT_MAX = 0.50f  // لتجنب الخطوط اللامعة

    // القطع البيضاء: سطوع عالٍ مع تشبع منخفض
    private const val WHITE_VAL_MIN = 0.65f  // أقل من 0.72
    private const val WHITE_SAT_MAX = 0.35f  // أعلى من 0.28

    // الملكة الحمراء: نطاق واسع
    private const val RED_HUE_MIN_1 = 0f
    private const val RED_HUE_MAX_1 = 20f
    private const val RED_HUE_MIN_2 = 340f
    private const val RED_HUE_MAX_2 = 360f
    private const val RED_SAT_MIN = 0.45f  // أقل من 0.55
    private const val RED_VAL_MIN = 0.30f  // أقل من 0.35

    fun detect(frame: Bitmap, boardRect: android.graphics.RectF): DetectedBoard? {
        val left = (frame.width * boardRect.left).toInt().coerceIn(0, frame.width - 1)
        val top = (frame.height * boardRect.top).toInt().coerceIn(0, frame.height - 1)
        val right = (frame.width * boardRect.right).toInt().coerceIn(left + 1, frame.width)
        val bottom = (frame.height * boardRect.bottom).toInt().coerceIn(top + 1, frame.height)
        val w = right - left
        val h = bottom - top
        if (w < 40 || h < 40) return null

        val step = 3  // أصغر من 4 لدقة أعلى
        val hsv = FloatArray(3)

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

                val nx = (x - left).toFloat() / w
                val ny = (y - top).toFloat() / h

                when {
                    // المضرب الأخضر
                    hue in STRIKER_HUE_MIN..STRIKER_HUE_MAX &&
                        sat > STRIKER_SAT_MIN && val_ > STRIKER_VAL_MIN ->
                        strikerPts += Vec2(nx, ny)

                    // الملكة الحمراء (فحص قبل الأسود والأبيض لأنها مميزة)
                    (hue in RED_HUE_MIN_1..RED_HUE_MAX_1 || hue in RED_HUE_MIN_2..RED_HUE_MAX_2) &&
                        sat > RED_SAT_MIN && val_ > RED_VAL_MIN ->
                        redPts += Vec2(nx, ny)

                    // القطع السوداء
                    val_ < BLACK_VAL_MAX && sat < BLACK_SAT_MAX ->
                        blackPts += Vec2(nx, ny)

                    // القطع البيضاء
                    val_ > WHITE_VAL_MIN && sat < WHITE_SAT_MAX ->
                        whitePts += Vec2(nx, ny)
                }
                x += step
            }
            y += step
        }

        // تجميع النقاط المتقاربة
        fun cluster(pts: List<Vec2>, minDist: Float): List<Vec2> {
            val out = mutableListOf<Vec2>()
            val sums = mutableListOf<FloatArray>()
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
            return out.filterIndexed { i, _ -> sums[i][2] >= 2f }  // تقليل من 3 إلى 2
        }

        val strikerCluster = cluster(strikerPts, 0.06f)  // أكبر من 0.05
        val blackCluster = cluster(blackPts, 0.045f)
        val whiteCluster = cluster(whitePts, 0.045f)
        val redCluster = cluster(redPts, 0.045f)

        // المضرب = أكبر تجمع أخضر
        val striker = strikerCluster.firstOrNull() ?: Vec2(0.5f, 0.85f)

        val pieces = mutableListOf<Piece>()
        pieces += blackCluster.map { Piece(it, PieceColor.BLACK) }
        pieces += whiteCluster.map { Piece(it, PieceColor.WHITE) }
        pieces += redCluster.map { Piece(it, PieceColor.RED) }

        // إزالة القطع التي تتطابق مع المضرب
        val finalPieces = pieces.filter {
            kotlin.math.hypot(it.pos.x - striker.x, it.pos.y - striker.y) > 0.06f
        }.take(19)

        if (finalPieces.isEmpty() && strikerCluster.isEmpty()) return null

        return DetectedBoard(striker = striker, pieces = finalPieces)
    }
}
