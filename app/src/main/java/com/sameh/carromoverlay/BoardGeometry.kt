package com.sameh.carromoverlay

import kotlin.math.atan2
import kotlin.math.hypot

data class Vec2(val x: Float, val y: Float)

enum class ShotKind {
    DIRECT,
    BANK_LEFT,
    BANK_RIGHT,
    BANK_TOP
}

data class ShotPath(
    val start: Vec2,
    val bounce: Vec2?,
    val pocket: Vec2,
    val score: Float,
    val kind: ShotKind = ShotKind.DIRECT,
    val angleDeg: Float = 0f,
    val confidencePct: Int = 0,
    val pocketName: String = "",
    val typeLabel: String = ""
)

object BoardGeometry {
    // إحداثيات نسبية (0..1) للجيوب داخل حدود الرقعة
    val pockets = listOf(
        Vec2(0.06f, 0.06f), Vec2(0.50f, 0.05f), Vec2(0.94f, 0.06f),
        Vec2(0.06f, 0.94f), Vec2(0.50f, 0.95f), Vec2(0.94f, 0.94f)
    )

    private fun ghostBall(piece: Vec2, pocket: Vec2, radius: Float = 0.045f): Vec2 {
        val dx = pocket.x - piece.x
        val dy = pocket.y - piece.y
        val len = hypot(dx, dy).coerceAtLeast(1e-5f)
        return Vec2(
            (piece.x - (dx / len) * radius).coerceIn(0.03f, 0.97f),
            (piece.y - (dy / len) * radius).coerceIn(0.03f, 0.97f)
        )
    }

    private fun reflectPoint(pt: Vec2, kind: ShotKind): Vec2 = when (kind) {
        ShotKind.BANK_LEFT -> Vec2(-pt.x, pt.y)
        ShotKind.BANK_RIGHT -> Vec2(2f - pt.x, pt.y)
        ShotKind.BANK_TOP -> Vec2(pt.x, -pt.y)
        ShotKind.DIRECT -> pt
    }

    private fun wallImpact(start: Vec2, virtualTarget: Vec2, kind: ShotKind): Vec2 {
        val wallX = when (kind) {
            ShotKind.BANK_LEFT -> 0.02f
            ShotKind.BANK_RIGHT -> 0.98f
            else -> return Vec2(
                ((start.x + virtualTarget.x) * 0.5f).coerceIn(0.02f, 0.98f),
                0.02f
            )
        }
        val dx = virtualTarget.x - start.x
        val t = if (kotlin.math.abs(dx) < 1e-5f) 0.5f else ((wallX - start.x) / dx).coerceIn(0.05f, 0.95f)
        val y = (start.y + (virtualTarget.y - start.y) * t).coerceIn(0.05f, 0.95f)
        return Vec2(wallX, y)
    }

    private fun pocketName(p: Vec2): String {
        val top = p.y < 0.5f
        val left = p.x < 0.33f
        val right = p.x > 0.67f
        return when {
            top && left -> "العلوي الأيسر"
            top && right -> "العلوي الأيمن"
            top -> "العلوي الأوسط"
            !top && left -> "السفلي الأيسر"
            !top && right -> "السفلي الأيمن"
            else -> "السفلي الأوسط"
        }
    }

    private fun calcAngle(from: Vec2, to: Vec2): Float {
        val dx = to.x - from.x
        val dy = to.y - from.y
        return Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
    }

    private fun calcConf(striker: Vec2, bounce: Vec2, pocket: Vec2): Int {
        val d1 = hypot(bounce.x - striker.x, bounce.y - striker.y)
        val d2 = hypot(pocket.x - bounce.x, pocket.y - bounce.y)
        val total = d1 + d2
        return (100f / (1f + total * 0.9f)).toInt().coerceIn(45, 97)
    }

    fun computeShots(striker: Vec2, targets: List<Vec2>, maxResults: Int = 4): List<ShotPath> {
        val results = mutableListOf<ShotPath>()
        for (piece in targets) {
            for (pocket in pockets) {
                val ghost = ghostBall(piece, pocket)
                // 1) تسديد مباشر
                val directDist = hypot(ghost.x - striker.x, ghost.y - striker.y)
                results += ShotPath(
                    start = striker,
                    bounce = ghost,
                    pocket = pocket,
                    score = 1.15f / (directDist + 0.12f),
                    kind = ShotKind.DIRECT,
                    angleDeg = calcAngle(striker, ghost),
                    confidencePct = calcConf(striker, ghost, pocket),
                    pocketName = pocketName(pocket),
                    typeLabel = "مباشر"
                )
                // 2) ارتداد عن الجدران (1-Bank)
                for (bank in listOf(ShotKind.BANK_LEFT, ShotKind.BANK_RIGHT, ShotKind.BANK_TOP)) {
                    val mirroredGhost = reflectPoint(ghost, bank)
                    val bankDist = hypot(mirroredGhost.x - striker.x, mirroredGhost.y - striker.y)
                    val cushionPt = wallImpact(striker, mirroredGhost, bank)
                    results += ShotPath(
                        start = striker,
                        bounce = cushionPt,
                        pocket = pocket,
                        score = 0.72f / (bankDist + 0.25f),
                        kind = bank,
                        angleDeg = calcAngle(striker, cushionPt),
                        confidencePct = calcConf(striker, cushionPt, pocket),
                        pocketName = pocketName(pocket),
                        typeLabel = "عكس القطعة"
                    )
                }
            }
        }
        return results.sortedByDescending { it.score }.take(maxResults)
    }
}
