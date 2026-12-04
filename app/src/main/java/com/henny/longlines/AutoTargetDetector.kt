package com.henny.longlines

import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.roundToInt

data class AimDetection(
    val cueX: Float,
    val cueY: Float,
    val targetX: Float,
    val targetY: Float,
    val angleRadians: Float
)

/**
 * First experimental guide tracker. It finds the cue ball, estimates the
 * game's thin white guide direction, and locates the first likely object ball
 * along that guide. All analysis stays on-device.
 */
object AutoTargetDetector {
    fun findAim(pixels: IntArray, width: Int, height: Int): AimDetection? {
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
            val max = maxOf(r, g, b)
            val min = minOf(r, g, b)
            // Ball colors are saturated or strongly warm; reject the cyan cloth.
            return max > 85 && max - min > 38 &&
                !(g > r * 1.12 && b > r * 1.05)
        }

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

        val ux = cos(bestAngle)
        val uy = sin(bestAngle)
        val ballRadius = (width * 0.010f).toInt().coerceIn(10, 19)
        var targetX = -1
        var targetY = -1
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
            val insideTable = cx in (width * 0.19f).toInt()..(width * 0.81f).toInt() &&
                cy in (height * 0.20f).toInt()..(height * 0.91f).toInt()
            if (insideTable && score > bestBallScore) {
                bestBallScore = score
                targetX = cx
                targetY = cy
            }
            distance += 4
        }
        if (bestBallScore < 22 || targetX < 0) return null

        return AimDetection(
            cueX.toFloat(), cueY.toFloat(),
            targetX.toFloat(), targetY.toFloat(),
            bestAngle.toFloat()
        )
    }
}