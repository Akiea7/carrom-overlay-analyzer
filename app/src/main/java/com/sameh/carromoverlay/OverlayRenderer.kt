package com.sameh.carromoverlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF
import android.view.View

class OverlayRenderer(context: Context) : View(context) {

    var boardRect = RectF(0.05f, 0.22f, 0.95f, 0.78f)
    var strikerPos = Vec2(0.5f, 0.82f)
    var detectedPieces: List<Piece> = emptyList()
    var shots: List<ShotPath> = emptyList()
    var showGuides: Boolean = true

    // ===== كل الـ Paints هنا (على مستوى الكلاس) — لا تنقلها داخل onDraw =====
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(190, 0, 229, 255); style = Paint.Style.STROKE; strokeWidth = 4f
    }
    private val baselinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(140, 148, 163, 184); style = Paint.Style.STROKE; strokeWidth = 2.5f
    }
    private val pocketPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(160, 255, 255, 255); style = Paint.Style.STROKE; strokeWidth = 3f
    }
    private val directPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(235, 255, 215, 64); style = Paint.Style.STROKE; strokeWidth = 5f
    }
    private val bankPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(220, 56, 189, 248); style = Paint.Style.STROKE
        strokeWidth = 4f; pathEffect = DashPathEffect(floatArrayOf(18f, 12f), 0f)
    }
    private val ghostPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(220, 251, 113, 133); style = Paint.Style.STROKE; strokeWidth = 3.5f
    }

    // ألوان القطع الجديدة (كما طلبت في المرحلة 1)
    private val blackPiecePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(230, 168, 85, 247); style = Paint.Style.STROKE; strokeWidth = 3f
    }
    private val whitePiecePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(230, 255, 255, 255); style = Paint.Style.STROKE; strokeWidth = 3f
    }
    private val redPiecePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(230, 250, 80, 80); style = Paint.Style.STROKE; strokeWidth = 3f
    }
    private val strikerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(255, 0, 255, 120); style = Paint.Style.STROKE; strokeWidth = 5f
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (!showGuides) return

        val left = width * boardRect.left
        val top = height * boardRect.top
        val right = width * boardRect.right
        val bottom = height * boardRect.bottom
        val bw = right - left
        val bh = bottom - top

        // إطار الرقعة وخط المضرب
        canvas.drawRect(left, top, right, bottom, borderPaint)
        val baseY = top + strikerPos.y * bh
        canvas.drawLine(left + bw * 0.16f, baseY, right - bw * 0.16f, baseY, baselinePaint)

        // الجيوب الستة
        for (p in BoardGeometry.pockets) {
            canvas.drawCircle(left + p.x * bw, top + p.y * bh, 18f, pocketPaint)
        }

        // القطع المكتشفة — ملونة حسب النوع
        for (piece in detectedPieces) {
            val px = left + piece.pos.x * bw
            val py = top + piece.pos.y * bh   // ملاحظة: bh وليس bw (إصلاح خطأ المحور Y)
            val paint = when (piece.color) {
                PieceColor.BLACK -> blackPiecePaint
                PieceColor.WHITE -> whitePiecePaint
                PieceColor.RED -> redPiecePaint
            }
            canvas.drawCircle(px, py, 14f, paint)
        }

        // المضرب المكتشف — دائرة خضراء سميكة
        canvas.drawCircle(left + strikerPos.x * bw, top + strikerPos.y * bh, 20f, strikerPaint)

        // المسارات (مباشر متصل / ارتداد منقّط)
        for (shot in shots) {
            val sx = left + shot.start.x * bw
            val sy = top + shot.start.y * bh
            val px = left + shot.pocket.x * bw
            val py = top + shot.pocket.y * bh
            if (shot.kind == ShotKind.DIRECT) {
                canvas.drawLine(sx, sy, px, py, directPaint)
                shot.bounce?.let { b ->
                    canvas.drawCircle(left + b.x * bw, top + b.y * bh, 16f, ghostPaint)
                }
            } else {
                shot.bounce?.let { b ->
                    val bx = left + b.x * bw
                    val by = top + b.y * bh
                    canvas.drawLine(sx, sy, bx, by, bankPaint)
                    canvas.drawLine(bx, by, px, py, bankPaint)
                    canvas.drawCircle(bx, by, 14f, ghostPaint)
                }
            }
        }
    }
}
