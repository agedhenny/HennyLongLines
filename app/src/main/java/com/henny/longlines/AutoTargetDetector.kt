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
 * Detects the actual in-game guide rather than choosing the brightest white
 * patch on screen. Candidate cue-ball centers are ranked by both their round
 * white-ball appearance and the continuous thin white guide extending away
 * from them. Then the first likely object ball on that guide is selected.
 */
object AutoTargetDetector {
    private data class Candidate(val x: Int, val y: Int, val white: Int)

    // Keep the cue-ball identity stable between frames. If it is temporarily
    // hidden during a shot/pocket animation, do not jump to a striped ball.
    private var lastCueX: Int? = null
    private var lastCueY: Int? = null

    fun findAim(pixels: IntArray, width: Int, height: Int): AimDetection? {
        if (width < 300 || height < 200 || pixels.size < width * height) return null

        fun rgb(x: Int, y: Int): Int {
            if (x !in 0 until width || y !in 0 until height) return 0
            return pixels[y * width + x]
        }
        fun channels(c: Int): IntArray {
            return intArrayOf((c shr 16) and 255, (c shr 8) and 255, c and 255)
        }
        fun isGuideWhite(c: Int): Boolean {
            val v = channels(c)
            return v[0] > 175 && v[1] > 175 && v[2] > 175 &&
                maxOf(v[0], v[1], v[2]) - minOf(v[0], v[1], v[2]) < 62
        }
        fun isObjectBallPixel(c: Int): Boolean {
            val v = channels(c)
            val r = v[0]; val g = v[1]; val b = v[2]
            val max = maxOf(r, g, b)
            val min = minOf(r, g, b)
            val saturation = max - min
            val brightColor = max > 90 && saturation > 48 &&
                !(g > r * 1.12 && b > r * 1.05)
            val darkBall = max < 72 && max - min < 48
            return brightColor || darkBall
        }

        val tableLeft = (width * 0.18f).toInt()
        val tableRight = (width * 0.82f).toInt()
        val tableTop = (height * 0.19f).toInt()
        val tableBottom = (height * 0.93f).toInt()
        val ballRadius = (width * 0.009f).toInt().coerceIn(9, 18)
        val candidates = ArrayList<Candidate>()

        // Collect compact white-ball candidates first. The table-only bounds
        // avoid HUD text, player icons, and the decorative cue stick.
        for (cy in tableTop + ballRadius..tableBottom - ballRadius step 5) {
            for (cx in tableLeft + ballRadius..tableRight - ballRadius step 5) {
                var white = 0
                var samples = 0
                for (dy in -ballRadius..ballRadius step 2) {
                    for (dx in -ballRadius..ballRadius step 2) {
                        if (dx * dx + dy * dy <= ballRadius * ballRadius) {
                            samples++
                            if (isGuideWhite(rgb(cx + dx, cy + dy))) white++
                        }
                    }
                }
                if (white >= 18) candidates.add(Candidate(cx, cy, white))
            }
        }
        if (candidates.isEmpty()) return null

        // Test the strongest white patches against every possible guide angle.
        // A genuine cue ball has a round white patch AND a long, narrow guide
        // continuing from its edge; isolated white stripes/markers do not.
        // Include more candidates so a striped ball cannot crowd out the
        // actual cue ball before guide continuity is evaluated.
        val shortlist = candidates.sortedByDescending { it.white }.take(80)
        val previousX = lastCueX
        val previousY = lastCueY
        var bestCue: Candidate? = null
        var bestAngle = 0.0
        var bestGuideScore = 0
        var bestCombined = 0

        for (candidate in shortlist) {
            var candidateAngle = 0.0
            var candidateGuide = 0
            for (degree in 0 until 360 step 2) {
                val a = Math.toRadians(degree.toDouble())
                val ux = cos(a)
                val uy = sin(a)
                var score = 0
                var continuous = 0
                var gaps = 0
                var distance = ballRadius + 5
                while (distance <= ballRadius + 165) {
                    var whiteAcross = 0
                    for (side in -2..2) {
                        val px = (candidate.x + ux * distance - uy * side).roundToInt()
                        val py = (candidate.y + uy * distance + ux * side).roundToInt()
                        if (isGuideWhite(rgb(px, py))) whiteAcross++
                    }
                    if (whiteAcross > 0) {
                        score += whiteAcross
                        continuous++
                        gaps = 0
                    } else {
                        gaps++
                        if (gaps > 3) continuous = 0
                    }
                    distance += 3
                }
                // Prefer a clearly continuous guide, not random bright details.
                val guided = score + continuous * 2
                if (guided > candidateGuide) {
                    candidateGuide = guided
                    candidateAngle = a
                }
            }
            val distanceFromPrevious = if (previousX != null && previousY != null) {
                kotlin.math.hypot(
                    (candidate.x - previousX).toDouble(),
                    (candidate.y - previousY).toDouble()
                )
            } else 0.0
            // Prefer the same physical cue ball from frame to frame, but allow
            // reacquisition anywhere on the table after a scratch/respawn.
            val continuityBonus = if (previousX != null && distanceFromPrevious < width * 0.12) {
                ((width * 0.12 - distanceFromPrevious) / width * 180).toInt()
            } else 0
            val combined = candidate.white * 2 + candidateGuide + continuityBonus
            if (candidateGuide > 24 && combined > bestCombined) {
                bestCombined = combined
                bestCue = candidate
                bestAngle = candidateAngle
                bestGuideScore = candidateGuide
            }
        }

        val cue = bestCue ?: return null
        if (bestGuideScore < 24) return null
        lastCueX = cue.x
        lastCueY = cue.y

        // Follow the detected guide and look for the first strong circular
        // colored/dark patch. This supports solids, stripes, and the 8-ball.
        val ux = cos(bestAngle)
        val uy = sin(bestAngle)
        val objectRadius = (width * 0.010f).toInt().coerceIn(10, 19)
        var targetX = -1
        var targetY = -1
        var distance = ballRadius + 22
        val maxDistance = (width * 0.36f).toInt()
        while (distance <= maxDistance) {
            val cx = (cue.x + ux * distance).roundToInt()
            val cy = (cue.y + uy * distance).roundToInt()
            if (cx in tableLeft + objectRadius..tableRight - objectRadius &&
                cy in tableTop + objectRadius..tableBottom - objectRadius) {
                var score = 0
                for (dy in -objectRadius..objectRadius step 2) {
                    for (dx in -objectRadius..objectRadius step 2) {
                        if (dx * dx + dy * dy <= objectRadius * objectRadius &&
                            isObjectBallPixel(rgb(cx + dx, cy + dy))) score++
                    }
                }
                if (score >= 18) {
                    targetX = cx
                    targetY = cy
                    break
                }
            }
            distance += 3
        }
        if (targetX < 0) return null

        return AimDetection(
            cue.x.toFloat(),
            cue.y.toFloat(),
            targetX.toFloat(),
            targetY.toFloat(),
            bestAngle.toFloat()
        )
    }
}