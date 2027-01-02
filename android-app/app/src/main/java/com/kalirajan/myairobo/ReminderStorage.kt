package com.kalirajan.myairobo

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import org.json.JSONObject

object ReminderStorage {
    private const val PREF_NAME = "my_ai_robo_alarms"
    private const val KEY_MAP = "alarms_json"
    const val ACTION_VOICE_REMINDER = "com.kalirajan.myairobo.ACTION_VOICE_REMINDER"

    private fun getMap(context: Context): JSONObject {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_MAP, "{}") ?: "{}"
        return try { JSONObject(raw) } catch (e: Exception) { JSONObject() }
    }

    private fun saveMap(context: Context, map: JSONObject) {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_MAP, map.toString()).apply()
    }

    fun requestCodeFor(id: String): Int = id.hashCode() and 0x7fffffff

    fun schedule(context: Context, id: String, triggerAtMillis: Long, title: String, lang: String, callMode: Boolean = false) {
        if (triggerAtMillis <= System.currentTimeMillis() + 500) return
        val map = getMap(context)
        val obj = JSONObject().apply {
            put("id", id)
            put("time", triggerAtMillis)
            put("title", title)
            put("lang", lang)
            put("callMode", callMode)
        }
        map.put(id, obj)
        saveMap(context, map)
        setExactAlarm(context, id, triggerAtMillis, title, lang, callMode)
    }

    fun setExactAlarm(context: Context, id: String, triggerAtMillis: Long, title: String, lang: String, callMode: Boolean = false) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            action = ACTION_VOICE_REMINDER
            putExtra("rem_id", id)
            putExtra("rem_title", title)
            putExtra("rem_lang", lang)
            putExtra("call_mode", callMode)
        }
        val pi = PendingIntent.getBroadcast(
            context,
            requestCodeFor(id),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val showIntent = Intent(context, MainActivity::class.java)
        val showPi = PendingIntent.getActivity(
            context,
            requestCodeFor(id),
            showIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        try {
            val info = AlarmManager.AlarmClockInfo(triggerAtMillis, showPi)
            am.setAlarmClock(info, pi)
        } catch (e: SecurityException) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi)
            } else {
                am.set(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi)
            }
        }
    }

    fun cancel(context: Context, id: String) {
        val map = getMap(context)
        map.remove(id)
        saveMap(context, map)

        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            action = ACTION_VOICE_REMINDER
        }
        val pi = PendingIntent.getBroadcast(
            context,
            requestCodeFor(id),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        am.cancel(pi)
    }

    fun contains(context: Context, id: String): Boolean {
        val map = getMap(context)
        return map.has(id)
    }

    fun removeOnly(context: Context, id: String) {
        val map = getMap(context)
        map.remove(id)
        saveMap(context, map)
    }

    fun rescheduleAll(context: Context) {
        val map = getMap(context)
        val now = System.currentTimeMillis()
        val keys = map.keys()
        val toRemove = mutableListOf<String>()
        while (keys.hasNext()) {
            val id = keys.next()
            val obj = map.optJSONObject(id) ?: continue
            val t = obj.optLong("time", 0L)
            val title = obj.optString("title", "ரிமைண்டர்")
            val lang = obj.optString("lang", "ta-IN")
            val callMode = obj.optBoolean("callMode", false)
            if (t > now + 1000) {
                setExactAlarm(context, id, t, title, lang, callMode)
            } else {
                toRemove.add(id)
            }
        }
        toRemove.forEach { map.remove(it) }
        saveMap(context, map)
    }
}
