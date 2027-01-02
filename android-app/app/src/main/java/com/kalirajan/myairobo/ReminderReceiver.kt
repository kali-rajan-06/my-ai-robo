package com.kalirajan.myairobo

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PowerManager
import androidx.core.app.NotificationCompat

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_LOCKED_BOOT_COMPLETED -> {
                ReminderStorage.rescheduleAll(context)
                FamilyIntercomService.startIfEnabled(context)
                return
            }
        }

        if (intent.action != ReminderStorage.ACTION_VOICE_REMINDER) return
        val remId = intent.getStringExtra("rem_id") ?: return
        if (!ReminderStorage.contains(context, remId)) return
        val title = intent.getStringExtra("rem_title") ?: "சார், உங்களுக்கு ஒரு ரிமைண்டர் இருக்கு!"
        val lang = intent.getStringExtra("rem_lang") ?: "ta-IN"
        val callMode = intent.getBooleanExtra("call_mode", false)

        ReminderStorage.removeOnly(context, remId)

        // Acquire short wake lock to ensure CPU & Screen wake up immediately
        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        val wl = pm.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "MyAIRobo:ReminderWakeLock"
        )
        try { wl.acquire(15_000L) } catch (_: Exception) {}

        val targetCls = if (callMode) JarvisCallActivity::class.java else AlarmActivity::class.java
        val alarmIntent = Intent(context, targetCls).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra("rem_title", title)
            putExtra("rem_lang", lang)
            putExtra("call_topic", title)
            putExtra("call_lang", lang)
            putExtra("caller_label", "J.A.R.V.I.S.")
        }

        // High-priority full-screen notification (Android 10+ lock screen requirement)
        val channelId = "my_ai_robo_voice_alarm"
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(
                channelId,
                "My AI Robo Voice Reminders",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Lock-screen voice reminders from Jarvis"
                enableVibration(true)
            }
            nm.createNotificationChannel(ch)
        }

        val fullScreenPi = PendingIntent.getActivity(
            context,
            ReminderStorage.requestCodeFor(remId),
            alarmIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notif = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(if (callMode) "📞 J.A.R.V.I.S. Calling..." else "⏰ My AI Robo Reminder")
            .setContentText(title)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(if (callMode) NotificationCompat.CATEGORY_CALL else NotificationCompat.CATEGORY_ALARM)
            .setFullScreenIntent(fullScreenPi, true)
            .setAutoCancel(true)
            .build()

        try { nm.notify(ReminderStorage.requestCodeFor(remId), notif) } catch (_: Exception) {}
        try { context.startActivity(alarmIntent) } catch (_: Exception) {}
    }
}
