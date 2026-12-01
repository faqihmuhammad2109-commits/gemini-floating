package com.example.gemini

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.Gravity
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast

class FloatingOverlayService : Service() {

    private lateinit var wm: WindowManager
    private lateinit var bubbleParams: WindowManager.LayoutParams
    private lateinit var chatParams: WindowManager.LayoutParams
    private var bubble: View? = null
    private var chatView: LinearLayout? = null
    private var chatShown = false
    private lateinit var msgBox: LinearLayout
    private lateinit var scroll: ScrollView
    private lateinit var input: EditText
    private val ui = Handler(Looper.getMainLooper())

    private val colAccent = Color.parseColor("#7C6CFF")
    private val colUser = Color.parseColor("#4D7C6CFF")
    private val colAi = Color.parseColor("#26FFFFFF")
    private val colGlass = Color.parseColor("#B3101018")
    private val colStroke = Color.parseColor("#33FFFFFF")
    private val colText = Color.parseColor("#F2F2F7")
    private val colMuted = Color.parseColor("#9A9AAE")
    private val colError = Color.parseColor("#FF8A8A")

    private var sx = 0
    private var sy = 0
    private var tx = 0f
    private var ty = 0f

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun rounded(color: Int, radiusDp: Int, stroke: Int? = null): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(radiusDp).toFloat()
            setColor(color)
            if (stroke != null) setStroke(dp(1), stroke)
        }

    private fun apiKey(): String =
        getSharedPreferences("gemini_prefs", Context.MODE_PRIVATE).getString("api_key", "") ?: ""

    private fun overlayType() = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY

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

    // ---------- BUBBLE ----------
    private fun createBubble() {
        val size = dp(60)
        val view = TextView(this).apply {
            text = "G"
            textSize = 24f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(colAccent)
                setStroke(dp(2), Color.parseColor("#66FFFFFF"))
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
        if (chatView == null) buildChat()
        if (!chatShown) {
            wm.addView(chatView, chatParams)
            chatShown = true
        }
        bubble?.visibility = View.GONE
        input.requestFocus()
    }

    private fun hideChat() {
        if (chatShown) {
            wm.removeView(chatView)
            chatShown = false
        }
        bubble?.visibility = View.VISIBLE
    }

    private fun buildChat() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = rounded(colGlass, 24, colStroke)
        }

        // Header (bisa digeser)
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val titleCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        titleCol.addView(TextView(this).apply {
            text = "Gemini"
            setTextColor(colText)
            textSize = 17f
            typeface = Typeface.DEFAULT_BOLD
        })
        titleCol.addView(TextView(this).apply {
            text = "Asisten floating"
            setTextColor(colMuted)
            textSize = 11f
        })
        val minimize = TextView(this).apply {
            text = "—"
            setTextColor(colText)
            textSize = 20f
            setPadding(dp(10), 0, dp(6), 0)
            setOnClickListener { hideChat() }
        }
        header.addView(titleCol)
        header.addView(minimize)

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

        // Chip perintah cepat
        val chipRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        listOf(
            "Ringkas" to "Ringkas teks berikut:\n",
            "Terjemahkan" to "Terjemahkan teks berikut (ke Inggris jika sudah Indonesia, sebaliknya ke Indonesia):\n",
            "Jelaskan" to "Jelaskan dengan bahasa sederhana:\n",
            "Perbaiki kode" to "Perbaiki kode berikut dan jelaskan kesalahannya:\n"
        ).forEach { (label, prefix) ->
            chipRow.addView(makeChip(label) {
                input.setText(prefix)
                input.setSelection(prefix.length)
                input.requestFocus()
            })
        }
        val chipScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(chipRow)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(10) }
        }

        // Area pesan
        msgBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(4), 0, dp(4))
        }
        scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            addView(msgBox)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(280)
            ).apply { topMargin = dp(8) }
        }
        addBubble("Halo! Pilih cepat di atas atau ketik pertanyaanmu.", false)

        // Input dan tombol kirim
        input = EditText(this).apply {
            hint = "Tulis sesuatu..."
            setHintTextColor(colMuted)
            setTextColor(colText)
            textSize = 15f
            background = rounded(Color.parseColor("#26FFFFFF"), 18)
            setPadding(dp(14), dp(10), dp(14), dp(10))
            maxLines = 4
            imeOptions = EditorInfo.IME_ACTION_SEND
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val send = TextView(this).apply {
            text = "➤"
            setTextColor(Color.WHITE)
            textSize = 18f
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(colAccent)
            }
            layoutParams = LinearLayout.LayoutParams(dp(46), dp(46)).apply { leftMargin = dp(8) }
            setOnClickListener { sendMessage() }
        }
        input.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEND) {
                sendMessage()
                true
            } else false
        }
        val inputRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(input)
            addView(send)
        }

        // Transparansi (minimal 30%)
        val opacityLabel = TextView(this).apply {
            text = "Transparansi"
            setTextColor(colMuted)
            textSize = 11f
        }
        val seek = SeekBar(this).apply {
            min = 30
            max = 100
            progress = 85
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                    root.alpha = p / 100f
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        }
        root.alpha = 0.85f

        root.addView(header)
        root.addView(chipScroll)
        root.addView(scroll)
        root.addView(inputRow)
        root.addView(opacityLabel)
        root.addView(seek)

        chatParams = WindowManager.LayoutParams(
            dp(330), WindowManager.LayoutParams.WRAP_CONTENT, overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(12)
            y = dp(90)
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN
        }
        chatView = root
    }

    private fun makeChip(label: String, onClick: () -> Unit): TextView =
        TextView(this).apply {
            text = label
            setTextColor(colText)
            textSize = 13f
            setPadding(dp(12), dp(6), dp(12), dp(6))
            background = rounded(colAi, 16, colStroke)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { rightMargin = dp(6) }
            setOnClickListener { onClick() }
        }

    private fun addBubble(msg: String, isUser: Boolean): TextView {
        val tv = TextView(this).apply {
            text = msg
            textSize = 14f
            setTextColor(colText)
            setLineSpacing(dp(2).toFloat(), 1f)
            setPadding(dp(12), dp(9), dp(12), dp(9))
            background = rounded(if (isUser) colUser else colAi, 16)
            maxWidth = dp(250)
            if (!isUser) {
                setOnLongClickListener {
                    val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("gemini", this.text))
                    Toast.makeText(this@FloatingOverlayService, "Disalin", Toast.LENGTH_SHORT).show()
                    true
                }
            }
        }
        msgBox.addView(
            tv,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                gravity = if (isUser) Gravity.END else Gravity.START
                topMargin = dp(6)
            }
        )
        scrollDown()
        return tv
    }

    private fun scrollDown() {
        scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
    }

    private fun sendMessage() {
        val prompt = input.text.toString().trim()
        if (prompt.isEmpty()) return
        val key = apiKey()
        if (key.isEmpty()) {
            addBubble("API Key belum diisi. Buka aplikasi dan simpan key dulu.", false)
                .setTextColor(colError)
            return
        }
        input.setText("")
        addBubble(prompt, true)
        runPrompt(key, prompt)
    }

    private fun runPrompt(key: String, prompt: String) {
        val aiBubble = addBubble("…", false)
        val sb = StringBuilder()

        GeminiRepository.streamChat(
            apiKey = key,
            prompt = prompt,
            onChunk = { chunk ->
                sb.append(chunk)
                ui.post {
                    aiBubble.text = sb.toString()
                    scrollDown()
                }
            },
            onDone = {
                ui.post {
                    if (sb.isEmpty()) aiBubble.text = "(Tidak ada jawaban)"
                    scrollDown()
                }
            },
            onError = { msg ->
                ui.post {
                    aiBubble.text = "⚠ $msg"
                    aiBubble.setTextColor(colError)
                    addRetryChip(key, prompt)
                    scrollDown()
                }
            }
        )
    }

    private fun addRetryChip(key: String, prompt: String) {
        val chip = makeChip("🔄 Coba lagi") {}
        chip.setOnClickListener {
            msgBox.removeView(chip)
            runPrompt(key, prompt)
        }
        msgBox.addView(chip)
        scrollDown()
    }

    override fun onDestroy() {
        if (chatShown) wm.removeView(chatView)
        bubble?.let { wm.removeView(it) }
        super.onDestroy()
    }
}
