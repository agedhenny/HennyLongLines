package com.henny.longlines

import android.app.Service
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.IBinder
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

class OverlayService : Service() {
    private lateinit var windowManager: WindowManager
    private var lineView: AimLineView? = null
    private var controls: LinearLayout? = null
    private var dragHandle: TextView? = null
    private var miniToggle: TextView? = null
    private var handleParams: WindowManager.LayoutParams? = null
    private var panelParams: WindowManager.LayoutParams? = null

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private fun button(label: String, action: () -> Unit): Button =
        Button(this).apply {
            text = label
            textSize = 14f
            minHeight = dp(58)
            minimumHeight = dp(58)
            setPadding(dp(4), 0, dp(4), 0)
            setOnClickListener { action() }
        }

    private fun row(vararg items: Button) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        items.forEach { addView(it, LinearLayout.LayoutParams(0, dp(62), 1f).apply {
            setMargins(dp(2), dp(2), dp(2), dp(2))
        }) }
    }

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager

        lineView = AimLineView(this)
        val lineParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.START }
        windowManager.addView(lineView, lineParams)

        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(6), dp(8), dp(6))
            setBackgroundColor(Color.argb(235, 25, 25, 25))
            addView(TextView(this@OverlayService).apply {
                text = "HENNY AIM LINE  •  drag the circle to move"
                setTextColor(Color.WHITE)
                textSize = 14f
                gravity = Gravity.CENTER
                setPadding(0, dp(5), 0, dp(5))
            })
            addView(row(
                button("↶ 5°") { lineView?.turn(-5f) },
                button("5° ↷") { lineView?.turn(5f) },
                button("Shorter") { lineView?.changeLength(-75f) },
                button("Longer") { lineView?.changeLength(75f) }
            ))
            addView(row(
                button("Reset") { lineView?.resetAim() },
                button("Minimize") { minimizeControls() },
                button("Close") { stopSelf() }
            ))
        }
        controls = panel
        panelParams = WindowManager.LayoutParams(
            dp(340),
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = dp(70)
        }
        windowManager.addView(panel, panelParams)

        // A compact restore button stays available while the large controls are hidden.
        val restore = TextView(this).apply {
            text = "H"
            textSize = 20f
            gravity = Gravity.CENTER
            setTextColor(Color.BLACK)
            setBackgroundColor(Color.argb(235, 255, 190, 0))
            visibility = View.GONE
            setOnClickListener { restoreControls() }
        }
        miniToggle = restore
        val restoreParams = WindowManager.LayoutParams(
            dp(52), dp(52),
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = dp(12)
            y = dp(70)
        }
        windowManager.addView(restore, restoreParams)

        // This small, separate handle is touchable; the long line remains pass-through.
        val handle = TextView(this).apply {
            text = "◎"
            textSize = 30f
            gravity = Gravity.CENTER
            setTextColor(Color.BLACK)
            setBackgroundColor(Color.argb(230, 255, 190, 0))
        }
        dragHandle = handle
        handleParams = WindowManager.LayoutParams(
            dp(58), dp(58),
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (resources.displayMetrics.widthPixels - dp(58)) / 2
            y = (resources.displayMetrics.heightPixels * 0.68f).toInt()
        }
        windowManager.addView(handle, handleParams)

        handle.setOnTouchListener { _, event ->
            val params = handleParams ?: return@setOnTouchListener false
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    handle.tag = floatArrayOf(event.rawX - params.x, event.rawY - params.y)
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val offset = handle.tag as? FloatArray ?: return@setOnTouchListener true
                    params.x = (event.rawX - offset[0]).toInt().coerceIn(0, resources.displayMetrics.widthPixels - dp(58))
                    params.y = (event.rawY - offset[1]).toInt().coerceIn(0, resources.displayMetrics.heightPixels - dp(58))
                    windowManager.updateViewLayout(handle, params)
                    lineView?.setAnchor((params.x + dp(29)).toFloat(), (params.y + dp(29)).toFloat())
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> true
                else -> true
            }
        }
        lineView?.post {
            val p = handleParams
            if (p != null) lineView?.setAnchor((p.x + dp(29)).toFloat(), (p.y + dp(29)).toFloat())
        }
    }

    private fun minimizeControls() {
        controls?.visibility = View.GONE
        miniToggle?.visibility = View.VISIBLE
    }

    private fun restoreControls() {
        controls?.visibility = View.VISIBLE
        miniToggle?.visibility = View.GONE
    }

    override fun onDestroy() {
        controls?.let { windowManager.removeView(it) }
        miniToggle?.let { windowManager.removeView(it) }
        dragHandle?.let { windowManager.removeView(it) }
        lineView?.let { windowManager.removeView(it) }
        controls = null
        miniToggle = null
        dragHandle = null
        lineView = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
