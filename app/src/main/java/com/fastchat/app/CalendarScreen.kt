package com.fastchat.app

import android.Manifest
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.graphics.Color
import android.os.Build
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.CalendarView
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/**
 * Calendar tab: speak or type "Meeting with Faraz Sir on 26 Jan 2027 at 8"
 * -> confirm -> saved + reminders (6 AM, 6 PM, 7 PM + 10 min before) + phone/Google Calendar.
 */
class CalendarScreen(private val act: MainActivity) {

    val view: LinearLayout = LinearLayout(act)
    private val list = LinearLayout(act)
    private val input = EditText(act)
    private lateinit var micBtn: TextView
    private lateinit var langChip: TextView
    private var voice: VoiceInput? = null
    private var selected: LocalDate = LocalDate.now()

    init {
        build()
        refresh()
    }

    fun destroy() {
        voice?.destroy()
        voice = null
    }

    private fun build() {
        view.orientation = LinearLayout.VERTICAL
        view.setBackgroundColor(C.bgLight)

        val scroll = ScrollView(act)
        val body = LinearLayout(act)
        body.orientation = LinearLayout.VERTICAL
        body.setPadding(act.dp(16), act.dp(20), act.dp(16), act.dp(8))
        scroll.addView(body)

        body.addView(act.label("Calendar", 28f, C.text, true))
        body.addTo(act.label("Say it or type it. FastChat sets the reminders.", 14f, C.muted), MATCH, WRAP, 0f, 0, 2, 0, 12)

        val calCard = act.card()
        calCard.setPadding(act.dp(4), act.dp(4), act.dp(4), act.dp(4))
        val cv = CalendarView(act)
        cv.setOnDateChangeListener { _, y, m, d ->
            selected = LocalDate.of(y, m + 1, d)
            refresh()
        }
        calCard.addView(cv, LinearLayout.LayoutParams(MATCH, act.dp(320)))
        body.addTo(calCard, MATCH, WRAP, 0f, 0, 0, 0, 12)

        list.orientation = LinearLayout.VERTICAL
        body.addView(list)

        view.addTo(scroll, MATCH, 0, 1f)

        // ---- input bar ----
        val bar = LinearLayout(act)
        bar.orientation = LinearLayout.VERTICAL
        bar.setBackgroundColor(Color.WHITE)
        bar.setPadding(act.dp(12), act.dp(8), act.dp(12), act.dp(10))

        val chipRow = LinearLayout(act)
        chipRow.orientation = LinearLayout.HORIZONTAL
        chipRow.gravity = Gravity.CENTER_VERTICAL
        chipRow.addTo(act.label("Speak in:", 13f, C.muted), WRAP, WRAP, 0f, 0, 0, 8, 0)
        langChip = act.pill(langName(), C.primarySoft, C.primary) {
            val next = if (Prefs.calLang(act) == "hi-IN") "en-IN" else "hi-IN"
            Prefs.setCalLang(act, next)
            langChip.text = langName()
        }
        chipRow.addView(langChip)
        bar.addTo(chipRow, MATCH, WRAP, 0f, 0, 0, 0, 6)

        val row = LinearLayout(act)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        input.hint = "Meeting with Faraz Sir on 26 Jan 2027 at 8"
        input.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        input.maxLines = 3
        row.addTo(input, 0, WRAP, 1f, 0, 0, 8, 0)
        micBtn = act.pill("🎤", C.primary, Color.WHITE) { onMic() }
        row.addTo(micBtn, WRAP, WRAP, 0f, 0, 0, 8, 0)
        row.addTo(act.pill("Add", Color.parseColor("#22C55E"), Color.WHITE) { handleInput(input.text.toString()) }, WRAP, WRAP)
        bar.addView(row)
        view.addTo(bar, MATCH, WRAP)
    }

    private fun langName() = if (Prefs.calLang(act) == "hi-IN") "हिंदी" else "English"

    // ---------- voice ----------
    private fun onMic() {
        act.requestPerms(arrayOf(Manifest.permission.RECORD_AUDIO)) { ok ->
            if (!ok) {
                act.toast("Microphone permission is needed")
            } else {
                toggleVoice()
            }
        }
    }

    private fun toggleVoice() {
        val v = voice ?: VoiceInput(
            act,
            cbPartial = { p -> input.setText(p) },
            cbFinal = { t ->
                input.setText(t)
                handleInput(t)
            },
            cbError = { m -> act.toast(m) },
            cbListening = { on -> micBtn.text = if (on) "■" else "🎤" }
        ).also { voice = it }
        if (v.active) v.stop() else v.start(Prefs.calLang(act))
    }

