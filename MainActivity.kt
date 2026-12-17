package com.skyx.app

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.skyx.app.accessibility.SkyxAccessibilityService
import com.skyx.app.service.SkyxCaptureService

class MainActivity : AppCompatActivity() {

    private lateinit var wsUrlInput: EditText
    private lateinit var statusText: TextView

    private val cloudUrl = "wss://localhost:3000/ws/skyx?role=phone"
    private val localUrl = "ws://192.168.1.42:8765"

    private val micPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { refreshStatus() }

    private val mediaProjectionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            val intent = Intent(this, SkyxCaptureService::class.java).apply {
                action = SkyxCaptureService.ACTION_START
                putExtra(SkyxCaptureService.EXTRA_RESULT_CODE, result.resultCode)
                putExtra(SkyxCaptureService.EXTRA_DATA, result.data)
                putExtra(SkyxCaptureService.EXTRA_WS_URL, wsUrlInput.text.toString().trim())
            }
            ContextCompat.startForegroundService(this, intent)
            statusText.text = "SkyX is live! Floating pill & voice active."
        } else {
            Toast.makeText(this, "Screen capture permission required", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        wsUrlInput = findViewById(R.id.wsUrlInput)
        statusText = findViewById(R.id.statusText)
        wsUrlInput.setText(cloudUrl)

        findViewById<Button>(R.id.useCloudBtn).setOnClickListener {
            wsUrlInput.setText(cloudUrl)
        }
        findViewById<Button>(R.id.useLocalBtn).setOnClickListener {
            wsUrlInput.setText(localUrl)
        }
        findViewById<Button>(R.id.permAccessibilityBtn).setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        findViewById<Button>(R.id.permOverlayBtn).setOnClickListener {
            startActivity(
                Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:$packageName")
                )
            )
        }
        findViewById<Button>(R.id.permMicBtn).setOnClickListener {
            val perms = mutableListOf(Manifest.permission.RECORD_AUDIO)
            if (Build.VERSION.SDK_INT >= 33) {
                perms.add(Manifest.permission.POST_NOTIFICATIONS)
            }
            micPermLauncher.launch(perms.toTypedArray())
        }
        findViewById<Button>(R.id.startSkyxBtn).setOnClickListener {
            if (SkyxAccessibilityService.instance == null) {
                Toast.makeText(this, "Enable SkyX Accessibility Service first", Toast.LENGTH_LONG).show()
                return@setOnClickListener
            }
            if (!Settings.canDrawOverlays(this)) {
                Toast.makeText(this, "Allow Display Over Other Apps first", Toast.LENGTH_LONG).show()
                return@setOnClickListener
            }
            val mgr = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            mediaProjectionLauncher.launch(mgr.createScreenCaptureIntent())
        }
        findViewById<Button>(R.id.stopSkyxBtn).setOnClickListener {
            startService(Intent(this, SkyxCaptureService::class.java).apply {
                action = SkyxCaptureService.ACTION_STOP
            })
            statusText.text = "SkyX stopped."
        }
    }

    override fun onResume() {
        super.onResume()
        refreshStatus()
    }

    private fun refreshStatus() {
        val accOk = SkyxAccessibilityService.instance != null
        val overlayOk = Settings.canDrawOverlays(this)
        val micOk = ContextCompat.checkSelfPermission(
            this, Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        statusText.text = "Accessibility: ${if (accOk) "ON" else "OFF"} · Overlay: ${if (overlayOk) "ON" else "OFF"} · Mic: ${if (micOk) "ON" else "OFF"}"
    }
}
