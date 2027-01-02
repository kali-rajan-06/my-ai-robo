package com.kalirajan.myairobo

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.Gravity
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

class JarvisCallActivity : AppCompatActivity() {
    private var ringtone: Ringtone? = null
    private var vibrator: Vibrator? = null
    private val handler = Handler(Looper.getMainLooper())
    private var callTopic: String = "வணக்கம் சார், உங்களிடம் பேச வேண்டும்!"
    private var callLang: String = "ta-IN"
    private var callerLabel: String = "J.A.R.V.I.S."
    private var closed = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val km = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
            try { km.requestDismissKeyguard(this, null) } catch (_: Exception) {}
        }

        callTopic = intent.getStringExtra("call_topic")
            ?: intent.getStringExtra("rem_title")
            ?: callTopic
        callLang = intent.getStringExtra("call_lang")
            ?: intent.getStringExtra("rem_lang")
            ?: callLang
        callerLabel = intent.getStringExtra("caller_label") ?: "J.A.R.V.I.S."

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setBackgroundColor(Color.parseColor("#040914"))
            setPadding(64, 150, 64, 110)
        }

        val statusLabel = TextView(this).apply {
            text = "📞 INCOMING AI CALL"
            textSize = 14f
            letterSpacing = 0.14f
            setTextColor(Color.parseColor("#22d3ee"))
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
        }

        val avatarCircle = TextView(this).apply {
            text = if (callerLabel == "J.A.R.V.I.S.") "🤖" else "📢"
            textSize = 62f
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#0b1a2e"))
                setStroke(8, Color.parseColor("#00f0ff"))
            }
            val size = (160 * resources.displayMetrics.density).toInt()
            layoutParams = LinearLayout.LayoutParams(size, size).apply {
                topMargin = 56
                bottomMargin = 42
            }
        }

        val nameView = TextView(this).apply {
            text = callerLabel
            textSize = 30f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
        }

        val topicView = TextView(this).apply {
            text = callTopic
            textSize = 18f
            setTextColor(Color.parseColor("#cbd5e1"))
            gravity = Gravity.CENTER
            setPadding(24, 28, 24, 0)
        }

        val spacer = android.view.View(this).apply {
            layoutParams = LinearLayout.LayoutParams(1, 0, 1f)
        }

        val snoozeBtn = Button(this).apply {
            text = "⏰ 5 நிமிடம் கழித்து Call"
            textSize = 15f
            isAllCaps = false
            setTextColor(Color.parseColor("#e2e8f0"))
            background = GradientDrawable().apply {
                cornerRadius = 48f
                setColor(Color.parseColor("#1e293b"))
                setStroke(2, Color.parseColor("#475569"))
            }
            setPadding(48, 22, 48, 22)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 44 }
            setOnClickListener { snoozeFiveMins() }
        }

        val btnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        val declineBtn = Button(this).apply {
            text = "✕ Decline"
            textSize = 17f
            isAllCaps = false
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            background = GradientDrawable().apply {
                cornerRadius = 999f
                setColor(Color.parseColor("#dc2626"))
            }
            val w = (140 * resources.displayMetrics.density).toInt()
            val h = (64 * resources.displayMetrics.density).toInt()
            layoutParams = LinearLayout.LayoutParams(w, h).apply { rightMargin = 40 }
            setOnClickListener { declineAndClose() }
        }

        val acceptBtn = Button(this).apply {
            text = "📞 Accept"
            textSize = 17f
            isAllCaps = false
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            background = GradientDrawable().apply {
                cornerRadius = 999f
                setColor(Color.parseColor("#16a34a"))
            }
            val w = (140 * resources.displayMetrics.density).toInt()
            val h = (64 * resources.displayMetrics.density).toInt()
            layoutParams = LinearLayout.LayoutParams(w, h)
            setOnClickListener { acceptAndOpenMain() }
        }

        btnRow.addView(declineBtn)
        btnRow.addView(acceptBtn)

        root.addView(statusLabel)
        root.addView(avatarCircle)
        root.addView(nameView)
        root.addView(topicView)
        root.addView(spacer)
        root.addView(snoozeBtn)
        root.addView(btnRow)
        setContentView(root)

        startRinging()
        handler.postDelayed({ declineAndClose() }, 45_000L)
    }

    private fun startRinging() {
        try {
            val ringUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            val rt = RingtoneManager.getRingtone(applicationContext, ringUri)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                rt?.isLooping = true
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                rt?.audioAttributes = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            }
            rt?.play()
            ringtone = rt
        } catch (_: Exception) {}

        try {
            @Suppress("DEPRECATION")
            val vib = getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            vibrator = vib
            val pattern = longArrayOf(0, 700, 500, 700, 500)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vib.vibrate(VibrationEffect.createWaveform(pattern, 0))
            } else {
                @Suppress("DEPRECATION")
                vib.vibrate(pattern, 0)
            }
        } catch (_: Exception) {}
    }

    private fun stopRinging() {
        try { ringtone?.stop() } catch (_: Exception) {}
        ringtone = null
        try { vibrator?.cancel() } catch (_: Exception) {}
        vibrator = null
    }

    private fun acceptAndOpenMain() {
        if (closed) return
        closed = true
        handler.removeCallbacksAndMessages(null)
        stopRinging()

        val openMain = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("start_jarvis_call", true)
            putExtra("call_topic", callTopic)
            putExtra("call_lang", callLang)
            putExtra("caller_label", callerLabel)
        }
        try { startActivity(openMain) } catch (_: Exception) {}
        finish()
    }

    private fun snoozeFiveMins() {
        if (closed) return
        closed = true
        handler.removeCallbacksAndMessages(null)
        stopRinging()
        val id = "call_snooze_${System.currentTimeMillis()}"
        val triggerAt = System.currentTimeMillis() + 5L * 60L * 1000L
        ReminderStorage.schedule(applicationContext, id, triggerAt, callTopic, callLang, true)
        finish()
    }

    private fun declineAndClose() {
        if (closed) return
        closed = true
        handler.removeCallbacksAndMessages(null)
        stopRinging()
        finish()
    }

    override fun onDestroy() {
        closed = true
        handler.removeCallbacksAndMessages(null)
        stopRinging()
        super.onDestroy()
    }
}
