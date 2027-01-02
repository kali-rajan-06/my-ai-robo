package com.kalirajan.myairobo

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale
import android.webkit.GeolocationPermissions
import android.webkit.JavascriptInterface
import android.webkit.PermissionRequest
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import android.app.SearchManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.provider.MediaStore
import android.view.KeyEvent
import android.view.WindowManager
import kotlin.math.abs
import kotlin.math.sqrt
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import org.json.JSONObject

class MainActivity : AppCompatActivity(), SensorEventListener {

    companion object {
        @Volatile
        var isForegroundActive: Boolean = false
        @Volatile var pendingCallTopic: String = ""
        @Volatile var pendingCallCaller: String = "J.A.R.V.I.S."
        @Volatile var preferredVoiceGender: String = "auto"
    }
    private lateinit var webView: WebView
    private val appUrl = "https://kali-rajan-06.github.io/my-ai-robo/"
    private var filePathCallback: ValueCallback<Array<Uri>>? = null
    private var speechRecognizer: SpeechRecognizer? = null
    private var nativeTts: TextToSpeech? = null
    private var nativeTtsReady = false
    private var activeVoiceLang: String = "ta-IN"
    private var activeVoicePauseMs: Long = 2200L
    private var isRobotFullscreen: Boolean = false
    private var keepScreenOnFlag: Boolean = false
    private var sensorManager: SensorManager? = null
    private var accelSensor: Sensor? = null
    private var proxSensor: Sensor? = null
    private var lightSensor: Sensor? = null
    private var gestureWakeEnabled: Boolean = false
    private var lastGestureWakeMs: Long = 0L
    private var baselineLux: Float = -1f
    private var lightDropMs: Long = 0L

    private var fallbackTriedForTurn: Boolean = false

