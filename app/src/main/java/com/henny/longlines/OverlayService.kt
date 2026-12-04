package com.henny.longlines

import android.app.Service
import android.os.Handler
import android.os.Looper
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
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
    private var endDragHandle: TextView? = null
    private var miniToggle: TextView? = null
    private var handleParams: WindowManager.LayoutParams? = null
    private var endHandleParams: WindowManager.LayoutParams? = null
    private var panelParams: WindowManager.LayoutParams? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private var autoTargetEnabled = false
    private var playMode = false

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private fun button(label: String, action: () -> Unit): Button =
        Button(this).apply {
            text = label
            textSize = 13f
            minHeight = dp(52)
            minimumHeight = dp(52)
            alpha = 0.92f
            setPadding(dp(4), 0, dp(4), 0)
            setOnClickListener { action() }
        }

    private fun row(vararg items: Button) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        items.forEach { addView(it, LinearLayout.LayoutParams(0, dp(56), 1f).apply {
            setMargins(dp(2), dp(2), dp(2), dp(2))
        }) }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_START_AUTO) {
            val capture = Intent(this, CaptureService::class.java).apply {
                putExtra(CaptureService.EXTRA_RESULT_CODE, intent.getIntExtra(EXTRA_RESULT_CODE, 0))
                putExtra(CaptureService.EXTRA_PROJECTION_DATA, intent.getParcelableExtra<Intent>(EXTRA_PROJECTION_DATA))
            }
            startForegroundService(capture)
            autoTargetEnabled = true
            mainHandler.post { updateAutoButton(); dragHandle?.visibility = View.GONE }
        } else if (intent?.action == ACTION_STOP_AUTO) {
            stopService(Intent(this, CaptureService::class.java))
            autoTargetEnabled = false
            mainHandler.post { updateAutoButton(); if (!playMode) dragHandle?.visibility = View.VISIBLE }
        }
        return START_STICKY
    }

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager

        instance = this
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
            setBackgroundColor(Color.argb(185, 18, 18, 18))
            alpha = 0.94f
            val panelHeader = TextView(this@OverlayService).apply {
                text = "≡  HENNY AIM LINE  •  DRAG HERE TO MOVE"
                setTextColor(Color.WHITE)
                textSize = 12f
                gravity = Gravity.CENTER
                setPadding(dp(8), dp(8), dp(8), dp(8))
                setBackgroundColor(Color.argb(150, 255, 190, 0))
            }
            panelHeader.setOnTouchListener { _, event ->
                val params = panelParams ?: return@setOnTouchListener false
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        panelHeader.tag = floatArrayOf(event.rawX - params.x, event.rawY - params.y)
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val offset = panelHeader.tag as? FloatArray ?: return@setOnTouchListener true
                        params.x = (event.rawX - offset[0]).toInt()
                            .coerceIn(0, resources.displayMetrics.widthPixels - dp(340))
                        params.y = (event.rawY - offset[1]).toInt()
                            .coerceIn(0, resources.displayMetrics.heightPixels - dp(150))
                        windowManager.updateViewLayout(controls, params)
                        true
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> true
                    else -> true
                }
            }
            addView(panelHeader)
            addView(row(
                button("Shorter") { lineView?.changeLength(-75f); updateEndHandlePosition() },
                button("Longer") { lineView?.changeLength(75f); updateEndHandlePosition() },
                button(if (autoTargetEnabled) "Auto: ON" else "Auto Target") { toggleAutoTarget() }
            ))
            addView(row(
                button("Reset") { lineView?.resetAim(); updateEndHandlePosition() },
                button("Play") { enterPlayMode() },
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
            gravity = Gravity.TOP or Gravity.START
            x = (resources.displayMetrics.widthPixels - dp(340)) / 2
            y = dp(70)
        }
        windowManager.addView(panel, panelParams)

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

        // The near handle moves the line's starting point.
        val handle = makeHandle("◎")
        dragHandle = handle
        handleParams = createHandleParams(
            (resources.displayMetrics.widthPixels - dp(58)) / 2,
            (resources.displayMetrics.heightPixels * 0.68f).toInt()
        )
        windowManager.addView(handle, handleParams)
        handle.setOnTouchListener { _, event ->
            val params = handleParams ?: return@setOnTouchListener false
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    handle.tag = floatArrayOf(event.rawX - params.x, event.rawY - params.y)
                    setHandleDragging(handle, true)
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val offset = handle.tag as? FloatArray ?: return@setOnTouchListener true
                    params.x = (event.rawX - offset[0]).toInt().coerceIn(0, resources.displayMetrics.widthPixels - dp(58))
                    params.y = (event.rawY - offset[1]).toInt().coerceIn(0, resources.displayMetrics.heightPixels - dp(58))
                    windowManager.updateViewLayout(handle, params)
                    lineView?.let { v -> val pos = IntArray(2); v.getLocationOnScreen(pos); v.setAnchor((params.x + dp(29) - pos[0]).toFloat(), (params.y + dp(29) - pos[1]).toFloat()) }
                    updateEndHandlePosition()
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    setHandleDragging(handle, false)
                    true
                }
                else -> true
            }
        }

        // The far handle follows the line tip and rotates the line freely when dragged.
        val endHandle = makeHandle("●")
        endDragHandle = endHandle
        endHandleParams = createHandleParams(0, 0)
        windowManager.addView(endHandle, endHandleParams)
        endHandle.setOnTouchListener { _, event ->
            val params = endHandleParams ?: return@setOnTouchListener false
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    endHandle.tag = floatArrayOf(event.rawX - params.x, event.rawY - params.y)
                    setHandleDragging(endHandle, true)
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val offset = endHandle.tag as? FloatArray ?: return@setOnTouchListener true
                    params.x = (event.rawX - offset[0]).toInt().coerceIn(0, resources.displayMetrics.widthPixels - dp(58))
                    params.y = (event.rawY - offset[1]).toInt().coerceIn(0, resources.displayMetrics.heightPixels - dp(58))
                    lineView?.let { v -> val pos = IntArray(2); v.getLocationOnScreen(pos); v.aimToward((params.x + dp(29) - pos[0]).toFloat(), (params.y + dp(29) - pos[1]).toFloat()) }
                    windowManager.updateViewLayout(endHandle, params)
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    setHandleDragging(endHandle, false)
                    true
                }
                else -> true
            }
        }

        lineView?.post {
            val p = handleParams
            if (p != null) lineView?.let { v -> val pos = IntArray(2); v.getLocationOnScreen(pos); v.setAnchor((p.x + dp(29) - pos[0]).toFloat(), (p.y + dp(29) - pos[1]).toFloat()) }
            updateEndHandlePosition()
        }
    }

    private fun toggleAutoTarget() {
        if (autoTargetEnabled) {
            startService(Intent(this, OverlayService::class.java).setAction(ACTION_STOP_AUTO))
        } else {
            startActivity(Intent(this, MainActivity::class.java).apply {
                action = MainActivity.ACTION_REQUEST_CAPTURE
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            })
        }
    }

    private fun updateAutoButton() {
        val panel = controls ?: return
        // Button label is updated by finding the dedicated control in the panel.
        fun visit(view: View) {
            if (view is Button && (view.text == "Auto Target" || view.text == "Auto: ON")) {
                view.text = if (autoTargetEnabled) "Auto: ON" else "Auto Target"
            } else if (view is LinearLayout) for (i in 0 until view.childCount) visit(view.getChildAt(i))
        }
        visit(panel)
    }

    private fun makeHandle(symbol: String) = TextView(this).apply {
        text = symbol
        textSize = 30f
        gravity = Gravity.CENTER
        setTextColor(Color.BLACK)
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.argb(72, 255, 190, 0))
        }
    }

    // Keep the touch target in place, but fade its visual background while dragging.
    private fun setHandleDragging(handle: TextView, dragging: Boolean) {
        handle.background?.alpha = if (dragging) 8 else 72
    }

    private fun createHandleParams(x: Int, y: Int) = WindowManager.LayoutParams(
        dp(58), dp(58),
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
        PixelFormat.TRANSLUCENT
    ).apply {
        gravity = Gravity.TOP or Gravity.START
        this.x = x
        this.y = y
    }

    private fun updateEndHandlePosition() {
        val view = endDragHandle ?: return
        val params = endHandleParams ?: return
        val (endX, endY) = lineView?.getEndPoint() ?: return
        val location = IntArray(2)
        lineView?.getLocationOnScreen(location)
        params.x = (location[0] + endX - dp(29)).toInt().coerceIn(0, resources.displayMetrics.widthPixels - dp(58))
        params.y = (location[1] + endY - dp(29)).toInt().coerceIn(0, resources.displayMetrics.heightPixels - dp(58))
        windowManager.updateViewLayout(view, params)
    }

    private fun minimizeControls() {
        miniToggle?.text = "H"
        controls?.visibility = View.GONE
        miniToggle?.visibility = View.VISIBLE
    }

    // Play mode leaves only the non-touchable aim line and a small restore button.
    // Hiding both drag handles lets every other touch reach the pool game normally.
    private fun enterPlayMode() {
        playMode = true
        controls?.visibility = View.GONE
        dragHandle?.visibility = View.GONE
        endDragHandle?.visibility = View.GONE
        miniToggle?.text = "A"
        miniToggle?.visibility = View.VISIBLE
    }

    private fun restoreControls() {
        playMode = false
        controls?.visibility = View.VISIBLE
        dragHandle?.visibility = View.VISIBLE
        endDragHandle?.visibility = View.VISIBLE
        miniToggle?.text = "H"
        miniToggle?.visibility = View.GONE
    }

    override fun onDestroy() {
        controls?.let { windowManager.removeView(it) }
        miniToggle?.let { windowManager.removeView(it) }
        dragHandle?.let { windowManager.removeView(it) }
        endDragHandle?.let { windowManager.removeView(it) }
        lineView?.let { windowManager.removeView(it) }
        controls = null
        miniToggle = null
        dragHandle = null
        endDragHandle = null
        lineView = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_START_AUTO = "com.henny.longlines.START_AUTO"
        const val ACTION_STOP_AUTO = "com.henny.longlines.STOP_AUTO"
        const val EXTRA_RESULT_CODE = "projection_result_code"
        const val EXTRA_PROJECTION_DATA = "projection_data"
        @Volatile private var instance: OverlayService? = null

        fun onAutoCaptureStopped() {
            val service = instance ?: return
            service.mainHandler.post {
                service.autoTargetEnabled = false
                service.updateAutoButton()
                if (!service.playMode) service.dragHandle?.visibility = View.VISIBLE
            }
        }

        fun onDetectedAim(aim: AimDetection, captureWidth: Int, captureHeight: Int) {
            val service = instance ?: return
            service.mainHandler.post {
                if (!service.autoTargetEnabled) return@post
                val view = service.lineView ?: return@post
                if (captureWidth <= 0 || captureHeight <= 0 || view.width <= 0 || view.height <= 0) return@post

                // Map capture pixels into the overlay's local coordinate space.
                // Scale captured pixels to this actual overlay View. Using
                // app displayMetrics can mismatch full-screen capture around
                // system bars and shift the guide away from the ball centers.
                val scaleX = view.width.toFloat() / captureWidth
                val scaleY = view.height.toFloat() / captureHeight
                val location = IntArray(2)
                view.getLocationOnScreen(location)
                val metrics = service.resources.displayMetrics
                val cueScreenX = aim.cueX * scaleX
                val cueScreenY = aim.cueY * scaleY
                val targetScreenX = aim.targetX * scaleX
                val targetScreenY = aim.targetY * scaleY
                val cueLocalX = cueScreenX - location[0]
                val cueLocalY = cueScreenY - location[1]
                val targetLocalX = targetScreenX - location[0]
                val targetLocalY = targetScreenY - location[1]

                // Ignore partial / incorrectly scaled detections rather than jumping off-screen.
                if (cueLocalX !in 0f..view.width.toFloat() || cueLocalY !in 0f..view.height.toFloat() ||
                    targetLocalX !in 0f..view.width.toFloat() || targetLocalY !in 0f..view.height.toFloat()) return@post

                view.setAutoAim(cueLocalX, cueLocalY, targetLocalX, targetLocalY)
                val params = service.handleParams
                if (params != null) {
                    params.x = (cueScreenX - service.dp(29)).toInt().coerceIn(0, metrics.widthPixels - service.dp(58))
                    params.y = (cueScreenY - service.dp(29)).toInt().coerceIn(0, metrics.heightPixels - service.dp(58))
                    service.dragHandle?.let { service.windowManager.updateViewLayout(it, params) }
                }
                service.updateEndHandlePosition()
            }
        }
    }
}
