package com.kalirajan.myairobo

import android.app.KeyguardManager
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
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
    private var repeatFallbackRunnable: Runnable? = null

    private var audioManager: AudioManager? = null
    private var origAlarmVol: Int = -1
    private var focusRequest: AudioFocusRequest? = null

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

        remTitle = intent.getStringExtra("rem_title") ?: remTitle
        remLang = intent.getStringExtra("rem_lang") ?: remLang

        boostAlarmAudio()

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

        handler.postDelayed({ stopAndFinish() }, 60_000L)
    }

    private fun boostAlarmAudio() {
        try {
            val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            audioManager = am
            val maxVol = am.getStreamMaxVolume(AudioManager.STREAM_ALARM)
            val curVol = am.getStreamVolume(AudioManager.STREAM_ALARM)
            val targetVol = ((maxVol * 0.92f).toInt()).coerceAtLeast(1)
            if (curVol < targetVol) {
                origAlarmVol = curVol
                am.setStreamVolume(AudioManager.STREAM_ALARM, targetVol, 0)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val attrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
                val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                    .setAudioAttributes(attrs)
                    .build()
                focusRequest = req
                am.requestAudioFocus(req)
            } else {
                @Suppress("DEPRECATION")
                am.requestAudioFocus(null, AudioManager.STREAM_ALARM, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            }
        } catch (_: Exception) {}
    }

    private fun restoreAlarmAudio() {
        try {
            val am = audioManager ?: return
            if (origAlarmVol >= 0) {
                am.setStreamVolume(AudioManager.STREAM_ALARM, origAlarmVol, 0)
                origAlarmVol = -1
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                focusRequest?.let { am.abandonAudioFocusRequest(it) }
                focusRequest = null
            }
        } catch (_: Exception) {}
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
        val hasTamil = remTitle.any { it in '\u0B80'..'\u0BFF' }
        val locale = if (hasTamil || remLang.startsWith("ta")) Locale("ta", "IN") else Locale("en", "IN")
        tts?.language = locale
        tts?.setSpeechRate(0.95f)
        tts?.setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
        )
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            override fun onDone(utteranceId: String?) {
                handler.post { scheduleNextRepeat(1200L) }
            }
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                handler.post { scheduleNextRepeat(1500L) }
            }
            override fun onError(utteranceId: String?, errorCode: Int) {
                handler.post { scheduleNextRepeat(1500L) }
            }
        })
        speakReminderLoop()
    }

    private fun buildNaturalReminderSpeech(): String {
        val cal = java.util.Calendar.getInstance()
        val hr12 = cal.get(java.util.Calendar.HOUR).let { if (it == 0) 12 else it }
        val min = cal.get(java.util.Calendar.MINUTE)
        val isAmma = remTitle.contains("அம்மா:")
        val cleanTitle = remTitle.replace(Regex("^💊\\s*அம்மா:\\s*"), "").trim()
        val isTa = remLang.startsWith("ta") || cleanTitle.any { it in '\u0B80'..'\u0BFF' }
        return if (isTa) {
            val timePart = if (min == 0) "இப்போ $hr12 மணி ஆகிடுச்சு." else "இப்போ $hr12 மணி $min நிமிஷம் ஆகிடுச்சு."
            val who = if (isAmma) "அம்மா" else "காளி சார்"
            "$who, $timePart $cleanTitle"
        } else {
            val timePart = if (min == 0) "it is $hr12 o'clock now." else "it is $hr12 $min now."
            "Kali Sir, $timePart $cleanTitle"
        }
    }

    private fun scheduleNextRepeat(delayMs: Long) {
        repeatFallbackRunnable?.let { handler.removeCallbacks(it) }
        repeatFallbackRunnable = null
        if (stopped || repeatCount >= 3) return
        val nextRun = Runnable { speakReminderLoop() }
        repeatFallbackRunnable = nextRun
        handler.postDelayed(nextRun, delayMs)
    }

    private fun speakReminderLoop() {
        repeatFallbackRunnable?.let { handler.removeCallbacks(it) }
        repeatFallbackRunnable = null
        if (stopped || repeatCount >= 3) return
        val spoken = buildNaturalReminderSpeech()
        val params = Bundle().apply {
            putInt(TextToSpeech.Engine.KEY_PARAM_STREAM, AudioManager.STREAM_ALARM)
            putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f)
        }
        val uttId = "robo_alarm_$repeatCount"
        repeatCount++
        val res = tts?.speak(spoken, TextToSpeech.QUEUE_FLUSH, params, uttId)
        if (res != TextToSpeech.SUCCESS) {
            scheduleNextRepeat(2000L)
        } else if (repeatCount < 3) {
            // Safety fallback only if the TTS engine fails to emit onDone
            val fallback = Runnable { speakReminderLoop() }
            repeatFallbackRunnable = fallback
            handler.postDelayed(fallback, 16_000L)
        }
    }

    private fun stopAndFinish() {
        stopped = true
        handler.removeCallbacksAndMessages(null)
        try { tts?.stop(); tts?.shutdown() } catch (_: Exception) {}
        restoreAlarmAudio()
        finish()
    }

    override fun onDestroy() {
        stopped = true
        handler.removeCallbacksAndMessages(null)
        try { tts?.stop(); tts?.shutdown() } catch (_: Exception) {}
        restoreAlarmAudio()
        super.onDestroy()
    }
}