    private val fileChooserLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val cb = filePathCallback
        filePathCallback = null
        if (cb == null) return@registerForActivityResult
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            val dataUri = result.data?.data
            if (dataUri != null) {
                cb.onReceiveValue(arrayOf(dataUri))
            } else {
                cb.onReceiveValue(null)
            }
        } else {
            cb.onReceiveValue(null)
        }
    }

    private val speechActivityLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            val matches = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            val text = matches?.firstOrNull()?.trim() ?: ""
            if (text.isNotEmpty()) {
                evalJs("window.__onNativeSpeechResult && window.__onNativeSpeechResult(${JSONObject.quote(text)}, true)")
            } else {
                evalJs("window.__onNativeSpeechError && window.__onNativeSpeechError('no-speech')")
            }
        } else {
            evalJs("window.__onNativeSpeechError && window.__onNativeSpeechError('no-speech')")
        }
    }

    private fun launchSystemVoicePopup(lang: String) {
        runOnUiThread {
            try {
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, if (lang.isNotBlank()) lang else "ta-IN")
                    putExtra(RecognizerIntent.EXTRA_PROMPT, if (lang.startsWith("ta")) "பேசுங்க சார்..." else "Speak now Sir...")
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                    putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, packageName)
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, activeVoicePauseMs)
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, activeVoicePauseMs)
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 1500L)
                }
                speechActivityLauncher.launch(intent)
            } catch (_: Exception) {
                evalJs("window.__onNativeSpeechError && window.__onNativeSpeechError('unavailable')")
            }
        }
    }

    private fun evalJs(call: String) {
        runOnUiThread {
            if (this::webView.isInitialized) {
                webView.evaluateJavascript(call, null)
            }
        }
    }

    private fun startNativeRecognition(lang: String, pauseMs: Int = 2200) {
        runOnUiThread {
            activeVoiceLang = if (lang.isNotBlank()) lang else "ta-IN"
            activeVoicePauseMs = pauseMs.coerceIn(1000, 5000).toLong()
            fallbackTriedForTurn = false

            if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.RECORD_AUDIO), 101)
                evalJs("window.__onNativeSpeechError && window.__onNativeSpeechError('not-allowed')")
                return@runOnUiThread
            }

            if (!SpeechRecognizer.isRecognitionAvailable(this)) {
                launchSystemVoicePopup(activeVoiceLang)
                return@runOnUiThread
            }
            try {
                speechRecognizer?.destroy()
                speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
                    setRecognitionListener(object : RecognitionListener {
                        override fun onReadyForSpeech(params: Bundle?) {
                            evalJs("window.__onNativeSpeechStart && window.__onNativeSpeechStart()")
                        }
                        override fun onBeginningOfSpeech() {}
                        override fun onRmsChanged(rmsdB: Float) {}
                        override fun onBufferReceived(buffer: ByteArray?) {}
                        override fun onEndOfSpeech() {}
                        override fun onError(error: Int) {
                            // error 11 = ERROR_SERVER_DISCONNECTED (common on Android 12+ background SpeechRecognizer)
                            val shouldFallback = !fallbackTriedForTurn && error in listOf(
                                11, // ERROR_SERVER_DISCONNECTED
                                SpeechRecognizer.ERROR_SERVER,
                                SpeechRecognizer.ERROR_RECOGNIZER_BUSY,
                                SpeechRecognizer.ERROR_CLIENT
                            )
                            if (shouldFallback) {
                                fallbackTriedForTurn = true
                                try { speechRecognizer?.destroy() } catch (_: Exception) {}
                                speechRecognizer = null
                                launchSystemVoicePopup(activeVoiceLang)
                                return
                            }
                            val code = when (error) {
                                SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "no-speech"
                                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "not-allowed"
                                SpeechRecognizer.ERROR_AUDIO -> "audio-capture"
                                SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "network"
                                SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "busy"
                                11 -> "server-disconnected"
                                else -> "error-$error"
                            }
                            evalJs("window.__onNativeSpeechError && window.__onNativeSpeechError(${JSONObject.quote(code)})")
                        }
                        override fun onResults(results: Bundle?) {
                            val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            val text = matches?.firstOrNull() ?: ""
                            evalJs("window.__onNativeSpeechResult && window.__onNativeSpeechResult(${JSONObject.quote(text)}, true)")
                        }
                        override fun onPartialResults(partialResults: Bundle?) {
                            val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            val text = matches?.firstOrNull() ?: ""
                            if (text.isNotEmpty()) {
                                evalJs("window.__onNativeSpeechResult && window.__onNativeSpeechResult(${JSONObject.quote(text)}, false)")
                            }
                        }
                        override fun onEvent(eventType: Int, params: Bundle?) {}
                    })
                }
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, activeVoiceLang)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, activeVoiceLang)
                    putExtra(RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE, false)
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                    putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, packageName)
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, activeVoicePauseMs)
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, activeVoicePauseMs)
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 1500L)
                }
                speechRecognizer?.startListening(intent)
            } catch (_: Exception) {
                launchSystemVoicePopup(activeVoiceLang)
            }
        }
    }

    private fun stopNativeRecognition() {
        runOnUiThread {
            try {
                speechRecognizer?.stopListening()
                speechRecognizer?.cancel()
            } catch (_: Exception) {}
        }
    }

    inner class AndroidRoboBridge {
        @JavascriptInterface
        fun isNativeApp(): Boolean = true

        @JavascriptInterface
        fun scheduleReminder(id: String, triggerAtMillis: Long, title: String, lang: String) {
            ReminderStorage.schedule(applicationContext, id, triggerAtMillis, title, lang, false)
        }

        @JavascriptInterface
        fun scheduleJarvisCall(id: String, triggerAtMillis: Long, topic: String, lang: String) {
            ReminderStorage.schedule(applicationContext, id, triggerAtMillis, topic, lang, true)
        }

        @JavascriptInterface
        fun triggerInstantJarvisCall(topic: String, lang: String) {
            runOnUiThread {
                try {
                    val callIntent = Intent(this@MainActivity, JarvisCallActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                            Intent.FLAG_ACTIVITY_SINGLE_TOP or
                            Intent.FLAG_ACTIVITY_CLEAR_TOP
                        putExtra("call_topic", topic.ifBlank { "வணக்கம் சார், பேசலாமா?" })
                        putExtra("call_lang", lang.ifBlank { "ta-IN" })
                        putExtra("caller_label", "J.A.R.V.I.S.")
                    }
                    startActivity(callIntent)
                } catch (_: Exception) {}
            }
        }

        @JavascriptInterface
        fun consumePendingJarvisCall(): String {
            val t = pendingCallTopic
            if (t.isBlank()) return ""
            val c = pendingCallCaller
            pendingCallTopic = ""
            pendingCallCaller = "J.A.R.V.I.S."
            return org.json.JSONObject().apply {
                put("topic", t)
                put("caller", c)
            }.toString()
        }

        @JavascriptInterface
        fun cancelReminder(id: String) {
            ReminderStorage.cancel(applicationContext, id)
        }

        @JavascriptInterface
        fun startVoiceInput(lang: String) {
            startNativeRecognition(lang, 2200)
        }

        @JavascriptInterface
        fun startVoiceInputWithPause(lang: String, pauseMs: Int) {
            startNativeRecognition(lang, pauseMs)
        }

        @JavascriptInterface
        fun setFullscreen(enabled: Boolean) {
            isRobotFullscreen = enabled
            runOnUiThread {
                try {
                    WindowCompat.setDecorFitsSystemWindows(window, !enabled)
                    val controller = WindowInsetsControllerCompat(window, window.decorView)
                    if (enabled) {
                        controller.systemBarsBehavior =
                            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                        controller.hide(WindowInsetsCompat.Type.systemBars())
                    } else {
                        controller.show(WindowInsetsCompat.Type.systemBars())
                    }
                    if (isRobotFullscreen || keepScreenOnFlag) {
                        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    } else {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    }
                } catch (_: Exception) {}
            }
        }

        @JavascriptInterface
        fun stopVoiceInput() {
            stopNativeRecognition()
        }

        @JavascriptInterface
        fun setPreferredVoiceGender(gender: String) {
            val g = gender.lowercase().trim()
            preferredVoiceGender = if (g == "female" || g == "male") g else "auto"
        }

        private fun applyPreferredTtsVoice(tts: TextToSpeech, locale: Locale) {
            try {
                if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.LOLLIPOP) return
                val voices = tts.voices ?: return
                val langPrefix = locale.language.lowercase()
                val sameLang = voices.filter { it.locale?.language?.lowercase() == langPrefix }
                if (sameLang.isEmpty()) return

                val chosen = if (preferredVoiceGender == "female") {
                    val femaleCandidates = sameLang.filter { v ->
                        val n = v.name.lowercase()
                        n.contains("female") || n.contains("woman") || n.contains("-tac-") ||
                            n.contains("-taa-") || n.contains("-tbd-") || n.contains("en-in-x-enc") ||
                            n.contains("en-in-x-ene") || n.contains("samantha") || n.contains("priya")
                    }
                    val pool = if (femaleCandidates.isNotEmpty()) femaleCandidates else sameLang
                    pool.maxByOrNull { v ->
                        var score = v.quality
                        if (!v.isNetworkConnectionRequired) score += 20
                        if (v.locale?.country?.equals("IN", ignoreCase = true) == true) score += 50
                        score
                    }
                } else {
                    null
                }
                if (chosen != null) {
                    tts.voice = chosen
                } else {
                    tts.defaultVoice?.let { defVoice ->
                        if (defVoice.locale?.language?.lowercase() == langPrefix) {
                            tts.voice = defVoice
                        } else {
                            sameLang.firstOrNull()?.let { tts.voice = it }
                        }
                    } ?: run {
                        sameLang.firstOrNull()?.let { tts.voice = it }
                    }
                }
            } catch (_: Exception) {}
        }

        @JavascriptInterface
        fun speakText(text: String, lang: String, rate: Float, pitch: Float) {
            runOnUiThread {
                if (!nativeTtsReady || nativeTts == null || text.isBlank()) {
                    evalJs("window.__onNativeTtsDone && window.__onNativeTtsDone()")
                    return@runOnUiThread
                }
                try {
                    val locale = if (lang.startsWith("ta")) Locale("ta", "IN") else Locale("en", "IN")
                    nativeTts?.language = locale
                    nativeTts?.let { applyPreferredTtsVoice(it, locale) }
                    nativeTts?.setSpeechRate(rate.coerceIn(0.6f, 1.6f))
                    nativeTts?.setPitch(pitch.coerceIn(0.6f, 2.0f))
                    val safeText = if (text.length > 3800) text.substring(0, 3800) else text
                    val res = nativeTts?.speak(safeText, TextToSpeech.QUEUE_FLUSH, null, "robo_tts_${System.currentTimeMillis()}")
                    if (res != TextToSpeech.SUCCESS) {
                        evalJs("window.__onNativeTtsDone && window.__onNativeTtsDone()")
                    }
                } catch (_: Exception) {
                    evalJs("window.__onNativeTtsDone && window.__onNativeTtsDone()")
                }
            }
        }

        @JavascriptInterface
        fun stopSpeech() {
            runOnUiThread {
                try { nativeTts?.stop() } catch (_: Exception) {}
            }
        }

        @JavascriptInterface
        fun openExternalUrl(url: String) {
            runOnUiThread {
                try {
                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                    startActivity(intent)
                } catch (_: Exception) {}
            }
        }

        @JavascriptInterface
        fun playMusic(query: String) {
            runOnUiThread {
                val q = query.trim()
                if (q.isEmpty()) return@runOnUiThread
                val ytMusicPkg = "com.google.android.apps.youtube.music"
                val ytPkg = "com.google.android.youtube"
                val candidates = listOf(ytMusicPkg, ytPkg, null)
                for (pkg in candidates) {
                    try {
                        if (pkg != null && packageManager.getLaunchIntentForPackage(pkg) == null) continue
                        val intent = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).apply {
                            putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*")
                            putExtra(SearchManager.QUERY, q)
                            putExtra(Intent.EXTRA_TEXT, q)
                            if (pkg != null) setPackage(pkg)
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK
                        }
                        startActivity(intent)
                        return@runOnUiThread
                    } catch (_: Exception) {}
                }
                try {
                    val url = "https://www.youtube.com/results?search_query=" + Uri.encode(q)
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                } catch (_: Exception) {}
            }
        }

        @JavascriptInterface
        fun mediaControl(action: String) {
            runOnUiThread {
                try {
                    val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
                    val code = when (action.lowercase()) {
                        "pause" -> KeyEvent.KEYCODE_MEDIA_PAUSE
                        "play", "resume" -> KeyEvent.KEYCODE_MEDIA_PLAY
                        "next" -> KeyEvent.KEYCODE_MEDIA_NEXT
                        "prev", "previous" -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
                        "stop" -> KeyEvent.KEYCODE_MEDIA_STOP
                        else -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
                    }
                    am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
                    am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
                } catch (_: Exception) {}
            }
        }

        @JavascriptInterface
        fun setTorch(on: Boolean): Boolean {
            return try {
                val cm = getSystemService(Context.CAMERA_SERVICE) as CameraManager
                val camId = cm.cameraIdList.firstOrNull { id ->
                    val chars = cm.getCameraCharacteristics(id)
                    val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                    val facing = chars.get(CameraCharacteristics.LENS_FACING)
                    hasFlash && facing == CameraCharacteristics.LENS_FACING_BACK
                } ?: cm.cameraIdList.firstOrNull() ?: return false
                cm.setTorchMode(camId, on)
                true
            } catch (_: Exception) {
                false
            }
        }

        @JavascriptInterface
        fun adjustVolume(direction: String) {
            runOnUiThread {
                try {
                    val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
                    when (direction.lowercase()) {
                        "up" -> {
                            am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
                            am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, 0)
                        }
                        "down" -> {
                            am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
                            am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, 0)
                        }
                        "mute" -> am.setStreamVolume(AudioManager.STREAM_MUSIC, 0, AudioManager.FLAG_SHOW_UI)
                        "max" -> am.setStreamVolume(
                            AudioManager.STREAM_MUSIC,
                            am.getStreamMaxVolume(AudioManager.STREAM_MUSIC),
                            AudioManager.FLAG_SHOW_UI
                        )
                    }
                } catch (_: Exception) {}
            }
        }

        @JavascriptInterface
        fun setBrightness(level: Float) {
            runOnUiThread {
                try {
                    val lp = window.attributes
                    lp.screenBrightness = level.coerceIn(0.05f, 1.0f)
                    window.attributes = lp
                } catch (_: Exception) {}
            }
        }

        @JavascriptInterface
        fun setGestureWake(enabled: Boolean) {
            runOnUiThread {
                gestureWakeEnabled = enabled
                getSharedPreferences("my_ai_robo_prefs", Context.MODE_PRIVATE)
                    .edit().putBoolean("gesture_wake_on", enabled).apply()
                if (enabled) registerGestureSensors() else unregisterGestureSensors()
            }
        }

        @JavascriptInterface
        fun markIntercomHandled(docId: String) {
            try {
                FamilyIntercomService.markHandled(applicationContext, docId)
            } catch (_: Exception) {}
        }

        @JavascriptInterface
        fun syncFamilyIntercom(role: String, pin: String, enabled: Boolean) {
            runOnUiThread {
                try {
                    val prefs = getSharedPreferences(FamilyIntercomService.PREFS_NAME, Context.MODE_PRIVATE)
                    prefs.edit()
                        .putString(FamilyIntercomService.KEY_ROLE, role.ifBlank { "main" })
                        .putString(FamilyIntercomService.KEY_PIN, pin.ifBlank { "1234" })
                        .putBoolean(FamilyIntercomService.KEY_ENABLED, enabled)
                        .apply()
                    if (enabled) {
                        FamilyIntercomService.startIfEnabled(this@MainActivity)
                    } else {
                        FamilyIntercomService.stopService(this@MainActivity)
                    }
                } catch (_: Exception) {}
            }
        }

        @JavascriptInterface
        fun setKeepScreenOn(enabled: Boolean) {
            runOnUiThread {
                keepScreenOnFlag = enabled
                if (isRobotFullscreen || keepScreenOnFlag) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
            }
        }

    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        requestRuntimePermissions()
        nativeTts = TextToSpeech(this) { status ->
            nativeTtsReady = (status == TextToSpeech.SUCCESS)
            if (nativeTtsReady) {
                nativeTts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        evalJs("window.__onNativeTtsStart && window.__onNativeTtsStart()")
                    }
                    override fun onDone(utteranceId: String?) {
                        evalJs("window.__onNativeTtsDone && window.__onNativeTtsDone()")
                    }
                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        evalJs("window.__onNativeTtsDone && window.__onNativeTtsDone()")
                    }
                    override fun onError(utteranceId: String?, errorCode: Int) {
                        evalJs("window.__onNativeTtsDone && window.__onNativeTtsDone()")
                    }
                })
            }
        }

        webView = WebView(this)
        webView.setLayerType(android.view.View.LAYER_TYPE_HARDWARE, null)
        setContentView(webView)

        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            mediaPlaybackRequiresUserGesture = false
            allowFileAccess = false
            setGeolocationEnabled(true)
            cacheMode = WebSettings.LOAD_DEFAULT
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        }

        webView.addJavascriptInterface(AndroidRoboBridge(), "AndroidRobo")

        fun isTrustedOrigin(uri: Uri?): Boolean {
            if (uri == null) return false
            val scheme = uri.scheme?.lowercase() ?: return false
            val host = uri.host?.lowercase() ?: return false
            return scheme == "https" && host == "kali-rajan-06.github.io"
        }

        webView.webChromeClient = object : WebChromeClient() {
            override fun onPermissionRequest(request: PermissionRequest) {
                runOnUiThread {
                    if (isTrustedOrigin(request.origin)) {
                        request.grant(request.resources)
                    } else {
                        request.deny()
                    }
                }
            }

            override fun onGeolocationPermissionsShowPrompt(
                origin: String?,
                callback: GeolocationPermissions.Callback?
            ) {
                val trusted = try { origin?.let { isTrustedOrigin(Uri.parse(it)) } ?: false } catch (_: Exception) { false }
                callback?.invoke(origin, trusted, false)
            }

            override fun onShowFileChooser(
                webView: WebView?,
                filePathCallback: ValueCallback<Array<Uri>>?,
                fileChooserParams: FileChooserParams?
            ): Boolean {
                this@MainActivity.filePathCallback?.onReceiveValue(null)
                this@MainActivity.filePathCallback = filePathCallback
                return try {
                    val intent = fileChooserParams?.createIntent() ?: Intent(Intent.ACTION_GET_CONTENT).apply {
                        type = "image/*"
                    }
                    fileChooserLauncher.launch(intent)
                    true
                } catch (_: Exception) {
                    this@MainActivity.filePathCallback = null
                    false
                }
            }
        }

        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val uri = request?.url ?: return false
                val scheme = uri.scheme?.lowercase() ?: ""
                if (scheme == "https" && isTrustedOrigin(uri)) {
                    return false
                }
                if (scheme in listOf("tel", "sms", "mailto", "geo", "http", "https")) {
                    return try {
                        startActivity(Intent(Intent.ACTION_VIEW, uri))
                        true
                    } catch (_: Exception) {
                        true
                    }
                }
                return true
            }
        }

        sensorManager = getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        accelSensor = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        proxSensor = sensorManager?.getDefaultSensor(Sensor.TYPE_PROXIMITY)
        lightSensor = sensorManager?.getDefaultSensor(Sensor.TYPE_LIGHT)
        gestureWakeEnabled = getSharedPreferences("my_ai_robo_prefs", Context.MODE_PRIVATE)
            .getBoolean("gesture_wake_on", false)


        handleIncomingCallIntent(intent)
        webView.loadUrl(appUrl)
    }

    private fun requestRuntimePermissions() {
        val perms = mutableListOf(
            Manifest.permission.RECORD_AUDIO,
            Manifest.permission.CAMERA,
            Manifest.permission.ACCESS_COARSE_LOCATION
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            perms.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        val missing = perms.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) {
            ActivityCompat.requestPermissions(this, missing.toTypedArray(), 101)
            return
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val am = getSystemService(Context.ALARM_SERVICE) as AlarmManager
            if (!am.canScheduleExactAlarms()) {
                try {
                    startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                        data = Uri.parse("package:$packageName")
                    })
                } catch (_: Exception) {}
            }
        }
    }

    private fun registerGestureSensors() {
        try {
            baselineLux = -1f
            lightDropMs = 0L
            accelSensor?.let { sensorManager?.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
            proxSensor?.let { sensorManager?.registerListener(this, it, SensorManager.SENSOR_DELAY_FASTEST) }
            lightSensor?.let { sensorManager?.registerListener(this, it, SensorManager.SENSOR_DELAY_UI) }
        } catch (_: Exception) {}
    }

    private fun unregisterGestureSensors() {
        try { sensorManager?.unregisterListener(this) } catch (_: Exception) {}
    }

    private fun handleIncomingCallIntent(i: Intent?) {
        if (i == null || !i.getBooleanExtra("start_jarvis_call", false)) return
        val topic = i.getStringExtra("call_topic") ?: "வணக்கம் சார், பேசலாமா?"
        val caller = i.getStringExtra("caller_label") ?: "J.A.R.V.I.S."
        pendingCallTopic = topic
        pendingCallCaller = caller
        i.removeExtra("start_jarvis_call")
        val jsTopic = org.json.JSONObject.quote(topic)
        val jsCaller = org.json.JSONObject.quote(caller)
        webView.postDelayed({
            try {
                if (pendingCallTopic == topic) {
                    webView.evaluateJavascript(
                        "(function(){ if (window.onNativeJarvisCallAccepted) { window.onNativeJarvisCallAccepted($jsTopic, $jsCaller); return 'OK'; } return 'NO'; })()",
                        { result ->
                            if (result != null && result.contains("OK")) {
                                pendingCallTopic = ""
                                pendingCallCaller = "J.A.R.V.I.S."
                            }
                        }
                    )
                }
            } catch (_: Exception) {}
        }, 450L)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingCallIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        isForegroundActive = true
        if (gestureWakeEnabled) registerGestureSensors()
    }

    override fun onPause() {
        isForegroundActive = false
        unregisterGestureSensors()
        super.onPause()
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (!gestureWakeEnabled || event == null) return
        val now = System.currentTimeMillis()
        when (event.sensor.type) {
            Sensor.TYPE_PROXIMITY -> {
                if (now - lastGestureWakeMs < 2200L) return
                val dist = event.values.firstOrNull() ?: return
                val maxR = event.sensor.maximumRange
                if (dist < maxR && (dist < 4.5f || dist == 0f)) {
                    lastGestureWakeMs = now
                    evalJs("window.__onNativeGestureWake && window.__onNativeGestureWake('wave')")
                }
            }
            Sensor.TYPE_LIGHT -> {
                val lux = event.values.firstOrNull() ?: return
                if (baselineLux < 0f) {
                    baselineLux = lux
                    return
                }
                if (now - lastGestureWakeMs < 2200L) {
                    baselineLux = baselineLux * 0.85f + lux * 0.15f
                    return
                }
                // Detect hand-wave shadow: sudden >45% light drop followed by recovery within 1.2s
                if (baselineLux >= 12f && lux < baselineLux * 0.55f) {
                    if (lightDropMs == 0L) lightDropMs = now
                } else if (lightDropMs > 0L) {
                    val elapsed = now - lightDropMs
                    lightDropMs = 0L
                    if (elapsed in 60L..1200L && lux > baselineLux * 0.70f) {
                        lastGestureWakeMs = now
                        evalJs("window.__onNativeGestureWake && window.__onNativeGestureWake('wave')")
                        return
                    }
                } else {
                    baselineLux = baselineLux * 0.90f + lux * 0.10f
                }
            }
            Sensor.TYPE_ACCELEROMETER -> {
                if (now - lastGestureWakeMs < 2200L) return
                if (event.values.size < 3) return
                val x = event.values[0]
                val y = event.values[1]
                val z = event.values[2]
                val mag = sqrt((x * x + y * y + z * z).toDouble()).toFloat()
                if (abs(mag - 9.81f) > 5.0f) {
                    lastGestureWakeMs = now
                    evalJs("window.__onNativeGestureWake && window.__onNativeGestureWake('shake')")
                }
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    override fun onDestroy() {
        unregisterGestureSensors()
        try { speechRecognizer?.destroy() } catch (_: Exception) {}
        try { nativeTts?.stop(); nativeTts?.shutdown() } catch (_: Exception) {}
        super.onDestroy()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (isRobotFullscreen) {
            evalJs("window.applyRobotFullscreen && window.applyRobotFullscreen(false)")
            return
        }
        if (this::webView.isInitialized && webView.canGoBack()) {
            webView.goBack()
        } else {
            super.onBackPressed()
        }
    }
}
