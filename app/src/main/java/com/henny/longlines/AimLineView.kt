package com.henny.longlines

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.MotionEvent
import android.view.View
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

class AimLineView(context: Context) : View(context) {
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.YELLOW; strokeWidth = 5f; style = Paint.Style.STROKE }
    private val knobPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(220, 255, 190, 0); style = Paint.Style.FILL }
    private val panelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(190, 20, 20, 20); style = Paint.Style.FILL }
    private var anchorX = 0f; private var anchorY = 0f; private var angle = -0.7f; private var length = 650f; private var initialized = false
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (!initialized) { anchorX = width * 0.5f; anchorY = height * 0.68f; initialized = true }
        val endX = anchorX + cos(angle) * length; val endY = anchorY + sin(angle) * length
        canvas.drawLine(anchorX, anchorY, endX, endY, linePaint); canvas.drawCircle(anchorX, anchorY, 13f, knobPaint); canvas.drawCircle(endX, endY, 9f, knobPaint)
        canvas.drawRoundRect(20f, 35f, 430f, 125f, 18f, 18f, panelPaint)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 27f }
        canvas.drawText("DRAG TO AIM LINE", 38f, 90f, p)
    }
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.action) {
            MotionEvent.ACTION_DOWN -> { anchorX = event.x; anchorY = event.y; invalidate(); return true }
            MotionEvent.ACTION_MOVE -> { angle = atan2(event.y - anchorY, event.x - anchorX); invalidate(); return true }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> return true
        }
        return true
    }
}
