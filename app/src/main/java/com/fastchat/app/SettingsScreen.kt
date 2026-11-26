package com.fastchat.app

import android.Manifest
import android.app.TimePickerDialog
import android.graphics.Color
import android.os.Build
import android.view.View
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.time.LocalTime

class SettingsScreen(private val act: MainActivity) {

    val view: View

    init {
        val scroll = ScrollView(act)
        val body = LinearLayout(act)
        body.orientation = LinearLayout.VERTICAL
        body.setPadding(act.dp(16), act.dp(20), act.dp(16), act.dp(24))
        scroll.addView(body)

        body.addView(act.label("Settings", 28f, C.text, true))

        // ---- Reminder times ----
        val rem = act.card()
        rem.addView(act.label("Day-plan reminders", 18f, C.text, true))
        rem.addTo(act.label("For events on a later day, FastChat reminds you at these times on that day.", 13f, C.muted), MATCH, WRAP, 0f, 0, 2, 0, 8)
        val names = listOf("Morning", "Evening 1", "Evening 2")
        val times = Prefs.dayTimes(act)
        for (i in 0 until 3) {
            val row = LinearLayout(act)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = android.view.Gravity.CENTER_VERTICAL
            row.addTo(act.label(names[i], 15f, C.text), 0, WRAP, 1f)
            val btn = act.pill(Fmt.time(times[i]), C.primarySoft, C.primary) {}
            btn.setOnClickListener {
                val cur = Prefs.dayTimes(act)[i]
                TimePickerDialog(act, { _, h, m ->
                    val t = LocalTime.of(h, m)
                    Prefs.setDayTime(act, i, t)
                    btn.text = Fmt.time(t)
                }, cur.hour, cur.minute, false).show()
            }
            row.addTo(btn, WRAP, WRAP)
            rem.addTo(row, MATCH, WRAP, 0f, 0, 4, 0, 4)
        }

        val also = CheckBox(act)
        also.text = "Also remind before the event"
        also.isChecked = Prefs.alsoLead(act)
        also.setOnCheckedChangeListener { _, c -> Prefs.setAlsoLead(act, c) }
        rem.addTo(also, MATCH, WRAP, 0f, 0, 8, 0, 0)

        val leadRow = LinearLayout(act)
        leadRow.orientation = LinearLayout.HORIZONTAL
        leadRow.gravity = android.view.Gravity.CENTER_VERTICAL
        leadRow.addTo(act.label("Minutes before", 15f, C.text), 0, WRAP, 1f)
        val leadBtn = act.pill("${Prefs.lead(act)} min", C.primarySoft, C.primary) {}
        leadBtn.setOnClickListener {
            val opts = listOf(5, 10, 15, 30, 60)
            val cur = Prefs.lead(act)
            val next = opts[(opts.indexOf(cur) + 1) % opts.size]
            Prefs.setLead(act, next)
            leadBtn.text = "$next min"
        }
        leadRow.addTo(leadBtn, WRAP, WRAP)
        rem.addTo(leadRow, MATCH, WRAP, 0f, 0, 6, 0, 0)
        body.addTo(rem, MATCH, WRAP, 0f, 0, 12, 0, 14)

        // ---- Phone calendar ----
        val sync = act.card()
        sync.addView(act.label("Phone calendar", 18f, C.text, true))
        val cb = CheckBox(act)
        cb.text = "Add new events to my phone calendar (Google Calendar syncs it)"
        cb.isChecked = Prefs.syncPhone(act)
        cb.setOnCheckedChangeListener { _, c -> Prefs.setSyncPhone(act, c) }
        sync.addTo(cb, MATCH, WRAP, 0f, 0, 6, 0, 0)
        sync.addTo(act.pill("Allow calendar access", C.primarySoft, C.primary) {
            act.requestPerms(arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)) { ok ->
                act.toast(if (ok) "Calendar allowed" else "Calendar not allowed")
            }
        }, MATCH, WRAP, 0f, 0, 10, 0, 0)
        if (Build.VERSION.SDK_INT >= 33) {
            sync.addTo(act.pill("Allow notifications", C.primarySoft, C.primary) {
                act.requestPerms(arrayOf(Manifest.permission.POST_NOTIFICATIONS)) { ok ->
                    act.toast(if (ok) "Notifications allowed" else "Notifications not allowed")
                }
            }, MATCH, WRAP, 0f, 0, 8, 0, 0)
        }
        body.addTo(sync, MATCH, WRAP, 0f, 0, 0, 0, 14)

        // ---- My words ----
        val words = act.card()
        words.addView(act.label("My words", 18f, C.text, true))
        words.addTo(act.label("Fix names and special words. One per line, written as  heard=correct  for example:\nफराज=Faraz\nopulence finishes=Opulence Finishes", 13f, C.muted), MATCH, WRAP, 0f, 0, 2, 0, 8)
        val et = android.widget.EditText(act)
        et.setText(Prefs.wordsRaw(act))
        et.hint = "फराज=Faraz"
        et.minLines = 3
        et.gravity = android.view.Gravity.TOP
        et.setTextColor(C.text)
        et.addTextChangedListener(object : android.text.TextWatcher {
            override fun afterTextChanged(e: android.text.Editable?) { Prefs.setWordsRaw(act, e?.toString() ?: "") }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        })
        words.addTo(et, MATCH, WRAP)
        body.addTo(words, MATCH, WRAP, 0f, 0, 0, 0, 14)

        val about = act.card()
        about.addView(act.label("FastChat 1.0", 15f, C.text, true))
        about.addTo(act.label("Voice keyboard (Hindi, Kannada, Telugu, Tamil, Marathi, Urdu, Bengali, Gujarati → English) with Neutral, Casual, Formal and Hindi modes. Free on-device translation.", 12f, C.muted), MATCH, WRAP, 0f, 0, 4, 0, 0)
        body.addTo(about, MATCH, WRAP)

        view = scroll
    }
}
