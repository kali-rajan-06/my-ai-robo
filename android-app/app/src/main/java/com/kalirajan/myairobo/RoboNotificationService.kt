package com.kalirajan.myairobo

import android.app.Notification
import android.content.Context
import android.content.Intent
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

class RoboNotificationService : NotificationListenerService() {
    companion object {
        const val ACTION_INCOMING_NOTIF = "com.kalirajan.myairobo.INCOMING_NOTIF"
        const val PREF_NAME = "my_ai_robo_prefs"
        const val KEY_NOTIF_READER = "notif_reader_on"
        private var lastKey: String = ""
        private var lastTime: Long = 0L
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        val prefs = getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        if (!prefs.getBoolean(KEY_NOTIF_READER, false)) return

        val pkg = sbn.packageName ?: return
        val appLabel = when (pkg) {
            "com.whatsapp", "com.whatsapp.w4b" -> "WhatsApp"
            "com.google.android.apps.messaging", "com.android.mms", "com.samsung.android.messaging" -> "SMS"
            else -> return
        }

        val notif = sbn.notification ?: return
        if ((notif.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return
        if ((notif.flags and Notification.FLAG_ONGOING_EVENT) != 0) return

        val extras = notif.extras ?: return
        val sender = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim() ?: ""
        val body = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim() ?: ""
        if (sender.isEmpty() || body.isEmpty()) return
        if (body.contains("new messages", ignoreCase = true) || body.contains("checking for", ignoreCase = true)) return

        val dedup = "$pkg|$sender|$body"
        val now = System.currentTimeMillis()
        if (dedup == lastKey && now - lastTime < 5000L) return
        lastKey = dedup
        lastTime = now

        val intent = Intent(ACTION_INCOMING_NOTIF).apply {
            setPackage(packageName)
            putExtra("app", appLabel)
            putExtra("sender", sender.take(50))
            putExtra("text", body.take(140))
        }
        sendBroadcast(intent)
    }
}
