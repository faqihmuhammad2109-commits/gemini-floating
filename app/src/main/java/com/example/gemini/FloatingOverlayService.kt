package com.example.gemini

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.IBinder
import android.view.Gravity
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView

class FloatingOverlayService : Service() {

    private lateinit var wm: WindowManager
    private var bubble: View? = null
    private var chat: View? = null
    private lateinit var bubbleParams: WindowManager.LayoutParams
    private lateinit var chatParams: WindowManager.LayoutParams

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        startAsForeground()
        createBubble()
    }

    private fun startAsForeground() {
        val channelId = "floating"
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(channelId, "Floating Assistant", NotificationManager.IMPORTANCE_LOW)
        )
        val notif = Notification.Builder(this, channelId)
            .setContentTitle("Gemini Floating aktif")
            .setContentText("Double-tap bubble untuk membuka")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .build()
        startForeground(1, notif)
    }

    private fun overlayType() = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY

    // ---------- BUBBLE ----------
    private fun createBubble() {
        val size = dp(56)
        val view = TextView(this).apply {
            text = "G"
            textSize = 22f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#6C5CE7"))
            }
        }

        bubbleParams = WindowManager.LayoutParams(
            size, size, overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 0
            y = dp(200)
        }

        val detector = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent) = true
            override fun onDoubleTap(e: MotionEvent): Boolean {
                showChat()
                return true
            }
        })

        val slop = ViewConfiguration.get(this).scaledTouchSlop
        var startX = 0
        var startY = 0
        var touchX = 0f
        var touchY = 0f
        var dragging = false

        view.setOnTouchListener { _, ev ->
            detector.onTouchEvent(ev)
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> {
                    startX = bubbleParams.x
                    startY = bubbleParams.y
                    touchX = ev.rawX
                    touchY = ev.rawY
                    dragging = false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = ev.rawX - touchX
                    val dy = ev.rawY - touchY
                    if (!dragging && (Math.abs(dx) > slop || Math.abs(dy) > slop)) dragging = true
                    if (dragging) {
                        bubbleParams.x = startX + dx.toInt()
                        bubbleParams.y = startY + dy.toInt()
                        wm.updateViewLayout(view, bubbleParams)
                    }
                }
                MotionEvent.ACTION_UP -> {
                    if (dragging) snapToEdge(view)
                }
            }
            true
        }

        bubble = view
        wm.addView(view, bubbleParams)
    }

    private fun snapToEdge(view: View) {
        val screenW = resources.displayMetrics.widthPixels
        val center = bubbleParams.x + bubbleParams.width / 2
        bubbleParams.x = if (center < screenW / 2) 0 else screenW - bubbleParams.width
        wm.updateViewLayout(view, bubbleParams)
    }

    // ---------- CHAT WINDOW ----------
    private fun showChat() {
        if (chat != null) return
        bubble?.visibility = View.GONE

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(12))
            background = GradientDrawable().apply {
                cornerRadius = dp(20).toFloat()
                setColor(Color.parseColor("#E61E1E2E"))
            }
        }

        // Header (bisa digeser)
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val title = TextView(this).apply {
            text = "Gemini Floating"
            setTextColor(Color.WHITE)
            textSize = 16f
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val minimize = TextView(this).apply {
            text = "—"
            setTextColor(Color.WHITE)
            textSize = 22f
            setPadding(dp(12), dp(4), dp(12), dp(4))
            setOnClickListener { hideChat() }
        }
        header.addView(title)
        header.addView(minimize)

        val body = TextView(this).apply {
            text = "Tahap 1 berhasil.\nChat Gemini ditambahkan di tahap 2."
            setTextColor(Color.parseColor("#DDDDDD"))
            setPadding(0, dp(12), 0, dp(12))
        }

        val input = EditText(this).apply {
            hint = "Ketik di sini..."
            setHintTextColor(Color.GRAY)
            setTextColor(Color.WHITE)
        }

        val opacityLabel = TextView(this).apply {
            text = "Transparansi"
            setTextColor(Color.GRAY)
            textSize = 12f
        }
        val seek = SeekBar(this).apply {
            max = 70
            progress = 70
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, u: Boolean) {
                    root.alpha = (30 + p) / 100f
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        }

        root.addView(header)
        root.addView(body)
        root.addView(input)
        root.addView(opacityLabel)
        root.addView(seek)

        chatParams = WindowManager.LayoutParams(
            dp(300), WindowManager.LayoutParams.WRAP_CONTENT, overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(20)
            y = dp(100)
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN
        }

        // Geser jendela lewat header
        var sx = 0
        var sy = 0
        var tx = 0f
        var ty = 0f
        header.setOnTouchListener { _, ev ->
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> {
                    sx = chatParams.x; sy = chatParams.y
                    tx = ev.rawX; ty = ev.rawY
                }
                MotionEvent.ACTION_MOVE -> {
                    chatParams.x = sx + (ev.rawX - tx).toInt()
                    chatParams.y = sy + (ev.rawY - ty).toInt()
                    wm.updateViewLayout(root, chatParams)
                }
            }
            false
        }

        chat = root
        wm.addView(root, chatParams)
        input.requestFocus()
    }

    private fun hideChat() {
        chat?.let { wm.removeView(it) }
        chat = null
        bubble?.visibility = View.VISIBLE
    }

    override fun onDestroy() {
        chat?.let { wm.removeView(it) }
        bubble?.let { wm.removeView(it) }
        super.onDestroy()
    }
}