    // ---------- list ----------
    private fun refresh() {
        list.removeAllViews()
        val all = EventStore.load(act).sortedBy { it.at.toEpochSecond(java.time.ZoneOffset.UTC) }
        val day = all.filter { it.at.toLocalDate() == selected }

        list.addTo(act.label(Fmt.date(selected), 16f, C.text, true), MATCH, WRAP, 0f, 4, 0, 0, 6)
        if (day.isEmpty()) {
            list.addTo(act.label("Nothing planned for this day.", 14f, C.muted), MATCH, WRAP, 0f, 4, 0, 0, 10)
        } else {
            for (e in day) list.addTo(eventRow(e), MATCH, WRAP, 0f, 0, 0, 0, 8)
        }

        val upcoming = all.filter { it.at.isAfter(LocalDateTime.now()) && it.at.toLocalDate() != selected }.take(5)
        if (upcoming.isNotEmpty()) {
            list.addTo(act.label("Coming up", 16f, C.text, true), MATCH, WRAP, 0f, 4, 8, 0, 6)
            for (e in upcoming) list.addTo(eventRow(e), MATCH, WRAP, 0f, 0, 0, 0, 8)
        }
    }

    private fun eventRow(e: EventItem): View {
        val card = act.card()
        card.setPadding(act.dp(14), act.dp(12), act.dp(14), act.dp(12))
        val top = LinearLayout(act)
        top.orientation = LinearLayout.HORIZONTAL
        top.gravity = Gravity.CENTER_VERTICAL
        val txt = LinearLayout(act)
        txt.orientation = LinearLayout.VERTICAL
        txt.addView(act.label(e.title, 16f, C.text, true))
        txt.addTo(act.label(Fmt.date(e.at.toLocalDate()) + " · " + Fmt.time(e.at.toLocalTime()), 13f, C.muted), MATCH, WRAP, 0f, 0, 2, 0, 0)
        top.addTo(txt, 0, WRAP, 1f)
        top.addTo(act.pill("✕", Color.parseColor("#FDECEC"), C.danger) { confirmDelete(e) }, WRAP, WRAP)
        card.addView(top)

        val rem = if (e.reminders.isEmpty()) "No reminders" else
            "🔔 " + e.reminders.joinToString("  ·  ") { r ->
                if (r.toLocalDate() == e.at.toLocalDate()) Fmt.time(r.toLocalTime())
                else Fmt.short(r.toLocalDate()) + " " + Fmt.time(r.toLocalTime())
            }
        card.addTo(act.label(rem, 12f, C.primary), MATCH, WRAP, 0f, 0, 6, 0, 0)
        return card
    }

