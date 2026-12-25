package com.sameh.carromoverlay

data class Vec2(val x: Float, val y: Float)

data class ShotPath(
    val start: Vec2,
    val bounce: Vec2?,
    val pocket: Vec2,
    val score: Float
)

object BoardGeometry {
    // إحداثيات نسبية (0..1) للجيوب الستة في رقعة مربعة
    val pockets = listOf(
        Vec2(0.06f, 0.06f), Vec2(0.50f, 0.05f), Vec2(0.94f, 0.06f),
        Vec2(0.06f, 0.94f), Vec2(0.50f, 0.95f), Vec2(0.94f, 0.94f)
    )

    fun computeDirectShots(striker: Vec2, targets: List<Vec2>): List<ShotPath> {
        val results = mutableListOf<ShotPath>()
        for (piece in targets) {
            for (pocket in pockets) {
                val dx = pocket.x - piece.x
                val dy = pocket.y - piece.y
                val len = kotlin.math.hypot(dx, dy).coerceAtLeast(1e-5f)
                // نقطة التصادم الخلفية للقطعة
                val ghost = Vec2(piece.x - (dx / len) * 0.045f, piece.y - (dy / len) * 0.045f)
                val dist = kotlin.math.hypot(ghost.x - striker.x, ghost.y - striker.y)
                results += ShotPath(start = striker, bounce = ghost, pocket = pocket, score = 1f / (dist + 0.1f))
            }
        }
        return results.sortedByDescending { it.score }.take(3)
    }
}
