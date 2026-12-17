package com.skyx.app.net

import okhttp3.*
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class SkyxStreamClient(
    private val serverUrl: String,
    private val onServerAction: (JSONObject) -> Unit,
    private val onStatus: (String) -> Unit
) {
    private val client = OkHttpClient.Builder()
        .pingInterval(20, TimeUnit.SECONDS)
        .build()

    private var ws: WebSocket? = null

    fun connect(frameWidth: Int = 720, frameHeight: Int = 1280) {
        val req = Request.Builder().url(serverUrl).build()
        ws = client.newWebSocket(req, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                val initMsg = JSONObject().put("type", "session.update").put(
                    "session",
                    JSONObject().put("frame_width", frameWidth).put("frame_height", frameHeight)
                )
                webSocket.send(initMsg.toString())
                onStatus("Connected to SkyX server")
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                runCatching { JSONObject(text) }.onSuccess(onServerAction)
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                onStatus("Connection error: ${t.message}")
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                onStatus("Disconnected")
            }
        })
    }

    fun sendFrame(base64Jpeg: String) {
        ws?.send(JSONObject().put("type", "input_image_buffer.append").put("image", base64Jpeg).toString())
    }

    fun sendPcm16Audio(base64Pcm16: String) {
        ws?.send(JSONObject().put("type", "input_audio_buffer.append").put("audio", base64Pcm16).toString())
    }

    fun sendPrompt(text: String) {
        ws?.send(JSONObject().put("type", "conversation.item.create").put("text", text).toString())
    }

    fun sendToolResult(status: String) {
        ws?.send(JSONObject().put("type", "function_call_output").put("status", status).toString())
    }

    fun close() {
        ws?.close(1000, "Session ended")
    }
}
