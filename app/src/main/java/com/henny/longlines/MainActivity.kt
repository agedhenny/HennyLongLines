package com.henny.longlines

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

class MainActivity : Activity() {
    private val captureRequest = 4207

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (intent.action == ACTION_REQUEST_CAPTURE) {
            requestCapturePermission()
            return
        }
        val layout = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(28, 36, 28, 28); gravity = Gravity.CENTER_HORIZONTAL }
        layout.addView(TextView(this).apply { text = "Henny Long Lines"; textSize = 26f })
        layout.addView(TextView(this).apply { text = "Manual aim-line overlay with experimental automatic target positioning."; textSize = 16f; setPadding(0, 20, 0, 24) })
        val permission = Button(this).apply { text = "Allow display over other apps" }
        permission.setOnClickListener { startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))) }
        layout.addView(permission)
        layout.addView(Button(this).apply { text = "Start aim-line overlay"; setOnClickListener { if (Settings.canDrawOverlays(this@MainActivity)) startService(Intent(this@MainActivity, OverlayService::class.java)) else permission.performClick() } })
        layout.addView(Button(this).apply { text = "Stop overlay"; setOnClickListener { stopService(Intent(this@MainActivity, OverlayService::class.java)) } })
        setContentView(layout)
    }

    private fun requestCapturePermission() {
        val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        startActivityForResult(manager.createScreenCaptureIntent(), captureRequest)
    }

    @Deprecated("Deprecated by Android, retained for broad device compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == captureRequest && resultCode == RESULT_OK && data != null) {
            startService(Intent(this, OverlayService::class.java).apply {
                action = OverlayService.ACTION_START_AUTO
                putExtra(OverlayService.EXTRA_RESULT_CODE, resultCode)
                putExtra(OverlayService.EXTRA_PROJECTION_DATA, data)
            })
        }
        finish()
    }

    companion object {
        const val ACTION_REQUEST_CAPTURE = "com.henny.longlines.REQUEST_CAPTURE"
    }
}
