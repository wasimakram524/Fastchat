package com.fastchat.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalTime

object Prefs {
    private fun sp(ctx: Context) = ctx.getSharedPreferences("fastchat", Context.MODE_PRIVATE)

    fun dayTimes(ctx: Context): List<LocalTime> {
        val s = sp(ctx).getString("day_times", "06:00,18:00,19:00") ?: "06:00,18:00,19:00"
        val list = s.split(",").mapNotNull { runCatching { LocalTime.parse(it.trim()) }.getOrNull() }
        return if (list.size == 3) list else listOf(LocalTime.of(6, 0), LocalTime.of(18, 0), LocalTime.of(19, 0))
    }

    fun setDayTime(ctx: Context, index: Int, t: LocalTime) {
        val l = dayTimes(ctx).toMutableList()
        l[index] = t
        sp(ctx).edit().putString("day_times", l.joinToString(",") { it.toString() }).apply()
    }

    fun lead(ctx: Context): Int = sp(ctx).getInt("lead", 10)
    fun setLead(ctx: Context, v: Int) = sp(ctx).edit().putInt("lead", v).apply()

    fun alsoLead(ctx: Context): Boolean = sp(ctx).getBoolean("also_lead", true)
    fun setAlsoLead(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean("also_lead", v).apply()

    fun syncPhone(ctx: Context): Boolean = sp(ctx).getBoolean("sync_phone", true)
    fun setSyncPhone(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean("sync_phone", v).apply()

    fun calLang(ctx: Context): String = sp(ctx).getString("cal_lang", "hi-IN") ?: "hi-IN"
    fun setCalLang(ctx: Context, v: String) = sp(ctx).edit().putString("cal_lang", v).apply()

    fun imeLang(ctx: Context): String = sp(ctx).getString("ime_lang", "hi") ?: "hi"
    fun setImeLang(ctx: Context, v: String) = sp(ctx).edit().putString("ime_lang", v).apply()

    /** Last chosen text mode (0..4), so the card opens on the mode you use most. */
    fun lastMode(ctx: Context): Int = sp(ctx).getInt("last_mode", 0).let { if (it in 0..4) it else 0 }
    fun setLastMode(ctx: Context, v: Int) = sp(ctx).edit().putInt("last_mode", v).apply()

    /** "My words": one pair per line, written as  heard=correct  (for example  फराज=Faraz). */
    fun wordsRaw(ctx: Context): String = sp(ctx).getString("words", "") ?: ""
    fun setWordsRaw(ctx: Context, v: String) = sp(ctx).edit().putString("words", v).apply()
    fun words(ctx: Context): List<Pair<String, String>> =
        wordsRaw(ctx).lines().mapNotNull { line ->
            val i = line.indexOf('=')
            if (i <= 0) null else {
                val a = line.substring(0, i).trim()
                val b = line.substring(i + 1).trim()
                if (a.isEmpty() || b.isEmpty()) null else Pair(a, b)
            }
        }

    /** Alarm sounds. Empty = phone default, "silent" = none, otherwise a sound uri. */
    fun sound(ctx: Context, meeting: Boolean): String =
        sp(ctx).getString(if (meeting) "snd_meeting" else "snd_task", "") ?: ""
    fun setSound(ctx: Context, meeting: Boolean, v: String) =
        sp(ctx).edit().putString(if (meeting) "snd_meeting" else "snd_task", v).apply()

    /** Names with the correct spelling, for example Faraaz. */
    fun names(ctx: Context): List<String> =
        (sp(ctx).getString("names", "") ?: "").lines().map { it.trim() }.filter { it.isNotEmpty() }
    fun setNames(ctx: Context, l: List<String>) =
        sp(ctx).edit().putString("names", l.joinToString("\n")).apply()

    /** Show the mic button everywhere (not only when a text box is open). Needed for calling by voice. */
    fun alwaysMic(ctx: Context): Boolean = sp(ctx).getBoolean("always_mic", true)
    fun setAlwaysMic(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean("always_mic", v).apply()
    fun bubbleX(ctx: Context, def: Int): Int = sp(ctx).getInt("bub_x", def)
    fun bubbleY(ctx: Context, def: Int): Int = sp(ctx).getInt("bub_y", def)
    fun setBubblePos(ctx: Context, x: Int, y: Int) = sp(ctx).edit().putInt("bub_x", x).putInt("bub_y", y).apply()

    fun config(ctx: Context) = ReminderConfig(dayTimes(ctx), lead(ctx), alsoLead(ctx))

    // ---- History of inserted texts ----
    data class HistoryItem(val text: String, val ts: Long)

    fun history(ctx: Context): List<HistoryItem> {
        val out = ArrayList<HistoryItem>()
        try {
            val arr = JSONArray(sp(ctx).getString("history", "[]"))
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                out.add(HistoryItem(o.getString("t"), o.getLong("ts")))
            }
        } catch (e: Exception) {
            // ignore
        }
        return out
    }

    fun addHistory(ctx: Context, text: String) {
        if (text.isBlank()) return
        val l = history(ctx).toMutableList()
        l.add(0, HistoryItem(text, System.currentTimeMillis()))
        val arr = JSONArray()
        for (h in l.take(50)) {
            val o = JSONObject()
            o.put("t", h.text)
            o.put("ts", h.ts)
            arr.put(o)
        }
        sp(ctx).edit().putString("history", arr.toString()).apply()
    }

    fun clearHistory(ctx: Context) = sp(ctx).edit().remove("history").apply()
}
