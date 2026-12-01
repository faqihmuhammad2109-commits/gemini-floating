package com.example.gemini

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

object GeminiRepository {

    // Ganti nama model di sini kalau suatu saat tidak tersedia lagi
    private const val MODEL = "gemini-2.5-flash"

    /**
     * Mengirim prompt ke Gemini dengan mode streaming.
     * onChunk dipanggil setiap ada potongan teks baru.
     * onDone dipanggil saat jawaban selesai.
     * onError dipanggil jika terjadi kesalahan.
     * Semua callback dipanggil dari background thread, jadi UI harus diperbarui lewat runOnUiThread / post.
     */
    fun streamChat(
        apiKey: String,
        prompt: String,
        onChunk: (String) -> Unit,
        onDone: () -> Unit,
        onError: (String) -> Unit
    ) {
        Thread {
            var conn: HttpURLConnection? = null
            try {
                val url = URL(
                    "https://generativelanguage.googleapis.com/v1beta/models/$MODEL:streamGenerateContent?alt=sse"
                )
                conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    setRequestProperty("Content-Type", "application/json")
                    setRequestProperty("x-goog-api-key", apiKey)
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

                if (conn.responseCode != 200) {
                    val err = conn.errorStream?.bufferedReader()?.readText() ?: ""
                    onError("HTTP ${conn.responseCode}: $err")
                    return@Thread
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

                        if (text.isNotEmpty()) onChunk(text)
                    }
                }
                onDone()
            } catch (e: Exception) {
                onError(e.message ?: "Gagal terhubung ke Gemini")
            } finally {
                conn?.disconnect()
            }
        }.start()
    }
}
