package com.skyx.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.ImageReader
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Base64
import androidx.core.app.NotificationCompat
import com.skyx.app.accessibility.SkyxAccessibilityService
import com.skyx.app.net.SkyxStreamClient
import com.skyx.app.overlay.SkyxOverlayManager
import java.io.ByteArrayOutputStream
import kotlin.concurrent.thread

class SkyxCaptureService : Service() {

    companion object {
        const val ACTION_START = "com.skyx.app.START"
        const val ACTION_STOP = "com.skyx.app.STOP"
        const val EXTRA_RESULT_CODE = "result_code"
        const val EXTRA_DATA = "data"
        const val EXTRA_WS_URL = "ws_url"
        private const val CHANNEL_ID = "skyx_capture"
    }

    private var projection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var bgThread: HandlerThread? = null
    private var streamClient: SkyxStreamClient? = null
    private var overlay: SkyxOverlayManager? = null
    private var speechRecognizer: SpeechRecognizer? = null
    @Volatile private var running = false
    private var lastFrameMs = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }

        startForeground(101, createNotification())

        val wsUrl = intent?.getStringExtra(EXTRA_WS_URL) ?: "wss://localhost:3000/ws/skyx?role=phone"
        val resultCode = intent?.getIntExtra(EXTRA_RESULT_CODE, -1) ?: -1
        @Suppress("DEPRECATION")
        val data = intent?.getParcelableExtra<Intent>(EXTRA_DATA)

        if (resultCode == -1 || data == null) {
            stopSelf()
            return START_NOT_STICKY
        }

        running = true
        streamClient = SkyxStreamClient(
            serverUrl = wsUrl,
            onServerAction = { cmd -> overlay?.handleIncomingAction(cmd) },
            onStatus = { /* updated */ }
        ).also { it.connect(720, 1280) }

        overlay = SkyxOverlayManager(
            context = this,
            onPrompt = { text -> streamClient?.sendPrompt(text) },
            onVoiceToggle = { startVoiceRecognition() },
            onExecuteAction = { cmd ->
                SkyxAccessibilityService.instance?.executeAction(cmd) { ok ->
                    streamClient?.sendToolResult(if (ok) "executed" else "failed")
                }
            }
        ).also { it.showFloatingPill() }

        startScreenCapture(resultCode, data)
        startAudioStream()
        return START_STICKY
    }

    private fun startScreenCapture(resultCode: Int, data: Intent) {
        val mgr = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        projection = mgr.getMediaProjection(resultCode, data)
        bgThread = HandlerThread("SkyxCapture").apply { start() }
        val handler = Handler(bgThread!!.looper)

        imageReader = ImageReader.newInstance(720, 1280, PixelFormat.RGBA_8888, 2).apply {
            setOnImageAvailableListener({ reader ->
                val now = System.currentTimeMillis()
                val img = reader.acquireLatestImage() ?: return@setOnImageAvailableListener
                if (now - lastFrameMs < 1000L) {
                    img.close()
                    return@setOnImageAvailableListener
                }
                lastFrameMs = now
                val plane = img.planes[0]
                val rowStride = plane.rowStride
                val pixelStride = plane.pixelStride
                val rowPadding = rowStride - pixelStride * 720
                val bmp = Bitmap.createBitmap(720 + rowPadding / pixelStride, 1280, Bitmap.Config.ARGB_8888)
                bmp.copyPixelsFromBuffer(plane.buffer)
                img.close()
                val cropped = Bitmap.createBitmap(bmp, 0, 0, 720, 1280)
                val out = ByteArrayOutputStream()
                cropped.compress(Bitmap.CompressFormat.JPEG, 70, out)
                bmp.recycle()
                cropped.recycle()
                val b64 = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
                streamClient?.sendFrame(b64)
            }, handler)
        }

        virtualDisplay = projection?.createVirtualDisplay(
            "SkyxDisplay", 720, 1280, resources.displayMetrics.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            imageReader!!.surface, null, handler
        )
    }

    private fun startAudioStream() {
        thread(isDaemon = true) {
            val minBuf = AudioRecord.getMinBufferSize(
                16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(3200)
            val recorder = AudioRecord(
                MediaRecorder.AudioSource.MIC, 16000,
                AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, minBuf
            )
            val buf = ByteArray(minBuf)
            runCatching { recorder.startRecording() }.onFailure { return@thread }
            while (running) {
                val read = recorder.read(buf, 0, buf.size)
                if (read > 0) {
                    val b64 = Base64.encodeToString(buf.copyOf(read), Base64.NO_WRAP)
                    streamClient?.sendPcm16Audio(b64)
                }
            }
            runCatching { recorder.stop(); recorder.release() }
        }
    }

    private fun startVoiceRecognition() {
        Handler(Looper.getMainLooper()).post {
            if (!SpeechRecognizer.isRecognitionAvailable(this)) return@post
            speechRecognizer?.destroy()
            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
                setRecognitionListener(object : RecognitionListener {
                    override fun onResults(results: Bundle?) {
                        val spoken = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                        if (!spoken.isNullOrBlank()) streamClient?.sendPrompt(spoken)
                    }
                    override fun onReadyForSpeech(params: Bundle?) = Unit
                    override fun onBeginningOfSpeech() = Unit
                    override fun onRmsChanged(rmsdB: Float) = Unit
                    override fun onBufferReceived(buffer: ByteArray?) = Unit
                    override fun onEndOfSpeech() = Unit
                    override fun onError(error: Int) = Unit
                    override fun onPartialResults(partialResults: Bundle?) = Unit
                    override fun onEvent(eventType: Int, params: Bundle?) = Unit
                })
                startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                })
            }
        }
    }

    private fun createNotification(): Notification {
        val mgr = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val ch = NotificationChannel(CHANNEL_ID, "SkyX Live Assistant", NotificationManager.IMPORTANCE_LOW)
        mgr.createNotificationChannel(ch)
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("SkyX Active")
            .setContentText("Streaming screen & listening for voice commands")
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .build()
    }

    override fun onDestroy() {
        running = false
        speechRecognizer?.destroy()
        overlay?.destroy()
        streamClient?.close()
        virtualDisplay?.release()
        imageReader?.close()
        projection?.stop()
        bgThread?.quitSafely()
        super.onDestroy()
    }
}
