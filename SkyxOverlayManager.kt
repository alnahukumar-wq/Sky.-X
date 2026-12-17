package com.skyx.app.overlay

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import org.json.JSONObject

class SkyxOverlayManager(
    private val context: Context,
    private val onPrompt: (String) -> Unit,
    private val onVoiceToggle: () -> Unit,
    private val onExecuteAction: (JSONObject) -> Unit
) {
    private val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private var pillView: LinearLayout? = null
    private var ringView: View? = null
    private var guardJob: Runnable? = null

    fun showFloatingPill() {
        if (pillView != null) return
        val container = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(24, 16, 24, 16)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#E60F172A"))
                cornerRadius = 48f
                setStroke(2, Color.parseColor("#38BDF8"))
            }
        }

        val micBtn = Button(context).apply {
            text = "Mic"
            setTextColor(Color.WHITE)
            setOnClickListener { onVoiceToggle() }
        }
        val input = EditText(context).apply {
            hint = "Ask SkyX..."
            setHintTextColor(Color.parseColor("#94A3B8"))
            setTextColor(Color.WHITE)
            minWidth = 340
        }
        val sendBtn = Button(context).apply {
            text = "Go"
            setTextColor(Color.WHITE)
            setOnClickListener {
                val cmd = input.text.toString().trim()
                if (cmd.isNotEmpty()) {
                    onPrompt(cmd)
                    input.setText("")
                }
            }
        }

        container.addView(micBtn)
        container.addView(input)
        container.addView(sendBtn)

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = 140
        }

        wm.addView(container, params)
        pillView = container
    }

    fun handleIncomingAction(cmd: JSONObject) {
        mainHandler.post {
            if (cmd.optString("action") == "tap" || cmd.optString("action") == "type_text") {
                showTapRing(cmd.optDouble("x", 360.0), cmd.optDouble("y", 640.0), cmd.optString("label", "Tap"))
            }
            if (cmd.optString("risk_level") == "high") {
                guardJob?.let { mainHandler.removeCallbacks(it) }
                val job = Runnable { onExecuteAction(cmd) }
                guardJob = job
                mainHandler.postDelayed(job, 5000L)
            } else {
                onExecuteAction(cmd)
            }
        }
    }

    private fun showTapRing(frameX: Double, frameY: Double, label: String) {
        ringView?.let { runCatching { wm.removeView(it) } }
        val dm = context.resources.displayMetrics
        val px = ((frameX / 720.0) * dm.widthPixels).toInt()
        val py = ((frameY / 1280.0) * dm.heightPixels).toInt()

        val badge = TextView(context).apply {
            text = label
            setTextColor(Color.WHITE)
            setPadding(24, 14, 24, 14)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#CC0EA5E9"))
                cornerRadius = 999f
                setStroke(4, Color.WHITE)
            }
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (px - 60).coerceAtLeast(0)
            y = (py - 40).coerceAtLeast(0)
        }
        wm.addView(badge, params)
        ringView = badge
        mainHandler.postDelayed({
            ringView?.let { runCatching { wm.removeView(it) } }
            ringView = null
        }, 1600L)
    }

    fun destroy() {
        guardJob?.let { mainHandler.removeCallbacks(it) }
        pillView?.let { runCatching { wm.removeView(it) } }
        ringView?.let { runCatching { wm.removeView(it) } }
        pillView = null
        ringView = null
    }
}
