package com.kalirajan.myairobo

import android.app.KeyguardManager
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.media.AudioAttributes
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.speech.tts.TextToSpeech
import android.view.Gravity
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import java.util.Locale

class AlarmActivity : AppCompatActivity(), TextToSpeech.OnInitListener {
    private var tts: TextToSpeech? = null
    private var remTitle: String = "சார், ஒரு சின்ன ரிமைண்டர்!"
    private var remLang: String = "ta-IN"
    private val handler = Handler(Looper.getMainLooper())
    private var repeatCount = 0
    private var stopped = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Wake screen & show above lock screen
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

        remTitle = intent.getStringExtra("rem_title") ?: remTitle
        remLang = intent.getStringExtra("rem_lang") ?: remLang

        // Clean Jarvis HUD Alarm Layout (No XML inflation failures)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.parseColor("#050b14"))
            setPadding(64, 96, 64, 96)
        }

        val badge = TextView(this).apply {
            text = "⏰ J.A.R.V.I.S. VOICE REMINDER"
            textSize = 15f
            setTextColor(Color.parseColor("#00f0ff"))
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
        }

        val titleView = TextView(this).apply {
            text = remTitle
            textSize = 26f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(0, 48, 0, 64)
        }

        val stopBtn = Button(this).apply {
            text = "⏹ நிறுத்து / STOP"
            textSize = 18f
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#dc2626"))
            setPadding(64, 36, 64, 36)
            setOnClickListener { stopAndFinish() }
        }

        root.addView(badge)
        root.addView(titleView)
        root.addView(stopBtn)
        setContentView(root)

        vibrateAlert()
        tts = TextToSpeech(this, this)

        // Auto-close after 45 seconds if unattended
        handler.postDelayed({ stopAndFinish() }, 45_000L)
    }

    private fun vibrateAlert() {
        try {
            @Suppress("DEPRECATION")
            val vib = getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vib.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 400, 250, 400, 250, 400), -1))
            } else {
                @Suppress("DEPRECATION")
                vib.vibrate(longArrayOf(0, 400, 250, 400), -1)
            }
        } catch (_: Exception) {}
    }

    override fun onInit(status: Int) {
        if (status != TextToSpeech.SUCCESS || stopped) return
        val hasTamil = remTitle.any { it in '஀'..'௿' }
        val locale = if (hasTamil || remLang.startsWith("ta")) Locale("ta", "IN") else Locale("en", "IN")
        tts?.language = locale
        tts?.setSpeechRate(1.0f)
        tts?.setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
        )
        speakReminderLoop()
    }

    private fun speakReminderLoop() {
        if (stopped || repeatCount >= 3) return
        val spoken = if (remLang.startsWith("ta") || remTitle.any { it in '஀'..'௿' }) {
            "சார், ஒரு முக்கியமான ரிமைண்டர். $remTitle"
        } else {
            "Sir, you have a reminder. $remTitle"
        }
        tts?.speak(spoken, TextToSpeech.QUEUE_FLUSH, null, "robo_alarm_$repeatCount")
        repeatCount++
        if (repeatCount < 3) {
            handler.postDelayed({ speakReminderLoop() }, 6500L)
        }
    }

    private fun stopAndFinish() {
        stopped = true
        handler.removeCallbacksAndMessages(null)
        try { tts?.stop(); tts?.shutdown() } catch (_: Exception) {}
        finish()
    }

    override fun onDestroy() {
        stopped = true
        handler.removeCallbacksAndMessages(null)
        try { tts?.stop(); tts?.shutdown() } catch (_: Exception) {}
        super.onDestroy()
    }
}
