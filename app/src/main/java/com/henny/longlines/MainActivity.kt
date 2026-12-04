package com.henny.longlines

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val layout = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(28, 36, 28, 28); gravity = Gravity.CENTER_HORIZONTAL }
        layout.addView(TextView(this).apply { text = "Henny Long Lines"; textSize = 26f })
        layout.addView(TextView(this).apply { text = "Manual aim-line overlay prototype. It draws a movable line over other apps; it does not detect balls or calculate real shots."; textSize = 16f; setPadding(0, 20, 0, 24) })
        val permission = Button(this).apply { text = "Allow display over other apps" }
        permission.setOnClickListener { startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))) }
        layout.addView(permission)
        layout.addView(Button(this).apply { text = "Start aim-line overlay"; setOnClickListener { if (Settings.canDrawOverlays(this@MainActivity)) startService(Intent(this@MainActivity, OverlayService::class.java)) else permission.performClick() } })
        layout.addView(Button(this).apply { text = "Stop overlay"; setOnClickListener { stopService(Intent(this@MainActivity, OverlayService::class.java)) } })
        setContentView(layout)
    }
}
