package com.kalirajan.myairobo

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Base64
import androidx.core.app.NotificationCompat
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.ArrayDeque
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit

class FamilyIntercomService : Service(), TextToSpeech.OnInitListener {

    companion object {
        const val PREFS_NAME = "my_ai_robo_intercom"
        const val KEY_ROLE = "role"
        const val KEY_PIN = "pin"
        const val KEY_ENABLED = "enabled"
        private const val KEY_HANDLED_IDS = "handled_ids"
        private const val KEY_LAST_SEEN_MS = "last_seen_ms"

        private const val CH_SERVICE = "my_ai_robo_intercom_bg"
        private const val CH_ALERT = "my_ai_robo_intercom_msg"
        private const val NOTIF_ID_SERVICE = 3401
        private const val NOTIF_ID_ALERT = 3402
        private const val POLL_INTERVAL_SECONDS = 600L // 10 mins when app is OFF (432 reads/day for 3 phones)
        private const val FIRESTORE_URL =
            "https://firestore.googleapis.com/v1/projects/my-ai-robo/databases/(default)/documents/remote_commands?pageSize=20&orderBy=createdMs%20desc"

        private val sharedHandledIds = ConcurrentHashMap.newKeySet<String>()
        private val handledLock = Any()

        fun markHandled(context: Context, docId: String) {
            if (docId.isBlank()) return
            sharedHandledIds.add(docId)
            synchronized(handledLock) {
                try {
                    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    val existing = prefs.getString(KEY_HANDLED_IDS, "") ?: ""
                    val list = existing.split(",").filter { it.isNotBlank() }.toMutableList()
                    if (!list.contains(docId)) {
                        list.add(docId)
                        while (list.size > 60) list.removeAt(0)
                        prefs.edit().putString(KEY_HANDLED_IDS, list.joinToString(",")).apply()
                    }
                } catch (_: Exception) {}
            }
        }

        fun loadHandledIds(context: Context) {
            synchronized(handledLock) {
                try {
                    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    val existing = prefs.getString(KEY_HANDLED_IDS, "") ?: ""
                    existing.split(",").filter { it.isNotBlank() }.forEach { sharedHandledIds.add(it) }
                } catch (_: Exception) {}
            }
        }

        fun startIfEnabled(context: Context) {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            if (!prefs.getBoolean(KEY_ENABLED, false)) return
            val intent = Intent(context, FamilyIntercomService::class.java)
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            } catch (_: Exception) {}
        }

