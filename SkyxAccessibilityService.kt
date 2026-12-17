package com.skyx.app.accessibility

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Path
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import org.json.JSONObject

class SkyxAccessibilityService : AccessibilityService() {

    companion object {
        var instance: SkyxAccessibilityService? = null
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onUnbind(intent: Intent?): Boolean {
        instance = null
        return super.onUnbind(intent)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
    override fun onInterrupt() = Unit

    fun executeAction(cmd: JSONObject, onDone: (Boolean) -> Unit) {
        when (cmd.optString("action")) {
            "tap" -> {
                val x = scaleX(cmd.optDouble("x", 360.0))
                val y = scaleY(cmd.optDouble("y", 640.0))
                dispatchPath(Path().apply { moveTo(x, y) }, 60L, onDone)
            }
            "swipe" -> {
                val path = Path().apply {
                    moveTo(scaleX(cmd.optDouble("x1", 560.0)), scaleY(cmd.optDouble("y1", 700.0)))
                    lineTo(scaleX(cmd.optDouble("x2", 160.0)), scaleY(cmd.optDouble("y2", 700.0)))
                }
                val duration = cmd.optLong("duration_ms", 250L)
                dispatchPath(path, duration, onDone)
            }
            "scroll" -> {
                val dir = cmd.optString("direction", "down")
                val path = Path().apply {
                    if (dir == "down") {
                        moveTo(scaleX(360.0), scaleY(960.0)); lineTo(scaleX(360.0), scaleY(340.0))
                    } else {
                        moveTo(scaleX(360.0), scaleY(340.0)); lineTo(scaleX(360.0), scaleY(960.0))
                    }
                }
                dispatchPath(path, 300L, onDone)
            }
            "type_text" -> {
                val x = scaleX(cmd.optDouble("x", 360.0))
                val y = scaleY(cmd.optDouble("y", 640.0))
                val text = cmd.optString("text", "")
                dispatchPath(Path().apply { moveTo(x, y) }, 60L) { tapped ->
                    if (!tapped) {
                        onDone(false)
                    } else {
                        val focused = rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
                        if (focused != null) {
                            val args = Bundle().apply {
                                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
                            }
                            onDone(focused.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args))
                        } else {
                            onDone(false)
                        }
                    }
                }
            }
            "global_action" -> {
                val ok = when (cmd.optString("type")) {
                    "home" -> performGlobalAction(GLOBAL_ACTION_HOME)
                    "recents" -> performGlobalAction(GLOBAL_ACTION_RECENTS)
                    else -> performGlobalAction(GLOBAL_ACTION_BACK)
                }
                onDone(ok)
            }
            else -> onDone(false)
        }
    }

    private fun scaleX(frameX: Double): Float {
        val w = resources.displayMetrics.widthPixels.toDouble()
        return ((frameX / 720.0) * w).toFloat()
    }

    private fun scaleY(frameY: Double): Float {
        val h = resources.displayMetrics.heightPixels.toDouble()
        return ((frameY / 1280.0) * h).toFloat()
    }

    private fun dispatchPath(path: Path, durationMs: Long, onDone: (Boolean) -> Unit) {
        val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        dispatchGesture(gesture, object : GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) = onDone(true)
            override fun onCancelled(gestureDescription: GestureDescription?) = onDone(false)
        }, null)
    }
}
