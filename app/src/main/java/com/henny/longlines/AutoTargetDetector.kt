package com.henny.longlines

import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

data class AimDetection(
    val cueX: Float,
    val cueY: Float,
    val targetX: Float,
    val targetY: Float,
    val angleRadians: Float
)

/**
 * Screen-space detector for the 8 Ball Pool aiming guide.
 *
 * It first finds compact white-ball candidates, then scores the thin white
 * guide leaving each candidate. Only after the guide direction is established
 * does it search forward for the first ball-shaped object. No HUD coordinates
 * or fixed cue-ball position are assumed.
 */
object AutoTargetDetector {
    private data class Candidate(val x: Int, val y: Int, val whiteScore: Int)

    private var lastCueX = Float.NaN
    private var lastCueY = Float.NaN
    private var lastAngle = Float.NaN

    fun findAim(pixels: IntArray, width: Int, height: Int): AimDetection? {
        if (width < 300 || height < 200 || pixels.size < width * height) return null

        fun color(x: Int, y: Int): Int {
            if (x !in 0 until width || y !in 0 until height) return 0
            return pixels[y * width + x]
        }

        fun red(c: Int) = (c ushr 16) and 255
        fun green(c: Int) = (c ushr 8) and 255
        fun blue(c: Int) = c and 255

        fun isWhite(c: Int): Boolean {
            val r = red(c); val g = green(c); val b = blue(c)
            return r > 178 && g > 178 && b > 178 &&
                maxOf(r, g, b) - minOf(r, g, b) < 58
        }

        // Ball-sized search region. Ratios are intentionally broad enough for
        // different phone aspect ratios and table zoom levels.
        val left = (width * 0.12f).toInt()
        val right = (width * 0.88f).toInt()
        val top = (height * 0.12f).toInt()
        val bottom = (height * 0.94f).toInt()
        val radius = (width * 0.010f).toInt().coerceIn(8, 19)
        val candidates = ArrayList<Candidate>(160)

        // A compact white disk is a much stronger cue-ball clue than a single
        // bright pixel. Sampling a disk also tolerates antialiasing.
        val diskOffsets = ArrayList<Pair<Int, Int>>()
        for (dy in -radius..radius step 2) {
            for (dx in -radius..radius step 2) {
                if (dx * dx + dy * dy <= radius * radius) diskOffsets.add(dx to dy)
            }
        }
        val minWhite = (diskOffsets.size * 0.43f).toInt().coerceAtLeast(14)

        for (cy in top + radius..bottom - radius step 4) {
            for (cx in left + radius..right - radius step 4) {
                var count = 0
                for ((dx, dy) in diskOffsets) {
                    if (isWhite(color(cx + dx, cy + dy))) count++
                }
                if (count >= minWhite) candidates.add(Candidate(cx, cy, count))
            }
        }
        if (candidates.isEmpty()) return null

        // Limit expensive guide checks to plausible white disks. Previous cue
        // location is used only as a tie-breaker, never as a fixed coordinate.
        val shortlist = candidates.sortedByDescending { it.whiteScore }.take(100)
        val previousX = lastCueX
        val previousY = lastCueY
        val coarseAngles = (0 until 360 step 5).map { Math.toRadians(it.toDouble()) }
        var best: Candidate? = null
        var bestAngle = 0.0
        var bestScore = Int.MIN_VALUE

        for (candidate in shortlist) {
            var candidateAngle = 0.0
            var candidateGuide = 0
            for (angle in coarseAngles) {
                val ux = cos(angle)
                val uy = sin(angle)
                var hits = 0
                var run = 0
                var longestRun = 0
                var gaps = 0
                var distance = radius + 4
                while (distance <= radius + 180) {
                    var across = 0
                    for (side in -1..1) {
                        val px = (candidate.x + ux * distance - uy * side).roundToInt()
                        val py = (candidate.y + uy * distance + ux * side).roundToInt()
                        if (isWhite(color(px, py))) across++
                    }
                    if (across > 0) {
                        hits += across
                        run++
                        longestRun = maxOf(longestRun, run)
                        gaps = 0
                    } else {
                        gaps++
                        if (gaps > 2) run = 0
                    }
                    distance += 3
                }
                val score = hits + longestRun * 3
                if (score > candidateGuide) {
                    candidateGuide = score
                    candidateAngle = angle
                }
            }

            // Refine the best direction to one-degree precision.
            var refinedAngle = candidateAngle
            var refinedScore = candidateGuide
            for (offset in -4..4) {
                val angle = candidateAngle + Math.toRadians(offset.toDouble())
                val ux = cos(angle); val uy = sin(angle)
                var hits = 0
                var run = 0
                var longestRun = 0
                var gaps = 0
                var distance = radius + 4
                while (distance <= radius + 180) {
                    var across = 0
                    for (side in -1..1) {
                        val px = (candidate.x + ux * distance - uy * side).roundToInt()
                        val py = (candidate.y + uy * distance + ux * side).roundToInt()
                        if (isWhite(color(px, py))) across++
                    }
                    if (across > 0) {
                        hits += across; run++; longestRun = maxOf(longestRun, run); gaps = 0
                    } else {
                        gaps++; if (gaps > 2) run = 0
                    }
                    distance += 3
                }
                val score = hits + longestRun * 3
                if (score > refinedScore) {
                    refinedScore = score
                    refinedAngle = angle
                }
            }

            val continuity = if (!previousX.isNaN() && !previousY.isNaN()) {
                val d = hypot(candidate.x - previousX, candidate.y - previousY)
                if (d < width * 0.16f) ((width * 0.16f - d) / width * 90f).toInt() else 0
            } else 0
            val combined = candidate.whiteScore + refinedScore + continuity
            if (refinedScore >= 22 && combined > bestScore) {
                bestScore = combined
                best = candidate
                bestAngle = refinedAngle
            }
        }

        val cueCandidate = best ?: return null
        // Refine cue-ball center at full-pixel resolution rather than using
        // the coarse 4-pixel scan coordinate.
        var cueX = cueCandidate.x
        var cueY = cueCandidate.y
        var cueCenterScore = -1
        for (oy in -4..4) for (ox in -4..4) {
            var score = 0
            for ((dx, dy) in diskOffsets) {
                if (isWhite(color(cueCandidate.x + ox + dx, cueCandidate.y + oy + dy))) score++
            }
            if (score > cueCenterScore) {
                cueCenterScore = score
                cueX = cueCandidate.x + ox
                cueY = cueCandidate.y + oy
            }
        }
        val cue = Candidate(cueX, cueY, cueCenterScore)
        lastCueX = cue.x.toFloat()
        lastCueY = cue.y.toFloat()
        lastAngle = bestAngle.toFloat()

        val ux = cos(bestAngle)
        val uy = sin(bestAngle)
        val ballRadius = (width * 0.011f).toInt().coerceIn(9, 21)

        fun isBallInterior(c: Int): Boolean {
            val r = red(c); val g = green(c); val b = blue(c)
            val hi = maxOf(r, g, b)
            val lo = minOf(r, g, b)
            val saturation = hi - lo
            val colored = hi > 82 && saturation > 42
            val blackEightBall = hi < 82 && hi - lo < 55
            return colored || blackEightBall
        }

        // Look for the first compact ball-shaped region along the detected
        // guide. A local disk score rejects isolated felt texture and pixels.
        var targetX = -1
        var targetY = -1
        var targetScore = 0
        var distance = radius + ballRadius + 7
        val maxDistance = (width * 0.55f).toInt()
        while (distance <= maxDistance) {
            val cx = (cue.x + ux * distance).roundToInt()
            val cy = (cue.y + uy * distance).roundToInt()
            if (cx in left + ballRadius..right - ballRadius &&
                cy in top + ballRadius..bottom - ballRadius) {
                var inside = 0
                var samples = 0
                var ring = 0
                var ringSamples = 0
                for (dy in -ballRadius..ballRadius step 2) {
                    for (dx in -ballRadius..ballRadius step 2) {
                        val d2 = dx * dx + dy * dy
                        if (d2 <= ballRadius * ballRadius) {
                            samples++
                            if (isBallInterior(color(cx + dx, cy + dy))) inside++
                        } else if (d2 <= (ballRadius + 3) * (ballRadius + 3)) {
                            ringSamples++
                            if (isWhite(color(cx + dx, cy + dy))) ring++
                        }
                    }
                }
                val coverage = if (samples > 0) inside.toFloat() / samples else 0f
                // The first version stopped at the first guide sample inside
                // the ball (usually its rim). Refine in two dimensions to find
                // the point with the greatest ball-interior coverage.
                if (coverage > 0.34f) {
                    var bestCenterX = cx
                    var bestCenterY = cy
                    var bestCenterScore = -1
                    for (oy in -ballRadius..ballRadius step 2) {
                        for (ox in -ballRadius..ballRadius step 2) {
                            var centerScore = 0
                            for (dy in -ballRadius..ballRadius step 2) {
                                for (dx in -ballRadius..ballRadius step 2) {
                                    if (dx * dx + dy * dy <= ballRadius * ballRadius &&
                                        isBallInterior(color(cx + ox + dx, cy + oy + dy))) centerScore++
                                }
                            }
                            if (centerScore > bestCenterScore) {
                                bestCenterScore = centerScore
                                bestCenterX = cx + ox
                                bestCenterY = cy + oy
                            }
                        }
                    }
                    targetScore = bestCenterScore
                    targetX = bestCenterX
                    targetY = bestCenterY
                    break
                }
            }
            distance += 2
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
