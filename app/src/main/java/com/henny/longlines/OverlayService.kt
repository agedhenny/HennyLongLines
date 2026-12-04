package com.henny.longlines

import android.app.Service
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.IBinder
import android.view.Gravity
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

class OverlayService : Service() {
    private lateinit var windowManager: WindowManager
    private var lineView: AimLineView? = null
    private var controls: LinearLayout? = null

    private fun button(label: String, action: () -> Unit): Button =
        Button(this).apply {
            text = label
            textSize = 12f
            setPadding(2, 0, 2, 0)
            setOnClickListener { action() }
        }

    private fun row(vararg items: Button) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        items.forEach { addView(it, LinearLayout.LayoutParams(0, 44, 1f)) }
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
            setPadding(6, 4, 6, 4)
            setBackgroundColor(Color.argb(225, 25, 25, 25))
            addView(TextView(this@OverlayService).apply {
                text = "HENNY AIM LINE  •  tap buttons"
                setTextColor(Color.WHITE)
                textSize = 12f
                gravity = Gravity.CENTER
            })
            addView(row(
                button("↶ 5°") { lineView?.turn(-5f) },
                button("5° ↷") { lineView?.turn(5f) },
                button("Length −") { lineView?.changeLength(-100f) },
                button("Length +") { lineView?.changeLength(100f) }
            ))
            addView(row(
                button("←") { lineView?.moveAnchor(-25f, 0f) },
                button("→") { lineView?.moveAnchor(25f, 0f) },
                button("↑") { lineView?.moveAnchor(0f, -25f) },
                button("↓") { lineView?.moveAnchor(0f, 25f) },
                button("X") { stopSelf() }
            ))
        }
        controls = panel
        val panelParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = 80
        }
        windowManager.addView(panel, panelParams)
    }

    override fun onDestroy() {
        controls?.let { windowManager.removeView(it) }
        lineView?.let { windowManager.removeView(it) }
        controls = null
        lineView = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
