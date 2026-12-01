package com.example.gemini

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

object GeminiRepository {

    private const val MODEL = "gemini-3.8-flash"
    private const val MAX_ATTEMPTS = 3

    private sealed class Res {
        object Ok : Res()
        class Retry(val msg: String) : Res()
        class Fail(val msg: String) : Res()
    }

    /**
     * Mengirim prompt ke Gemini dengan streaming.
     * Otomatis mencoba ulang saat server sibuk (503, 429, 500)
     * atau koneksi putus sebelum ada teks yang tampil.
     * Callback dipanggil dari background thread.
     */
    fun streamChat(
        apiKey: String,
        prompt: String,
        onChunk: (String) -> Unit,
        onDone: () -> Unit,
        onError: (String) -> Unit
    ) {
        Thread {
            var lastMsg = "Gagal terhubung ke Gemini"
            for (attempt in 1..MAX_ATTEMPTS) {
                when (val r = attemptOnce(apiKey, prompt, onChunk)) {
                    is Res.Ok -> {
                        onDone()
                        return@Thread
                    }
                    is Res.Fail -> {
                        onError(r.msg)
                        return@Thread
                    }
                    is Res.Retry -> {
                        lastMsg = r.msg
                        if (attempt < MAX_ATTEMPTS) {
                            Thread.sleep(2000L * attempt * attempt)
                        }
                    }
                }
            }
            onError(lastMsg)
        }.start()
    }

    private fun attemptOnce(
        apiKey: String,
        prompt: String,
        onChunk: (String) -> Unit
    ): Res {
        var conn: HttpURLConnection? = null
        var emitted = false
        try {
            val encodedKey = URLEncoder.encode(apiKey, "UTF-8")
            val url = URL(
                "https://generativelanguage.googleapis.com/v1beta/models/$MODEL:streamGenerateContent?alt=sse&key=$encodedKey"
            )
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                setRequestProperty("Content-Type", "application/json")
                doOutput = true
                connectTimeout = 15000
                readTimeout = 60000
            }

            val body = JSONObject().put(
                "contents",
                JSONArray().put(
                    JSONObject()
                        .put("role", "user")
                        .put("parts", JSONArray().put(JSONObject().put("text", prompt)))
                )
            )
            conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }

            val code = conn.responseCode
            if (code != 200) {
                val err = conn.errorStream?.bufferedReader()?.readText() ?: ""
                val msg = "HTTP $code: $err"
                return if (code == 429 || code == 500 || code == 503) Res.Retry(msg) else Res.Fail(msg)
            }

            conn.inputStream.bufferedReader().use { reader ->
                while (true) {
                    val line = reader.readLine() ?: break
                    if (!line.startsWith("data:")) continue
                    val json = line.removePrefix("data:").trim()
                    if (json.isEmpty()) continue

                    val text = JSONObject(json)
                        .optJSONArray("candidates")
                        ?.optJSONObject(0)
                        ?.optJSONObject("content")
                        ?.optJSONArray("parts")
                        ?.optJSONObject(0)
                        ?.optString("text", "")
                        ?: ""

                    if (text.isNotEmpty()) {
                        emitted = true
                        onChunk(text)
                    }
                }
            }
            return Res.Ok
        } catch (e: Exception) {
            val msg = e.message ?: "Gagal terhubung ke Gemini"
            // Kalau teks sudah tampil, jangan ulang agar tidak dobel
            return if (emitted) Res.Fail(msg) else Res.Retry(msg)
        } finally {
            conn?.disconnect()
        }
    }
}
