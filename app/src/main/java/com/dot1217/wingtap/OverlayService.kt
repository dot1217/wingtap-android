package com.dot1217.wingtap

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat

class OverlayService : Service() {

    companion object {
        private const val CHANNEL_ID = "wingtap_overlay"
        private const val NOTIF_ID = 1201

        @Volatile
        var instance: OverlayService? = null
            private set

        fun isRunning(): Boolean = instance != null
    }

    private lateinit var wm: WindowManager
    private var barView: View? = null
    private var barParams: WindowManager.LayoutParams? = null
    private var panelView: View? = null

    private var statusTv: TextView? = null
    private var commandEt: EditText? = null
    private var modeTv: TextView? = null
    private var micTv: TextView? = null

    private var speech: SpeechRecognizer? = null
    private var listening = false

    private val main = Handler(Looper.getMainLooper())

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        instance = this
        wm = getSystemService(WindowManager::class.java)
        createChannel()
        startForegroundCompat()
        CommandProcessor.statusListener = { msg -> setStatus(msg) }
        CommandProcessor.summaryListener = { title, body -> showPanel(title, body) }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (barView == null) showBar()
        return START_NOT_STICKY
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val p = barParams ?: return
        val v = barView ?: return
        p.width = (resources.displayMetrics.widthPixels - dp(12)).coerceAtLeast(dp(200))
        p.x = dp(6)
        try {
            wm.updateViewLayout(v, p)
        } catch (_: Exception) {
        }
    }

    override fun onDestroy() {
        CommandProcessor.statusListener = null
        CommandProcessor.summaryListener = null
        stopListening()
        try {
            speech?.destroy()
        } catch (_: Exception) {
        }
        speech = null
        hidePanel()
        try {
            barView?.let { wm.removeView(it) }
        } catch (_: Exception) {
        }
        barView = null
        instance = null
        super.onDestroy()
    }

    // ------------------------------------------------------------------
    // 포그라운드 서비스
    // ------------------------------------------------------------------

    private fun createChannel() {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            val ch = NotificationChannel(CHANNEL_ID, "WingTap 플로팅 바", NotificationManager.IMPORTANCE_LOW)
            ch.description = "플로팅 조종 바가 켜져 있는 동안 표시됩니다"
            nm.createNotificationChannel(ch)
        }
    }

    private fun startForegroundCompat() {
        val pi = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notif = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("WingTap 실행 중")
            .setContentText("플로팅 바에서 말하거나 입력해서 폰을 조종하세요")
            .setContentIntent(pi)
            .setOngoing(true)
            .build()
        val type = if (Build.VERSION.SDK_INT >= 34) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE or ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        }
        try {
            ServiceCompat.startForeground(this, NOTIF_ID, notif, type)
        } catch (_: Exception) {
            try {
                ServiceCompat.startForeground(this, NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } catch (_: Exception) {
            }
        }
    }

    // ------------------------------------------------------------------
    // 플로팅 컨트롤 바
    // ------------------------------------------------------------------

    @SuppressLint("ClickableViewAccessibility", "InflateParams")
    private fun showBar() {
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return
        }
        val view = LayoutInflater.from(this).inflate(R.layout.overlay_bar, null)
        val screenW = resources.displayMetrics.widthPixels
        val params = WindowManager.LayoutParams(
            (screenW - dp(12)).coerceAtLeast(dp(200)),
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(6)
            y = dp(86)
        }

        statusTv = view.findViewById(R.id.tvStatus)
        commandEt = view.findViewById(R.id.etCommand)
        modeTv = view.findViewById(R.id.tvMode)
        micTv = view.findViewById(R.id.tvMic)

        val dragTv = view.findViewById<TextView>(R.id.tvDrag)
        val runTv = view.findViewById<TextView>(R.id.tvRun)
        val stopTv = view.findViewById<TextView>(R.id.tvStop)
        val hideTv = view.findViewById<TextView>(R.id.tvHide)

        fun refreshMode() {
            val ai = Prefs.isGeminiMode(this)
            modeTv?.text = if (ai) "🤖 AI" else "⚡ 기본"
        }
        refreshMode()

        modeTv?.setOnClickListener {
            val next = !Prefs.isGeminiMode(this)
            Prefs.setGeminiMode(this, next)
            refreshMode()
            if (next) {
                if (Prefs.getApiKey(this).isBlank()) {
                    setStatus("🔑 AI 모드에는 Gemini · Groq · OpenRouter · OpenAI 키가 필요해요. WingTap 앱에서 키를 넣어 주세요")
                } else {
                    setStatus("🤖 AI 모드: 화면을 캡처해서 ${GeminiClient.engineName(Prefs.getApiKey(this))}가 보고 눌러 줘요")
                }
            } else {
                setStatus("⚡ 기본 모드: 앱 실행·뒤로·스크롤·입력을 바로 해요")
            }
        }

        micTv?.setOnClickListener { toggleVoice() }
        runTv.setOnClickListener { runTyped() }
        stopTv.setOnClickListener {
            stopListening()
            CommandProcessor.stop()
            setStatus("⏹ 멈췄어요")
        }
        hideTv.setOnClickListener { stopSelf() }

        commandEt?.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE || actionId == EditorInfo.IME_ACTION_SEND || actionId == EditorInfo.IME_ACTION_GO) {
                runTyped()
                true
            } else {
                false
            }
        }

        commandEt?.setOnTouchListener { v, event ->
            if (event.action == MotionEvent.ACTION_UP) {
                setBarFocusable(true)
                v.postDelayed({
                    try {
                        v.requestFocus()
                        val imm = getSystemService(InputMethodManager::class.java)
                        imm?.showSoftInput(v, InputMethodManager.SHOW_IMPLICIT)
                    } catch (_: Exception) {
                    }
                }, 80)
            }
            false
        }

        commandEt?.setOnFocusChangeListener { _, hasFocus ->
            if (!hasFocus) setBarFocusable(false)
        }

        var downY = 0f
        var startY = 0
        dragTv.setOnTouchListener { _, event ->
            val p = barParams ?: return@setOnTouchListener false
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    downY = event.rawY
                    startY = p.y
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val maxY = resources.displayMetrics.heightPixels - dp(80)
                    p.y = (startY + (event.rawY - downY).toInt()).coerceIn(0, maxY.coerceAtLeast(0))
                    try {
                        wm.updateViewLayout(view, p)
                    } catch (_: Exception) {
                    }
                    true
                }
                else -> true
            }
        }

        try {
            wm.addView(view, params)
            barView = view
            barParams = params
        } catch (_: Exception) {
            stopSelf()
        }
    }

    private fun setStatus(msg: String) {
        val text = msg.replace("\n", " · ")
        if (Looper.myLooper() == Looper.getMainLooper()) {
            statusTv?.text = text
        } else {
            main.post { statusTv?.text = text }
        }
    }

    private fun setBarFocusable(focusable: Boolean) {
        val p = barParams ?: return
        val v = barView ?: return
        val base = p.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE.inv()
        p.flags = if (focusable) base else (base or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
        try {
            wm.updateViewLayout(v, p)
        } catch (_: Exception) {
        }
        if (!focusable) {
            try {
                val imm = getSystemService(InputMethodManager::class.java)
                imm?.hideSoftInputFromWindow(v.windowToken, 0)
            } catch (_: Exception) {
            }
            v.clearFocus()
        }
    }

    private fun runTyped() {
        val text = commandEt?.text?.toString()?.trim().orEmpty()
        if (text.isEmpty()) {
            setStatus("🎤 마이크를 누르거나 할 일을 입력해 주세요")
            return
        }
        commandEt?.setText("")
        setBarFocusable(false)
        dispatch(text)
    }

    private fun dispatch(text: String) {
        CommandProcessor.run(this, text, Prefs.isGeminiMode(this))
    }

    // ------------------------------------------------------------------
    // 음성 인식 (Android 내장 무료 SpeechRecognizer, ko-KR)
    // ------------------------------------------------------------------

    private fun toggleVoice() {
        if (listening) {
            stopListening()
            setStatus("🎤 듣기를 멈췄어요")
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            setStatus("🎤 이 폰에서 음성 인식을 쓸 수 없어요. 글씨로 입력해 주세요")
            return
        }
        if (ContextCompat.checkSelfPermission(this, android.Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            setStatus("🎤 마이크 권한이 필요해요. WingTap 앱 > '마이크·알림 권한 허용하기'를 눌러 주세요")
            return
        }
        startListening()
    }

    private fun stopListening() {
        listening = false
        try {
            speech?.cancel()
        } catch (_: Exception) {
        }
        micTv?.alpha = 1f
    }

    private fun setListeningUi(on: Boolean) {
        listening = on
        micTv?.alpha = if (on) 0.5f else 1f
    }

    private fun startListening() {
        stopListening()
        val sr = try {
            speech ?: SpeechRecognizer.createSpeechRecognizer(this).also { speech = it }
        } catch (_: Exception) {
            setStatus("🎤 음성 인식기를 만들지 못했어요")
            return
        }
        sr.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                setListeningUi(true)
                setStatus("🎤 듣는 중… 말해 주세요")
            }

            override fun onBeginningOfSpeech() {
            }

            override fun onRmsChanged(rmsdB: Float) {
            }

            override fun onBufferReceived(buffer: ByteArray?) {
            }

            override fun onEndOfSpeech() {
                setStatus("🎧 알아듣는 중…")
            }

            override fun onError(error: Int) {
                setListeningUi(false)
                setStatus("🎤 " + speechErrorText(error))
            }

            override fun onResults(results: Bundle?) {
                setListeningUi(false)
                val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                if (text.isBlank()) {
                    setStatus("🎤 아무 말도 못 들었어요. 다시 해볼래요?")
                    return
                }
                commandEt?.setText(text)
                setStatus("🎤 \"$text\"")
                dispatch(text)
            }

            override fun onPartialResults(partialResults: Bundle?) {
                val p = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                if (p.isNotBlank()) setStatus("🎤 $p")
            }

            override fun onEvent(eventType: Int, params: Bundle?) {
            }
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ko-KR")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "ko-KR")
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, packageName)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        }
        try {
            sr.startListening(intent)
            setListeningUi(true)
            setStatus("🎤 듣는 중… 말해 주세요")
        } catch (_: Exception) {
            setStatus("🎤 음성 인식을 시작하지 못했어요")
        }
    }

    private fun speechErrorText(error: Int): String = when (error) {
        SpeechRecognizer.ERROR_NO_MATCH -> "잘 못 알아들었어요. 다시 말해 볼래요?"
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "소리가 안 들렸어요. 다시 말해 볼래요?"
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "마이크 권한이 필요해요"
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "음성 인식기가 바빠요. 잠시 후에 다시"
        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "음성 인식에 인터넷이 필요해요"
        SpeechRecognizer.ERROR_AUDIO -> "마이크를 읽지 못했어요"
        else -> "음성 인식 오류($error). 다시 해볼래요?"
    }

    // ------------------------------------------------------------------
    // 요약 · 예약 알림 결과 카드 (다른 앱 위에 뜨는 패널)
    // ------------------------------------------------------------------

    fun showPanel(title: String, body: String) {
        main.post {
            try {
                hidePanel()
                val container = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(18), dp(16), dp(18), dp(14))
                    background = ContextCompat.getDrawable(this@OverlayService, R.drawable.bg_card)
                }
                val titleTv = TextView(this).apply {
                    text = title
                    textSize = 17f
                    setTextColor(Color.parseColor("#101828"))
                    setTypeface(typeface, Typeface.BOLD)
                }
                val bodyTv = TextView(this).apply {
                    text = body
                    textSize = 14f
                    setTextColor(Color.parseColor("#182230"))
                    setLineSpacing(dp(3).toFloat(), 1f)
                    setTextIsSelectable(false)
                }
                val scroll = ScrollView(this).apply {
                    addView(bodyTv)
                    isVerticalScrollBarEnabled = true
                }
                val close = TextView(this).apply {
                    text = "닫기"
                    textSize = 15f
                    gravity = Gravity.CENTER
                    setTextColor(Color.parseColor("#101828"))
                    setTypeface(typeface, Typeface.BOLD)
                    setPadding(dp(10), dp(10), dp(10), dp(10))
                    background = ContextCompat.getDrawable(this@OverlayService, R.drawable.bg_pill)
                    backgroundTintList = ContextCompat.getColorStateList(this@OverlayService, R.color.wing_mint)
                    setOnClickListener { hidePanel() }
                }
                container.addView(titleTv)
                container.addView(
                    scroll,
                    LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f).apply {
                        topMargin = dp(8)
                    }
                )
                container.addView(
                    close,
                    LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                        topMargin = dp(10)
                    }
                )
                val params = WindowManager.LayoutParams(
                    (resources.displayMetrics.widthPixels * 0.9f).toInt(),
                    (resources.displayMetrics.heightPixels * 0.62f).toInt(),
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                    PixelFormat.TRANSLUCENT
                ).apply {
                    gravity = Gravity.CENTER
                }
                wm.addView(container, params)
                panelView = container
            } catch (_: Exception) {
            }
        }
    }

    private fun hidePanel() {
        try {
            panelView?.let { wm.removeView(it) }
        } catch (_: Exception) {
        }
        panelView = null
    }
}
