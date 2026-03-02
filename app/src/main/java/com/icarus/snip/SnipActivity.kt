package com.icarus.snip

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT

class SnipActivity : AppCompatActivity() {

    private lateinit var statusText: TextView

    private var projectionResultCode: Int = 0
    private var projectionData: Intent? = null

    // ── Overlay permission launcher ──
    private val overlayPermissionLauncher: ActivityResultLauncher<Intent> =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            if (Settings.canDrawOverlays(this)) {
                statusText.text = "Overlay permission granted."
                requestNextPermission()
            } else {
                statusText.text = "Overlay permission denied. Cannot proceed."
            }
        }

    // ── POST_NOTIFICATIONS launcher (API 33+) ──
    private val notificationPermissionLauncher: ActivityResultLauncher<String> =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            // Proceed regardless — notification visibility is non-critical
            statusText.text = if (granted) "Notification permission granted." else "Notification permission denied (service will still run)."
            requestMediaProjection()
        }

    // ── MediaProjection consent launcher ──
    private val mediaProjectionLauncher: ActivityResultLauncher<Intent> =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == RESULT_OK && result.data != null) {
                projectionResultCode = result.resultCode
                projectionData = result.data
                statusText.text = "All permissions granted. Starting service…"
                launchService()
            } else {
                statusText.text = "Screen capture permission denied. Cannot proceed."
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Check if the service is already running — if so, just exit
        if (SnipService.isRunning) {
            Toast.makeText(this, "Icarus is already running.", Toast.LENGTH_SHORT).show()
            finishAndRemoveTask()
            return
        }

        // Build a minimal programmatic UI
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(64, 64, 64, 64)
        }

        statusText = TextView(this).apply {
            text = "Granting permissions…"
            textSize = 16f
            gravity = Gravity.CENTER
        }
        root.addView(statusText, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))

        setContentView(root)

        // Auto-start the permission flow immediately
        beginPermissionFlow()
    }

    // ── Permission flow ──

    private fun beginPermissionFlow() {
        statusText.text = "Checking permissions…"

        if (!Settings.canDrawOverlays(this)) {
            statusText.text = "Requesting overlay permission…"
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )
            overlayPermissionLauncher.launch(intent)
        } else {
            requestNextPermission()
        }
    }

    private fun requestNextPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                statusText.text = "Requesting notification permission…"
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                return
            }
        }
        requestMediaProjection()
    }

    private fun requestMediaProjection() {
        statusText.text = "Requesting screen capture permission…"
        val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        mediaProjectionLauncher.launch(mpm.createScreenCaptureIntent())
    }

    // ── Launch the service ──

    private fun launchService() {
        val serviceIntent = Intent(this, SnipService::class.java).apply {
            putExtra(SnipService.EXTRA_RESULT_CODE, projectionResultCode)
            putExtra(SnipService.EXTRA_DATA, projectionData)
        }
        startForegroundService(serviceIntent)
        finishAndRemoveTask()
    }
}