        fun stopService(context: Context) {
            try {
                context.stopService(Intent(context, FamilyIntercomService::class.java))
            } catch (_: Exception) {}
        }
    }

    private data class PendingCmd(
        val docId: String,
        val fullName: String,
        val createdMs: Long,
        val fromRole: String,
        val toRole: String,
        val type: String,
        val value: String,
        val audio: String
    )

    private data class PlaybackItem(
        val isAudio: Boolean,
        val spokenText: String,
        val audioDataUrl: String
    )

    private var tts: TextToSpeech? = null
    @Volatile private var ttsReady = false
    private var mediaPlayer: MediaPlayer? = null
    private var scheduler: ScheduledExecutorService? = null
    private val mainHandler = Handler(Looper.getMainLooper())

    private val playbackQueue = ArrayDeque<PlaybackItem>()
    private val queueLock = Any()
    @Volatile private var isPlayingQueue = false
    private var savedPrevVolume: Int? = null
    private var activeWakeLock: PowerManager.WakeLock? = null
    private var safetyAdvanceRunnable: Runnable? = null

    override fun onCreate() {
        super.onCreate()
        loadHandledIds(applicationContext)
        val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (prefs.getLong(KEY_LAST_SEEN_MS, 0L) == 0L) {
            prefs.edit().putLong(KEY_LAST_SEEN_MS, System.currentTimeMillis() - 60_000L).apply()
        }
        createNotificationChannels()
        tts = TextToSpeech(applicationContext, this)
        startForegroundSafe()
        startPolling()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForegroundSafe()
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            ttsReady = true
            try {
                tts?.language = Locale("ta", "IN")
                tts?.setSpeechRate(1.02f)
                tts?.setPitch(1.0f)
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {}
                    override fun onDone(utteranceId: String?) {
                        mainHandler.post { playNextQueuedItem() }
                    }
                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        mainHandler.post { playNextQueuedItem() }
                    }
                    override fun onError(utteranceId: String?, errorCode: Int) {
                        mainHandler.post { playNextQueuedItem() }
                    }
                })
            } catch (_: Exception) {}
        }
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val bgCh = NotificationChannel(
                CH_SERVICE,
                "Family Intercom Background",
                NotificationManager.IMPORTANCE_MIN
            ).apply {
                description = "Keeps 3-Way Family Intercom active while phone is locked"
                setShowBadge(false)
            }
            val msgCh = NotificationChannel(
                CH_ALERT,
                "Family Intercom Messages",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Incoming voice and text intercom alerts"
                enableVibration(true)
            }
            nm.createNotificationChannel(bgCh)
            nm.createNotificationChannel(msgCh)
        }
    }

    private fun startForegroundSafe() {
        val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val role = prefs.getString(KEY_ROLE, "main") ?: "main"
        val roleLabel = roleDisplayName(role)
        val openPi = PendingIntent.getActivity(
            this,
            3400,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notif: Notification = NotificationCompat.Builder(this, CH_SERVICE)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Family Intercom Active ($roleLabel)")
            .setContentText("App ON: உடனடி • App OFF: 10 நிமிடத்திற்கு ஒருமுறை")
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setContentIntent(openPi)
            .build()

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(NOTIF_ID_SERVICE, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            } else {
                startForeground(NOTIF_ID_SERVICE, notif)
            }
        } catch (_: Exception) {
            try { startForeground(NOTIF_ID_SERVICE, notif) } catch (_: Exception) {}
        }
    }

    private fun startPolling() {
        scheduler?.shutdownNow()
        scheduler = Executors.newSingleThreadScheduledExecutor()
        scheduler?.scheduleWithFixedDelay({
            try { pollFirestoreCommands() } catch (_: Exception) {}
        }, 10, POLL_INTERVAL_SECONDS, TimeUnit.SECONDS)
    }

    private fun pollFirestoreCommands() {
        val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (!prefs.getBoolean(KEY_ENABLED, false)) {
            stopSelf()
            return
        }
        val myRole = prefs.getString(KEY_ROLE, "main") ?: "main"
        val myPin = prefs.getString(KEY_PIN, "1234") ?: "1234"
        val minCreatedMs = prefs.getLong(KEY_LAST_SEEN_MS, System.currentTimeMillis() - 60_000L)

        // If app UI is currently visible in foreground, WebView onSnapshot handles it instantly
        if (MainActivity.isForegroundActive) return

        val conn = (URL(FIRESTORE_URL).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 8000
            readTimeout = 8000
        }
        try {
            if (conn.responseCode != 200) return
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val root = JSONObject(body)
            val docs = root.optJSONArray("documents") ?: return

            val pending = mutableListOf<PendingCmd>()
            var newestMs = minCreatedMs
            val staleCutoffMs = System.currentTimeMillis() - 24L * 60L * 60L * 1000L

            for (i in 0 until docs.length()) {
                val doc = docs.optJSONObject(i) ?: continue
                val fullName = doc.optString("name", "")
                val docId = fullName.substringAfterLast("/")
                val fields = doc.optJSONObject("fields") ?: continue
                val createdMs = readLong(fields, "createdMs", 0L)

                // Auto-cleanup stale docs (>24h old), including 'all' broadcasts with base64 voice notes
                if (createdMs in 1L until staleCutoffMs && fullName.isNotBlank()) {
                    deleteFirestoreDocAsync(fullName)
                    markHandled(applicationContext, docId)
                    continue
                }

                if (docId.isEmpty() || sharedHandledIds.contains(docId)) continue

                val pin = readStr(fields, "pin", "1234")
                if (pin != myPin) continue

                val fromRole = readStr(fields, "fromRole", "")
                val toRole = readStr(fields, "toRole", "")
                if (fromRole == myRole) continue
                if (toRole != myRole && toRole != "all") continue

                if (createdMs < minCreatedMs) {
                    markHandled(applicationContext, docId)
                    continue
                }
                if (createdMs > newestMs) newestMs = createdMs

                markHandled(applicationContext, docId)
                pending.add(
                    PendingCmd(
                        docId = docId,
                        fullName = fullName,
                        createdMs = createdMs,
                        fromRole = fromRole,
                        toRole = toRole,
                        type = readStr(fields, "type", ""),
                        value = readStr(fields, "value", ""),
                        audio = readStr(fields, "audio", "")
                    )
                )
            }

            if (newestMs > minCreatedMs) {
                prefs.edit().putLong(KEY_LAST_SEEN_MS, newestMs).apply()
            }

            pending.sortBy { it.createdMs }
            for (cmd in pending) {
                enqueueIncomingCommand(cmd)
                // Clean up 1-to-1 messages after queuing so remote_commands stays tidy
                if (cmd.toRole == myRole && cmd.fullName.isNotBlank()) {
                    deleteFirestoreDocAsync(cmd.fullName)
                }
            }
        } finally {
            try { conn.disconnect() } catch (_: Exception) {}
        }
    }

    private fun deleteFirestoreDocAsync(fullName: String) {
        try {
            val delConn = (URL("https://firestore.googleapis.com/v1/$fullName").openConnection() as HttpURLConnection).apply {
                requestMethod = "DELETE"
                connectTimeout = 5000
                readTimeout = 5000
            }
            try { delConn.responseCode } finally {
                try { delConn.disconnect() } catch (_: Exception) {}
            }
        } catch (_: Exception) {}
    }

    private fun readStr(fields: JSONObject, key: String, fallback: String): String {
        val obj = fields.optJSONObject(key) ?: return fallback
        return obj.optString("stringValue", fallback)
    }

    private fun readLong(fields: JSONObject, key: String, fallback: Long): Long {
        val obj = fields.optJSONObject(key) ?: return fallback
        val intStr = obj.optString("integerValue", "")
        if (intStr.isNotEmpty()) return intStr.toLongOrNull() ?: fallback
        val dbl = obj.optDouble("doubleValue", Double.NaN)
        if (!dbl.isNaN()) return dbl.toLong()
        return fallback
    }

    private fun roleDisplayName(role: String): String = when (role) {
        "partner" -> "Life Partner"
        "desk" -> "Parent"
        else -> "Primary"
    }

    private fun enqueueIncomingCommand(cmd: PendingCmd) {
        val sender = roleDisplayName(cmd.fromRole)
        val item: PlaybackItem = when (cmd.type) {
            "speak", "family_list_alert" -> {
                if (cmd.value.isBlank()) return
                val spoken = if (cmd.type == "family_list_alert") {
                    "$sender பட்டியலில் சேர்த்துள்ளார்கள்: ${cmd.value}"
                } else {
                    "$sender சொல்றாங்க: ${cmd.value}"
                }
                postAlertNotification("📢 $sender", cmd.value)
                PlaybackItem(isAudio = false, spokenText = spoken, audioDataUrl = "")
            }
            "call_alert" -> {
                val msg = if (cmd.value.isNotBlank()) cmd.value else "$sender உங்களைக் கூப்பிடுகிறார்கள்"
                val callIntent = Intent(this, JarvisCallActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                    putExtra("call_topic", msg)
                    putExtra("call_lang", "ta-IN")
                    putExtra("caller_label", sender)
                }
                val fullPi = PendingIntent.getActivity(
                    this,
                    3410,
                    callIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                try {
                    val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                    val callNotif = NotificationCompat.Builder(this, CH_ALERT)
                        .setSmallIcon(R.mipmap.ic_launcher)
                        .setContentTitle("📞 $sender Calling...")
                        .setContentText(msg)
                        .setPriority(NotificationCompat.PRIORITY_MAX)
                        .setCategory(NotificationCompat.CATEGORY_CALL)
                        .setFullScreenIntent(fullPi, true)
                        .setAutoCancel(true)
                        .setContentIntent(fullPi)
                        .build()
                    nm.notify(NOTIF_ID_ALERT + 1, callNotif)
                } catch (_: Exception) {}
                try {
                    startActivity(callIntent)
                } catch (_: Exception) {
                    speakAloudQueued("$sender கூப்பிடுகிறார்கள்: $msg")
                }
                return
            }
            "voice_note" -> {
                postAlertNotification("🎤 $sender Voice Message", "புதிய குரல் செய்தி ஒலிக்கிறது...")
                if (cmd.audio.isNotBlank()) {
                    PlaybackItem(
                        isAudio = true,
                        spokenText = "$sender ஒரு குரல் செய்தி அனுப்பியுள்ளார்கள்",
                        audioDataUrl = cmd.audio
                    )
                } else if (cmd.value.isNotBlank()) {
                    PlaybackItem(isAudio = false, spokenText = "$sender சொல்றாங்க: ${cmd.value}", audioDataUrl = "")
                } else return
            }
            else -> return
        }

        var shouldStart = false
        synchronized(queueLock) {
            playbackQueue.addLast(item)
            if (!isPlayingQueue) {
                isPlayingQueue = true
                shouldStart = true
            }
        }
        if (shouldStart) {
            mainHandler.post {
                acquireSessionResources()
                playNextQueuedItem()
            }
        }
    }

    private fun acquireSessionResources() {
        try {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            if (activeWakeLock == null || activeWakeLock?.isHeld != true) {
                activeWakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "MyAIRobo:IntercomQueueWake")
                activeWakeLock?.acquire(90_000L)
            }
        } catch (_: Exception) {}

        try {
            val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            if (savedPrevVolume == null) {
                val prev = am.getStreamVolume(AudioManager.STREAM_MUSIC)
                savedPrevVolume = prev
                val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                val target = (max * 0.85f).toInt().coerceAtLeast(1)
                if (prev < target) {
                    am.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
                }
            }
        } catch (_: Exception) {}
    }

    private fun releaseSessionResources() {
        safetyAdvanceRunnable?.let { mainHandler.removeCallbacks(it) }
        safetyAdvanceRunnable = null
        try {
            savedPrevVolume?.let { prev ->
                val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
                am.setStreamVolume(AudioManager.STREAM_MUSIC, prev, 0)
            }
        } catch (_: Exception) {}
        savedPrevVolume = null
        try {
            if (activeWakeLock?.isHeld == true) activeWakeLock?.release()
        } catch (_: Exception) {}
        activeWakeLock = null
    }

    private fun playNextQueuedItem() {
        safetyAdvanceRunnable?.let { mainHandler.removeCallbacks(it) }
        safetyAdvanceRunnable = null

        val next: PlaybackItem? = synchronized(queueLock) {
            if (playbackQueue.isEmpty()) {
                isPlayingQueue = false
                null
            } else {
                playbackQueue.removeFirst()
            }
        }

        if (next == null) {
            releaseSessionResources()
            return
        }

        val fallbackAdvance = Runnable { playNextQueuedItem() }
        safetyAdvanceRunnable = fallbackAdvance
        mainHandler.postDelayed(fallbackAdvance, 22_000L)

        if (next.isAudio) {
            playBase64AudioQueued(next.audioDataUrl, next.spokenText)
        } else {
            speakAloudQueued(next.spokenText)
        }
    }

    private fun postAlertNotification(title: String, text: String) {
        val openPi = PendingIntent.getActivity(
            this,
            3405,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val notif = NotificationCompat.Builder(this, CH_ALERT)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(openPi)
            .build()
        try { nm.notify(NOTIF_ID_ALERT, notif) } catch (_: Exception) {}
    }

    private fun speakAloudQueued(text: String) {
        if (!ttsReady || tts == null) {
            mainHandler.postDelayed({ playNextQueuedItem() }, 500L)
            return
        }
        val params = Bundle().apply {
            putInt(TextToSpeech.Engine.KEY_PARAM_STREAM, AudioManager.STREAM_MUSIC)
            putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f)
        }
        try {
            tts?.language = Locale("ta", "IN")
            val res = tts?.speak(text, TextToSpeech.QUEUE_FLUSH, params, "intercom_${System.currentTimeMillis()}")
            if (res != TextToSpeech.SUCCESS) {
                mainHandler.post { playNextQueuedItem() }
            }
        } catch (_: Exception) {
            mainHandler.post { playNextQueuedItem() }
        }
    }

    private fun playBase64AudioQueued(dataUrl: String, introText: String) {
        try {
            val rawB64 = dataUrl.substringAfter("base64,", dataUrl)
            val bytes = Base64.decode(rawB64, Base64.DEFAULT)
            val ext = if (dataUrl.contains("mp4") || dataUrl.contains("m4a")) ".m4a" else ".webm"
            val tmp = File(cacheDir, "intercom_vn_${System.currentTimeMillis()}$ext")
            FileOutputStream(tmp).use { it.write(bytes) }

            try { mediaPlayer?.release() } catch (_: Exception) {}
            val mp = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                setDataSource(tmp.absolutePath)
                setOnCompletionListener {
                    try { it.release() } catch (_: Exception) {}
                    try { tmp.delete() } catch (_: Exception) {}
                    mediaPlayer = null
                    mainHandler.post { playNextQueuedItem() }
                }
                setOnErrorListener { player, _, _ ->
                    try { player.release() } catch (_: Exception) {}
                    try { tmp.delete() } catch (_: Exception) {}
                    mediaPlayer = null
                    speakAloudQueued(introText)
                    true
                }
                prepare()
                val dynTimeout = (duration.toLong() + 5_000L).coerceIn(12_000L, 45_000L)
                safetyAdvanceRunnable?.let { mainHandler.removeCallbacks(it) }
                val newFallback = Runnable { playNextQueuedItem() }
                safetyAdvanceRunnable = newFallback
                mainHandler.postDelayed(newFallback, dynTimeout)
                start()
            }
            mediaPlayer = mp
        } catch (_: Exception) {
            speakAloudQueued(introText)
        }
    }

    override fun onDestroy() {
        try { scheduler?.shutdownNow() } catch (_: Exception) {}
        try { mediaPlayer?.release() } catch (_: Exception) {}
        try { tts?.stop(); tts?.shutdown() } catch (_: Exception) {}
        releaseSessionResources()
        super.onDestroy()
    }
}
