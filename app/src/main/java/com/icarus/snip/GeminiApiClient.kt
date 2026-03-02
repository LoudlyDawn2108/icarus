package com.icarus.snip

import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

class GeminiApiClient {

    companion object {
        private const val BASE_URL = "http://100.121.154.3:8000"
        private val MEDIA_TYPE_JSON = "application/json; charset=utf-8".toMediaType()
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(300, TimeUnit.SECONDS)
        .readTimeout(300, TimeUnit.SECONDS)
        .writeTimeout(300, TimeUnit.SECONDS)
        .build()

    fun sendMessage(
        prompt: String,
        onSuccess: (sessionId: String, text: String) -> Unit,
        onError: (Exception) -> Unit
    ) {
        val body = JSONObject().apply {
            put("prompt", prompt)
        }.toString().toRequestBody(MEDIA_TYPE_JSON)

        val request = Request.Builder()
            .url("$BASE_URL/chat/message")
            .post(body)
            .build()

        client.newCall(request).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                onError(e)
            }

            override fun onResponse(call: Call, response: Response) {
                response.use {
                    if (!response.isSuccessful) {
                        onError(IOException("Server error: HTTP ${response.code}"))
                        return
                    }
                    try {
                        val json = JSONObject(response.body?.string() ?: "")
                        val sessionId = json.getString("session_id")
                        val text = json.getString("text")
                        onSuccess(sessionId, text)
                    } catch (e: Exception) {
                        onError(e)
                    }
                }
            }
        })
    }

    fun shutdown() {
        client.dispatcher.executorService.shutdown()
        client.connectionPool.evictAll()
    }
}