    private fun confirmDelete(e: EventItem) {
        AlertDialog.Builder(act)
            .setTitle("Delete \"${e.title}\"?")
            .setPositiveButton("Delete") { _, _ ->
                Reminders.cancel(act, e)
                PhoneCalendar.delete(act, e.phoneId)
                EventStore.remove(act, e.id)
                refresh()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    // ---------- add flow ----------
    private fun handleInput(text: String) {
        if (text.isBlank()) {
            act.toast("Type or speak something first")
            return
        }
        showConfirm(EventParser.parse(text))
    }

    private fun showConfirm(p: ParsedEvent) {
        val cfg = Prefs.config(act)
        var date = p.date
        var time = p.time
        var style = ReminderPlanner.defaultStyle(date, LocalDate.now())
        var styleTouched = false

        val box = LinearLayout(act)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(act.dp(20), act.dp(8), act.dp(20), act.dp(8))

        val titleEt = EditText(act)
        titleEt.setText(p.title)
        titleEt.hint = "Title"
        box.addView(titleEt)

        val dateBtn = act.pill(Fmt.date(date), C.primarySoft, C.primary) {}
        val timeBtn = act.pill(Fmt.time(time), C.primarySoft, C.primary) {}
        val ampmBtn = act.pill("AM ⇄ PM", C.primarySoft, C.primary) {}
        val row = LinearLayout(act)
        row.orientation = LinearLayout.HORIZONTAL
        row.addTo(dateBtn, 0, WRAP, 1f, 0, 0, 6, 0)
        row.addTo(timeBtn, 0, WRAP, 1f, 0, 0, 6, 0)
        row.addTo(ampmBtn, WRAP, WRAP)
        box.addTo(row, MATCH, WRAP, 0f, 0, 10, 0, 0)

        if (!p.hadTime) {
            box.addTo(act.label("No time heard. Pick a time above.", 12f, C.danger), MATCH, WRAP, 0f, 0, 6, 0, 0)
        } else if (p.amPmGuessed) {
            box.addTo(act.label("AM/PM was not said. Check it, tap AM ⇄ PM to flip.", 12f, C.muted), MATCH, WRAP, 0f, 0, 6, 0, 0)
        }

        val group = RadioGroup(act)
        val planText = cfg.dayTimes.joinToString(", ") { Fmt.time(it) }
        val rb1 = RadioButton(act)
        rb1.text = "Day plan: $planText" + if (cfg.alsoLead) " + ${cfg.leadMinutes} min before" else ""
        rb1.id = View.generateViewId()
        val rb2 = RadioButton(act)
        rb2.text = "Just ${cfg.leadMinutes} min before"
        rb2.id = View.generateViewId()
        group.addView(rb1)
        group.addView(rb2)
        box.addTo(group, MATCH, WRAP, 0f, 0, 10, 0, 0)

        val preview = act.label("", 13f, C.primary)
        box.addTo(preview, MATCH, WRAP, 0f, 0, 6, 0, 0)

        val phoneCb = CheckBox(act)
        phoneCb.text = "Add to phone calendar (syncs to Google Calendar)"
        phoneCb.isChecked = Prefs.syncPhone(act)
        box.addTo(phoneCb, MATCH, WRAP, 0f, 0, 8, 0, 0)

        fun refreshPreview() {
            dateBtn.text = Fmt.date(date)
            timeBtn.text = Fmt.time(time)
            val rems = ReminderPlanner.plan(LocalDateTime.of(date, time), style, LocalDateTime.now(), cfg)
            preview.text = if (rems.isEmpty()) "No reminder times left before the event." else
                "🔔 " + rems.joinToString("  ·  ") { r ->
                    if (r.toLocalDate() == date) Fmt.time(r.toLocalTime())
                    else Fmt.short(r.toLocalDate()) + " " + Fmt.time(r.toLocalTime())
                }
        }

        group.setOnCheckedChangeListener { _, id ->
            style = if (id == rb1.id) ReminderStyle.DAY_PLAN else ReminderStyle.JUST_BEFORE
            styleTouched = true
            refreshPreview()
        }
        group.check(if (style == ReminderStyle.DAY_PLAN) rb1.id else rb2.id)
        styleTouched = false

        dateBtn.setOnClickListener {
            DatePickerDialog(act, { _, y, m, d ->
                date = LocalDate.of(y, m + 1, d)
                if (!styleTouched) {
                    style = ReminderPlanner.defaultStyle(date, LocalDate.now())
                    group.check(if (style == ReminderStyle.DAY_PLAN) rb1.id else rb2.id)
                    styleTouched = false
                }
                refreshPreview()
            }, date.year, date.monthValue - 1, date.dayOfMonth).show()
        }
        timeBtn.setOnClickListener {
            TimePickerDialog(act, { _, h, mi ->
                time = LocalTime.of(h, mi)
                refreshPreview()
            }, time.hour, time.minute, false).show()
        }
        ampmBtn.setOnClickListener {
            time = time.plusHours(12)
            refreshPreview()
        }
        refreshPreview()

        val sv = ScrollView(act)
        sv.addView(box)
        AlertDialog.Builder(act)
            .setTitle("Add to calendar")
            .setView(sv)
            .setPositiveButton("Save") { _, _ ->
                val title = titleEt.text.toString().trim().ifEmpty { "Reminder" }
                save(title, date, time, style, phoneCb.isChecked, cfg)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun save(title: String, date: LocalDate, time: LocalTime, style: ReminderStyle, toPhone: Boolean, cfg: ReminderConfig) {
        val at = LocalDateTime.of(date, time)
        val rems = ReminderPlanner.plan(at, style, LocalDateTime.now(), cfg)
        val ev = EventItem(System.currentTimeMillis(), title, at, style, rems)

        fun finish() {
            EventStore.add(act, ev)
            Reminders.schedule(act, ev)
            input.setText("")
            selected = date
            refresh()
            act.toast("Saved · ${rems.size} reminder" + (if (rems.size == 1) "" else "s"))
            if (toPhone) {
                act.requestPerms(arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)) { ok ->
                    if (ok) {
                        val pid = PhoneCalendar.insert(act, ev)
                        if (pid > 0) {
                            EventStore.replace(act, ev.copy(phoneId = pid))
                        } else {
                            act.toast("Could not add to phone calendar")
                        }
                    } else {
                        act.toast("Calendar permission not given. Saved in FastChat only.")
                    }
                }
            }
        }

        if (Build.VERSION.SDK_INT >= 33) {
            act.requestPerms(arrayOf(Manifest.permission.POST_NOTIFICATIONS)) { ok ->
                if (!ok) act.toast("Allow notifications to get reminders")
                finish()
            }
        } else {
            finish()
        }
    }
}
