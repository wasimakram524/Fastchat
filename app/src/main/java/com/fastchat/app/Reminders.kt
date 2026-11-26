package com.fastchat.app

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.CalendarContract
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

enum class ReminderStyle { DAY_PLAN, JUST_BEFORE }

data class ReminderConfig(
    val dayTimes: List<LocalTime> = listOf(LocalTime.of(6, 0), LocalTime.of(18, 0), LocalTime.of(19, 0)),
    val leadMinutes: Int = 10,
    val alsoLead: Boolean = true
)

data class EventItem(
    val id: Long,
    val title: String,
    val at: LocalDateTime,
    val style: ReminderStyle,
    val reminders: List<LocalDateTime>,
    val phoneId: Long = -1L
)

/** Decides WHEN reminders fire. Pure logic, easy to test. */
object ReminderPlanner {
    fun defaultStyle(eventDate: LocalDate, today: LocalDate): ReminderStyle =
        if (eventDate.isAfter(today)) ReminderStyle.DAY_PLAN else ReminderStyle.JUST_BEFORE

    fun plan(eventAt: LocalDateTime, style: ReminderStyle, now: LocalDateTime, cfg: ReminderConfig): List<LocalDateTime> {
        val out = ArrayList<LocalDateTime>()
        val lead = eventAt.minusMinutes(cfg.leadMinutes.toLong())
        if (style == ReminderStyle.DAY_PLAN) {
            for (t in cfg.dayTimes) {
                val r = LocalDateTime.of(eventAt.toLocalDate(), t)
                if (r.isBefore(lead) && r.isAfter(now)) out.add(r)
            }
            if (cfg.alsoLead && lead.isAfter(now)) out.add(lead)
        } else {
            if (lead.isAfter(now)) out.add(lead) else if (eventAt.isAfter(now)) out.add(eventAt)
        }
        return out.distinct().sortedBy { it.toEpochSecond(ZoneOffset.UTC) }
    }
}

object Fmt {
    private val tf = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)
    private val df = DateTimeFormatter.ofPattern("EEE d MMM yyyy", Locale.ENGLISH)
    private val dfShort = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)
    fun time(t: LocalTime): String = tf.format(t)
    fun date(d: LocalDate): String = df.format(d)
    fun short(d: LocalDate): String = dfShort.format(d)
    fun relative(at: LocalDateTime, now: LocalDateTime = LocalDateTime.now()): String {
        val d = at.toLocalDate()
        val day = when {
            d == now.toLocalDate() -> "Today"
            d == now.toLocalDate().plusDays(1) -> "Tomorrow"
            else -> date(d)
        }
        return day + " at " + time(at.toLocalTime())
    }
}

object EventStore {
    private const val KEY = "events"
    private fun sp(ctx: Context) = ctx.getSharedPreferences("fastchat", Context.MODE_PRIVATE)

    fun load(ctx: Context): MutableList<EventItem> {
        val out = ArrayList<EventItem>()
        try {
            val arr = JSONArray(sp(ctx).getString(KEY, "[]"))
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val rems = ArrayList<LocalDateTime>()
                val ra = o.getJSONArray("reminders")
                for (j in 0 until ra.length()) rems.add(LocalDateTime.parse(ra.getString(j)))
                out.add(
                    EventItem(
                        o.getLong("id"),
                        o.getString("title"),
                        LocalDateTime.parse(o.getString("at")),
                        ReminderStyle.valueOf(o.getString("style")),
                        rems,
                        o.optLong("phoneId", -1L)
                    )
                )
            }
        } catch (e: Exception) {
            // ignore broken data
        }
        return out
    }

    fun save(ctx: Context, list: List<EventItem>) {
        val arr = JSONArray()
        for (e in list) {
            val o = JSONObject()
            o.put("id", e.id)
            o.put("title", e.title)
            o.put("at", e.at.toString())
            o.put("style", e.style.name)
            val ra = JSONArray()
            for (r in e.reminders) ra.put(r.toString())
            o.put("reminders", ra)
            o.put("phoneId", e.phoneId)
            arr.put(o)
        }
        sp(ctx).edit().putString(KEY, arr.toString()).apply()
    }

    fun add(ctx: Context, e: EventItem) {
        val l = load(ctx)
        l.add(e)
        save(ctx, l)
    }

    fun replace(ctx: Context, e: EventItem) {
        val l = load(ctx)
        val i = l.indexOfFirst { it.id == e.id }
        if (i >= 0) l[i] = e
        save(ctx, l)
    }

    fun remove(ctx: Context, id: Long) {
        save(ctx, load(ctx).filter { it.id != id })
    }
}

