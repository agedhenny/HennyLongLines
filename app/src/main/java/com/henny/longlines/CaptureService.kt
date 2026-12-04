package com.henny.longlines

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.util.DisplayMetrics
import android.view.WindowManager
import android.content.pm.ServiceInfo

class CaptureService : Service() {
    private var projection: MediaProjection? = null
    private var display: VirtualDisplay? = null
    private var reader: ImageReader? = null
    private var worker: HandlerThread? = null
    private var lastDetectionAt = 0L

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopCapture()
            stopSelf()
            return START_NOT_STICKY
        }
        val resultCode = intent?.getIntExtra(EXTRA_RESULT_CODE, 0) ?: 0
        val data = intent?.getParcelableExtra<Intent>(EXTRA_PROJECTION_DATA)
        if (data == null || resultCode == 0) {
            stopSelf()
            return START_NOT_STICKY
        }
        startForegroundCompat()
        startCapture(resultCode, data)
        return START_NOT_STICKY
    }

    private fun startForegroundCompat() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(NotificationChannel(CHANNEL, "Automatic target detection", NotificationManager.IMPORTANCE_LOW))
        }
        val notification = if (Build.VERSION.SDK_INT >= 26) {
            Notification.Builder(this, CHANNEL)
                .setContentTitle("Henny Long Lines")
                .setContentText("Screen analysis is active for automatic target positioning.")
                .setSmallIcon(android.R.drawable.ic_menu_view)
                .setOngoing(true)
                .build()
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
                .setContentTitle("Henny Long Lines")
                .setContentText("Automatic target positioning is active.")
                .setSmallIcon(android.R.drawable.ic_menu_view)
                .build()
        }
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun startCapture(resultCode: Int, data: Intent) {
        val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        projection = manager.getMediaProjection(resultCode, data)
        val metrics = DisplayMetrics()
        @Suppress("DEPRECATION")
        (getSystemService(Context.WINDOW_SERVICE) as WindowManager).defaultDisplay.getRealMetrics(metrics)
        val width = metrics.widthPixels
        val height = metrics.heightPixels
        val density = metrics.densityDpi

        worker = HandlerThread("HennyScreenAnalysis").also { it.start() }
        val handler = Handler(worker!!.looper)
        // Register before createVirtualDisplay (required on Android 14+).
        projection?.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() {
                stopCapture(stopProjection = false)
                stopSelf()
            }
        }, handler)
        reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
        reader?.setOnImageAvailableListener({ source ->
            val image = source.acquireLatestImage() ?: return@setOnImageAvailableListener
            try {
                // Limit analysis rate to keep the game responsive and battery use modest.
                val now = System.currentTimeMillis()
                if (now - lastDetectionAt < 90) return@setOnImageAvailableListener
                lastDetectionAt = now
                val result = imageToPixels(image)
                val aim = AutoTargetDetector.findAim(result.first, result.second, result.third)
                if (aim != null) OverlayService.onDetectedAim(aim, result.second, result.third)
            } finally {
                image.close()
            }
        }, handler)

        display = projection?.createVirtualDisplay(
            "HennyLongLinesCapture", width, height, density,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            reader?.surface, null, handler
        )
    }

    private fun imageToPixels(image: Image): Triple<IntArray, Int, Int> {
        val plane = image.planes[0]
        val buffer = plane.buffer
        val pixelStride = plane.pixelStride
        val rowStride = plane.rowStride
        val width = image.width
        val height = image.height
        val rowPaddingPixels = (rowStride - pixelStride * width) / pixelStride
        val paddedWidth = width + rowPaddingPixels
        val padded = IntArray(paddedWidth * height)
        buffer.rewind()
        for (y in 0 until height) {
            for (x in 0 until paddedWidth) {
                val r = buffer.get().toInt() and 0xff
                val g = buffer.get().toInt() and 0xff
                val b = buffer.get().toInt() and 0xff
                val a = buffer.get().toInt() and 0xff
                padded[y * paddedWidth + x] = (a shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        val pixels = IntArray(width * height)
        for (y in 0 until height) {
            System.arraycopy(padded, y * paddedWidth, pixels, y * width, width)
        }
        return Triple(pixels, width, height)
    }

    private fun stopCapture(stopProjection: Boolean = true) {
        display?.release()
        display = null
        reader?.close()
        reader = null
        val oldProjection = projection
        projection = null
        if (stopProjection) oldProjection?.stop()
        worker?.quitSafely()
        worker = null
        OverlayService.onAutoCaptureStopped()
        stopForeground(true)
    }

    override fun onDestroy() {
        stopCapture()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val EXTRA_RESULT_CODE = "projection_result_code"
        const val EXTRA_PROJECTION_DATA = "projection_data"
        const val ACTION_STOP = "com.henny.longlines.STOP_CAPTURE"
        private const val CHANNEL = "henny_auto_target"
        private const val NOTIFICATION_ID = 27
    }
}
