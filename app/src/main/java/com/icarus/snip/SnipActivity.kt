package com.icarus.snip

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.media.projection.MediaProjectionManager
import android.widget.TextView
import android.view.Gravity
import android.widget.LinearLayout
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

class SnipActivity : AppCompatActivity() {

    private lateinit var statusText: TextView
    private lateinit var mediaProjectionManager: MediaProjectionManager

    private val mediaProjectionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            startSnipService(result.resultCode, result.data!!)
            finish()
        } else {
            statusText.text = "Screen capture permission denied.\nPlease grant permission to continue."
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        mediaProjectionManager = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager

        // Programmatic UI — no XML layout
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(48, 48, 48, 48)
        }

        statusText = TextView(this).apply {
            textSize = 16f
            gravity = Gravity.CENTER
            text = "Initializing Icarus..."
        }

        layout.addView(statusText)
        setContentView(layout)

        checkOverlayPermission()
    }

    override fun onResume() {
        super.onResume()
        // Re-check overlay permission on resume since onActivityResult always returns RESULT_CANCELED
        if (Settings.canDrawOverlays(this)) {
            requestMediaProjection()
        }
    }

    private fun checkOverlayPermission() {
        if (Settings.canDrawOverlays(this)) {
            requestMediaProjection()
        } else {
            statusText.text = "Overlay permission required.\nRedirecting to settings..."
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )
            startActivity(intent)
        }
    }

    private fun requestMediaProjection() {
        statusText.text = "Requesting screen capture permission..."
        mediaProjectionLauncher.launch(mediaProjectionManager.createScreenCaptureIntent())
    }

    private fun startSnipService(resultCode: Int, data: Intent) {
        val serviceIntent = Intent(this, SnipService::class.java).apply {
            putExtra(SnipService.KEY_RESULT_CODE, resultCode)
            putExtra(SnipService.KEY_RESULT_DATA, data)
        }
        ContextCompat.startForegroundService(this, serviceIntent)
    }
}