object Reminders {
    private fun prefix(meeting: Boolean) = if (meeting) "fc_meeting_" else "fc_task_"

    /** Meetings, calls, visits ring like an alarm; everything else uses the reminder sound. */
    fun isMeeting(title: String): Boolean =
        Regex("meeting|मीटिंग|call|कॉल|interview|appointment|zoom|visit|विज़िट", RegexOption.IGNORE_CASE).containsMatchIn(title)

    fun soundUri(ctx: Context, meeting: Boolean): android.net.Uri? {
        val s = Prefs.sound(ctx, meeting)
        return when (s) {
            "" -> android.media.RingtoneManager.getDefaultUri(
                if (meeting) android.media.RingtoneManager.TYPE_ALARM else android.media.RingtoneManager.TYPE_NOTIFICATION
            )
            "silent" -> null
            else -> android.net.Uri.parse(s)
        }
    }

    fun channelId(ctx: Context, meeting: Boolean): String =
        prefix(meeting) + Integer.toHexString(Prefs.sound(ctx, meeting).hashCode())

    fun ensureChannel(ctx: Context) {
        if (Build.VERSION.SDK_INT >= 26) {
            val nm = ctx.getSystemService(NotificationManager::class.java)
            nm.deleteNotificationChannel("fastchat_reminders")
            for (meeting in listOf(true, false)) {
                val id = channelId(ctx, meeting)
                if (nm.getNotificationChannel(id) != null) continue
                for (c in nm.notificationChannels) {
                    if (c.id.startsWith(prefix(meeting)) && c.id != id) nm.deleteNotificationChannel(c.id)
                }
                val ch = NotificationChannel(id, if (meeting) "Meeting alarms" else "Reminders", NotificationManager.IMPORTANCE_HIGH)
                ch.description = if (meeting) "Alarm-style sound for meetings" else "Sound for tasks and reminders"
                val attrs = android.media.AudioAttributes.Builder()
                    .setUsage(if (meeting) android.media.AudioAttributes.USAGE_ALARM else android.media.AudioAttributes.USAGE_NOTIFICATION)
                    .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
                ch.setSound(soundUri(ctx, meeting), attrs)
                ch.enableVibration(true)
                ch.vibrationPattern = if (meeting) longArrayOf(0, 600, 300, 600, 300, 600) else longArrayOf(0, 250, 150, 250)
                nm.createNotificationChannel(ch)
            }
        }
    }

    private fun millis(dt: LocalDateTime): Long =
        dt.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private fun intentFor(ctx: Context, ev: EventItem): Intent =
        Intent(ctx, ReminderReceiver::class.java)
            .setAction("com.fastchat.app.REMIND")
            .putExtra("title", ev.title)
            .putExtra("eventMillis", millis(ev.at))

    private fun code(ev: EventItem, r: LocalDateTime): Int = ("${ev.id}_${millis(r)}").hashCode()

