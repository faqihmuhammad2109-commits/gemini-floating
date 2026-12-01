package com.example.gemini

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView

class MainActivity : Activity() {

    private fun prefs() = getSharedPreferences("gemini_prefs", Context.MODE_PRIVATE)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val pad = (24 * resources.displayMetrics.density).toInt()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(pad, pad, pad, pad)
        }

        val info = TextView(this).apply {
            text = "Gemini Floating\n\n1. Beri izin overlay\n2. Isi API Key lalu simpan\n3. Jalankan bubble\n4. Double-tap bubble untuk membuka jendela"
            textSize = 16f
        }

        val btnPerm = Button(this).apply {
            text = "1. Izinkan tampil di atas aplikasi lain"
            setOnClickListener {
                startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:$packageName")
                    )
                )
            }
        }

        val keyLabel = TextView(this).apply {
            text = "Gemini API Key:"
            textSize = 14f
        }

        val keyInput = EditText(this).apply {
            hint = "Tempel API Key (AIza...)"
            setSingleLine(true)
            setText(prefs().getString("api_key", ""))
        }

        val btnSaveKey = Button(this).apply {
            text = "Simpan API Key"
            setOnClickListener {
                prefs().edit()
                    .putString("api_key", keyInput.text.toString().trim())
                    .apply()
                info.text = "API Key tersimpan. Sekarang jalankan bubble."
            }
        }

        val btnStart = Button(this).apply {
            text = "2. Jalankan bubble"
            setOnClickListener {
                if (!Settings.canDrawOverlays(this@MainActivity)) {
                    info.text = "Izin overlay belum diberikan. Tekan tombol 1 dulu."
                    return@setOnClickListener
                }
                startForegroundService(
                    Intent(this@MainActivity, FloatingOverlayService::class.java)
                )
            }
        }

        val btnStop = Button(this).apply {
            text = "Hentikan bubble"
            setOnClickListener {
                stopService(Intent(this@MainActivity, FloatingOverlayService::class.java))
            }
        }

        root.addView(info)
        root.addView(btnPerm)
        root.addView(keyLabel)
        root.addView(keyInput)
        root.addView(btnSaveKey)
        root.addView(btnStart)
        root.addView(btnStop)
        setContentView(root)

        if (Build.VERSION.SDK_INT >= 33) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
    }
}
