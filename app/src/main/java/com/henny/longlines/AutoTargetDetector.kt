package com.henny.longlines

import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.roundToInt

/**
 * Lightweight first-pass detector for the 8 Ball Pool table.
 * Finds the bright cue ball, follows the thin neutral-white aiming guide,
 * then searches forward along that ray for the first compact non-cloth ball.
 */
object AutoTargetDetector {
    fun findTarget(pixels: IntArray, width: Int, height: Int): Pair<Float, Float>? {
        if (width < 300 || height < 200 || pixels.size < width * height) return null

        fun rgb(x: Int, y: Int): Int {
            if (x !in 0 until width || y !in 0 until height) return 0
            return pixels[y * width + x]
        }
        fun isNeutralWhite(c: Int): Boolean {
            val r = (c shr 16) and 255
            val g = (c shr 8) and 255
            val b = c and 255
            return r > 185 && g > 185 && b > 185 &&
                maxOf(r, g, b) - minOf(r, g, b) < 58
        }
        fun isBallColor(c: Int): Boolean {
            val r = (c shr 16) and 255
            val g = (c shr 8) and 255
            val b = c and 255
            // Reject the cyan/blue cloth; retain saturated object-ball colors
            // and the warm/red/yellow portions of striped balls.
            return r > b * 1.18 && (r > 95 || g > 120)
        }

        // Search the central playfield for a compact, bright cue-ball patch.
        var cueX = -1
        var cueY = -1
        var bestCue = 0
        val xStart = (width * 0.12f).toInt()
        val xEnd = (width * 0.88f).toInt()
        val yStart = (height * 0.14f).toInt()
        val yEnd = (height * 0.94f).toInt()
        val radius = (width * 0.009f).toInt().coerceIn(9, 18)
        for (cy in yStart..yEnd step 4) {
            for (cx in xStart..xEnd step 4) {
                var count = 0
                for (dy in -radius..radius step 2) {
                    for (dx in -radius..radius step 2) {
                        if (dx * dx + dy * dy <= radius * radius &&
                            isNeutralWhite(rgb(cx + dx, cy + dy))) count++
                    }
                }
                if (count > bestCue) {
                    bestCue = count
                    cueX = cx
                    cueY = cy
                }
            }
        }
        if (cueX < 0 || bestCue < 18) return null

        // The in-game guide is a thin white ray extending from the cue ball.
        var bestAngle = 0.0
        var bestGuideScore = 0
        for (degree in 0 until 360) {
            val a = Math.toRadians(degree.toDouble())
            val ux = cos(a)
            val uy = sin(a)
            var score = 0
            var distance = radius + 9
            while (distance <= radius + 155) {
                for (side in -2..2) {
                    val px = (cueX + ux * distance - uy * side).roundToInt()
                    val py = (cueY + uy * distance + ux * side).roundToInt()
                    if (isNeutralWhite(rgb(px, py))) score++
                }
                distance += 3
            }
            if (score > bestGuideScore) {
                bestGuideScore = score
                bestAngle = a
            }
        }
        if (bestGuideScore < 12) return null

        // Walk beyond the guide marker and find the strongest compact colored
        // ball patch. Small ring/reticle graphics score much lower than a ball.
        val ux = cos(bestAngle)
        val uy = sin(bestAngle)
        val ballRadius = (width * 0.010f).toInt().coerceIn(10, 19)
        var target: Pair<Float, Float>? = null
        var bestBallScore = 0
        var distance = radius + 35
        val maxDistance = (width * 0.34f).toInt()
        while (distance <= maxDistance) {
            val cx = (cueX + ux * distance).roundToInt()
            val cy = (cueY + uy * distance).roundToInt()
            var score = 0
            for (dy in -ballRadius..ballRadius step 2) {
                for (dx in -ballRadius..ballRadius step 2) {
                    if (dx * dx + dy * dy <= ballRadius * ballRadius &&
                        isBallColor(rgb(cx + dx, cy + dy))) score++
                }
            }
            val insideCloth = cx in (width * 0.19f).toInt()..(width * 0.81f).toInt() &&\n                cy in (height * 0.20f).toInt()..(height * 0.91f).toInt()\n            if (insideCloth && score > bestBallScore) {
                bestBallScore = score
                target = Pair(cx.toFloat(), cy.toFloat())
            }
            distance += 4
        }
        return if (bestBallScore >= 22) target else null
    }
}