    fun schedule(ctx: Context, ev: EventItem) {
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val canExact = Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()
        for (r in ev.reminders) {
            val t = millis(r)
            if (t <= System.currentTimeMillis()) continue
            val pi = PendingIntent.getBroadcast(
                ctx, code(ev, r), intentFor(ctx, ev),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            try {
                if (canExact) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t, pi)
                else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t, pi)
            } catch (e: SecurityException) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t, pi)
            }
        }
    }

    fun cancel(ctx: Context, ev: EventItem) {
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        for (r in ev.reminders) {
            val pi = PendingIntent.getBroadcast(
                ctx, code(ev, r), intentFor(ctx, ev),
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
            )
            if (pi != null) {
                am.cancel(pi)
                pi.cancel()
            }
        }
    }

    fun rescheduleAll(ctx: Context) {
        for (ev in EventStore.load(ctx)) schedule(ctx, ev)
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Reminders.ensureChannel(context)
        val title = intent.getStringExtra("title") ?: "Reminder"
        val ms = intent.getLongExtra("eventMillis", 0L)
        val at = java.time.Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDateTime()
        val open = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val meeting = Reminders.isMeeting(title)
        val n = NotificationCompat.Builder(context, Reminders.channelId(context, meeting))
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle(title)
            .setContentText(Fmt.relative(at))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(if (meeting) NotificationCompat.CATEGORY_ALARM else NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()
        if (meeting) n.flags = n.flags or android.app.Notification.FLAG_INSISTENT
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.notify((System.nanoTime() % Int.MAX_VALUE).toInt(), n)
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Reminders.rescheduleAll(context)
    }
}

object PhoneCalendar {
    /** Puts events that are not in the phone calendar yet into it (after permission is allowed). */
    fun syncPending(ctx: Context) {
        if (!Prefs.syncPhone(ctx) || !hasPermission(ctx)) return
        for (ev in EventStore.load(ctx)) {
            if (ev.phoneId <= 0 && ev.at.isAfter(LocalDateTime.now())) {
                val pid = insert(ctx, ev)
                if (pid > 0) EventStore.replace(ctx, ev.copy(phoneId = pid))
            }
        }
    }

    fun hasPermission(ctx: Context): Boolean =
        ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED &&
            ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.WRITE_CALENDAR) == PackageManager.PERMISSION_GRANTED

    private fun pickCalendar(ctx: Context): Long? {
        val proj = arrayOf(
            CalendarContract.Calendars._ID,
            CalendarContract.Calendars.ACCOUNT_TYPE
        )
        val sel = "${CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL} >= 500 AND ${CalendarContract.Calendars.VISIBLE} = 1"
        var first: Long? = null
        var google: Long? = null
        ctx.contentResolver.query(CalendarContract.Calendars.CONTENT_URI, proj, sel, null, null)?.use { c ->
            while (c.moveToNext()) {
                val id = c.getLong(0)
                if (first == null) first = id
                if (google == null && c.getString(1) == "com.google") google = id
            }
        }
        return google ?: first
    }

    /** Returns the phone calendar event id, or -1 if it could not be added. */
    fun insert(ctx: Context, ev: EventItem): Long {
        return try {
            if (!hasPermission(ctx)) return -1L
            val calId = pickCalendar(ctx) ?: return -1L
            val zone = ZoneId.systemDefault()
            val start = ev.at.atZone(zone).toInstant().toEpochMilli()
            val v = ContentValues()
            v.put(CalendarContract.Events.CALENDAR_ID, calId)
            v.put(CalendarContract.Events.TITLE, ev.title)
            v.put(CalendarContract.Events.DTSTART, start)
            v.put(CalendarContract.Events.DTEND, start + 30L * 60L * 1000L)
            v.put(CalendarContract.Events.EVENT_TIMEZONE, zone.id)
            v.put(CalendarContract.Events.HAS_ALARM, 1)
            val uri = ctx.contentResolver.insert(CalendarContract.Events.CONTENT_URI, v) ?: return -1L
            val id = ContentUris.parseId(uri)
            val r = ContentValues()
            r.put(CalendarContract.Reminders.EVENT_ID, id)
            r.put(CalendarContract.Reminders.MINUTES, 10)
            r.put(CalendarContract.Reminders.METHOD, CalendarContract.Reminders.METHOD_ALERT)
            ctx.contentResolver.insert(CalendarContract.Reminders.CONTENT_URI, r)
            id
        } catch (e: Exception) {
            -1L
        }
    }

    fun delete(ctx: Context, phoneId: Long) {
        if (phoneId <= 0 || !hasPermission(ctx)) return
        try {
            ctx.contentResolver.delete(ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, phoneId), null, null)
        } catch (e: Exception) {
            // ignore
        }
    }
}
