package com.henny.longlines

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

class AimLineView(context: Context) : View(context) {
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.YELLOW
        strokeWidth = 5f
        style = Paint.Style.STROKE
    }
    private val knobPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(220, 255, 190, 0)
        style = Paint.Style.FILL
    }
    private var anchorX = 0f
    private var anchorY = 0f
    private var angle = -0.7f
    private var length = 650f
    private var autoBaseLength = 0f
    private var manualExtension = 0f
    private var manualAngleOverride = false
    private var initialized = false

    fun turn(degrees: Float) {
        angle += Math.toRadians(degrees.toDouble()).toFloat()
        manualAngleOverride = true
        invalidate()
    }

    fun changeLength(amount: Float) {
        if (autoBaseLength > 0f) {
            manualExtension = (manualExtension + amount).coerceIn(-900f, 1800f)
            length = (autoBaseLength + manualExtension).coerceIn(100f, 1800f)
        } else {
            length = (length + amount).coerceIn(100f, 1800f)
        }
        invalidate()
    }

    fun setAnchor(x: Float, y: Float) {
        anchorX = x
        anchorY = y
        initialized = true
        invalidate()
    }

    /**
     * Mirrors the game's cue-to-target guide. The detected cue ball is the
     * overlay origin; the object ball sets the default line length. Longer /
     * Shorter add a user-controlled extension beyond that ball.
     */
    fun setAutoAim(cueX: Float, cueY: Float, targetX: Float, targetY: Float) {
        anchorX = cueX
        anchorY = cueY
        initialized = true
        val dx = targetX - cueX
        val dy = targetY - cueY
        autoBaseLength = sqrt(dx * dx + dy * dy)
        if (!manualAngleOverride) angle = atan2(dy, dx)
        length = (autoBaseLength + manualExtension).coerceIn(100f, 1800f)
        invalidate()
    }

    fun aimToward(x: Float, y: Float) {
        angle = atan2(y - anchorY, x - anchorX)
        manualAngleOverride = true
        invalidate()
    }

    fun getEndPoint(): Pair<Float, Float> {
        if (!initialized) {
            anchorX = width * 0.5f
            anchorY = height * 0.68f
            initialized = true
        }
        return Pair(anchorX + cos(angle) * length, anchorY + sin(angle) * length)
    }

    fun resetAim() {
        angle = -0.7f
        length = 650f
        autoBaseLength = 0f
        manualExtension = 0f
        manualAngleOverride = false
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (!initialized) {
            anchorX = width * 0.5f
            anchorY = height * 0.68f
            initialized = true
        }
        val (endX, endY) = getEndPoint()
        canvas.drawLine(anchorX, anchorY, endX, endY, linePaint)
        canvas.drawCircle(anchorX, anchorY, 13f, knobPaint)
        canvas.drawCircle(endX, endY, 9f, knobPaint)
    }
}