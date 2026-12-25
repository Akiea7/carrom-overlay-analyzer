package com.sameh.carromoverlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View

class OverlayRenderer(context: Context) : View(context) {
    var boardRect = android.graphics.RectF(0.05f, 0.22f, 0.95f, 0.78f)
    var shots: List<ShotPath> = emptyList()
    var showGuides: Boolean = true

    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(180, 0, 229, 255)
        style = Paint.Style.STROKE
        strokeWidth = 4f
    }

    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(220, 255, 215, 64)
        style = Paint.Style.STROKE
        strokeWidth = 5f
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (!showGuides) return

        val left = width * boardRect.left
        val top = height * boardRect.top
        val right = width * boardRect.right
        val bottom = height * boardRect.bottom
        canvas.drawRect(left, top, right, bottom, borderPaint)

        for (shot in shots) {
            val sx = left + shot.start.x * (right - left)
            val sy = top + shot.start.y * (bottom - top)
            val px = left + shot.pocket.x * (right - left)
            val py = top + shot.pocket.y * (bottom - top)
            canvas.drawLine(sx, sy, px, py, linePaint)

            shot.bounce?.let { b ->
                val bx = left + b.x * (right - left)
                val by = top + b.y * (bottom - top)
                canvas.drawCircle(bx, by, 14f, borderPaint)
            }
        }
    }
}
