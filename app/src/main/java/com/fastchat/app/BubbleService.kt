package com.fastchat.app

import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.ContextCompat
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.Random

/** Animated bars shown while recording. */
class WaveView(ctx: Context) : View(ctx) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val heights = FloatArray(11) { 0.3f }
    private val rnd = Random()
    private val tick = object : Runnable {
        override fun run() {
            for (i in heights.indices) heights[i] = 0.2f + rnd.nextFloat() * 0.8f
            invalidate()
            postDelayed(this, 110)
        }
    }

    init {
        paint.color = C.primary
        paint.strokeCap = Paint.Cap.ROUND
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        post(tick)
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(tick)
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val n = heights.size
        val step = w / n
        paint.strokeWidth = step * 0.45f
        for (i in 0 until n) {
            val x = step * i + step / 2
            val len = h * heights[i]
            canvas.drawLine(x, h / 2 - len / 2, x, h / 2 + len / 2, paint)
        }
    }
}

/**
 * The floating FastChat mic.
 * Tap a text box in any app -> a round button appears -> tap it, speak -> pick a mode -> Insert.
 * The "Calendar" tab turns what you said into an event with reminders.
 */
class BubbleService : AccessibilityService() {

    private lateinit var wm: WindowManager
    private val main = Handler(Looper.getMainLooper())

    private var bubble: View? = null
    private var recBar: View? = null
    private var card: View? = null

    private var state = 0 // 0 idle, 1 recording, 2 result card
    private var voice: VoiceInput? = null
    private var converter: Converter? = null
    private var langIdx = 0
    private var mode = 0
    private var output = ""

    // calendar tab
    private var calParsed: ParsedEvent? = null
    private var calDate: LocalDate = LocalDate.now()
    private var calTime: LocalTime = LocalTime.of(9, 0)
    private var calTitle = ""

    private var cardText: TextView? = null
    private var cardStatus: TextView? = null
    private var footNormal: View? = null
    private var footCal: View? = null
    private val chips = ArrayList<TextView>()
    private val modeNames = listOf("Neutral", "Casual", "Formal", "Hinglish", "हिंदी", "📅 Calendar", "📞 Call")
    private val calMode = 5
    private val callMode = 6
    private val modeHints = listOf(
        "Neutral: clear, plain English",
        "Casual: friendly and relaxed, like texting a friend",
        "Formal: polite and professional",
        "Hinglish: Hindi written in English letters",
        "हिंदी: Hindi in Devanagari script",
        "Calendar: say an event, tap Save, and FastChat reminds you",
        "Call: say \"Call Ibrahim\" and FastChat dials your contact"
    )
    private var footCall: View? = null
    private var callNextBtn: TextView? = null
    private var callCancelBtn: TextView? = null
    private var callGoBtn: TextView? = null
    private var callMatches: List<Contact> = emptyList()
    private var callIdx = 0
    private var callTimer: Runnable? = null
    private var autoCall = false
    private var modeHint: TextView? = null

    private val refreshRun = Runnable { refresh() }

    override fun onServiceConnected() {
        super.onServiceConnected()
        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || state != 0) return
        main.removeCallbacks(refreshRun)
        main.postDelayed(refreshRun, 200)
    }

    override fun onInterrupt() {}

    override fun onUnbind(intent: Intent?): Boolean {
        cleanup()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        cleanup()
        super.onDestroy()
    }

    private fun cleanup() {
        voice?.destroy()
        voice = null
        removeView(bubble)
        removeView(recBar)
        removeView(card)
        bubble = null
        recBar = null
        card = null
        state = 0
    }

    // ---------------------------------------------------------------- helpers

    private fun focusedInput(): AccessibilityNodeInfo? {
        val root = rootInActiveWindow ?: return null
        val f = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return null
        return if (f.isEditable && !f.isPassword) f else null
    }

    private fun imeTop(): Int? {
        try {
            for (w in windows) {
                if (w.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD) {
                    val r = Rect()
                    w.getBoundsInScreen(r)
                    return r.top
                }
            }
        } catch (e: Exception) {
            // ignore
        }
        return null
    }

    private fun screenH(): Int {
        val dm = DisplayMetrics()
        @Suppress("DEPRECATION")
        wm.defaultDisplay.getRealMetrics(dm)
        return dm.heightPixels
    }

    private fun overlayParams(w: Int, h: Int, gravity: Int, x: Int, y: Int): WindowManager.LayoutParams {
        val p = WindowManager.LayoutParams(
            w, h,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        )
        p.gravity = gravity
        p.x = x
        p.y = y
        return p
    }

    private fun addView(v: View, p: WindowManager.LayoutParams) {
        try {
            wm.addView(v, p)
        } catch (e: Exception) {
            // ignore
        }
    }

    private fun removeView(v: View?) {
        if (v == null) return
        try {
            wm.removeView(v)
        } catch (e: Exception) {
            // ignore
        }
    }

    private fun refresh() {
        if (state != 0) return
        if (focusedInput() != null || Prefs.alwaysMic(this)) showBubble() else hideBubble()
    }

    // ---------------------------------------------------------------- bubble

    private fun showBubble() {
        if (bubble != null) return
        val b = TextView(this)
        b.text = "🎤"
        b.textSize = 24f
        b.gravity = Gravity.CENTER
        b.setTextColor(Color.WHITE)
        b.background = rounded(C.primary, 30)
        bubble = b
        val p = overlayParams(
            dp(56), dp(56), Gravity.TOP or Gravity.END,
            Prefs.bubbleX(this, dp(6)), Prefs.bubbleY(this, (screenH() * 0.13f).toInt())
        )
        // tap = speak, drag = move the button anywhere
        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0
        var dragged = false
        b.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.rawX
                    downY = e.rawY
                    startX = p.x
                    startY = p.y
                    dragged = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - downX
                    val dy = e.rawY - downY
                    if (!dragged && (Math.abs(dx) > dp(8) || Math.abs(dy) > dp(8))) dragged = true
                    if (dragged) {
                        val maxX = resources.displayMetrics.widthPixels - dp(56)
                        p.x = (startX - dx).toInt().coerceIn(0, maxX)
                        p.y = (startY + dy).toInt().coerceIn(0, screenH() - dp(56))
                        try {
                            wm.updateViewLayout(b, p)
                        } catch (ex: Exception) {
                            // ignore
                        }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (dragged) Prefs.setBubblePos(this, p.x, p.y) else startRecording()
                    true
                }
                else -> false
            }
        }
        addView(b, p)
    }

    private fun hideBubble() {
        removeView(bubble)
        bubble = null
    }

    // ---------------------------------------------------------------- recording

    private fun startRecording() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            toast("Open the FastChat app and allow the microphone")
            startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        }
        langIdx = Langs.indexOf(Prefs.imeLang(this))
        state = 1
        hideBubble()
        showRecBar()
        val v = VoiceInput(
            this,
            cbPartial = { _ -> },
            cbFinal = { t -> onHeard(t) },
            cbError = { m ->
                toast(m)
                cancelRecording()
            },
            cbListening = { _ -> }
        )
        voice = v
        v.start(Langs.all[langIdx].speech)
        // Load the language model while the person is still speaking, so the result appears at once.
        val code = Langs.all[langIdx].code
        if (code != "en") {
            Translate.prefetch(code, "en") { }
            Translate.prefetch("en", "hi") { }
        }
    }

    private fun circle(text: String, bg: Int): TextView {
        val t = TextView(this)
        t.text = text
        t.textSize = 20f
        t.setTextColor(Color.WHITE)
        t.gravity = Gravity.CENTER
        t.background = rounded(bg, 28)
        return t
    }

    private fun showRecBar() {
        val bar = LinearLayout(this)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.gravity = Gravity.CENTER_VERTICAL
        bar.setPadding(dp(8), dp(8), dp(8), dp(8))
        bar.background = rounded(Color.parseColor("#14182B"), 36)

        val x = circle("✕", Color.parseColor("#2A2D45"))
        x.setOnClickListener { cancelRecording() }
        bar.addTo(x, dp(52), dp(52))
        bar.addTo(WaveView(this), dp(150), dp(40), 0f, 10, 0, 10, 0)
        val ok = circle("✓", C.primary)
        ok.setOnClickListener {
            val v = voice
            if (v != null && v.active) v.stop() else cancelRecording()
        }
        bar.addTo(ok, dp(52), dp(52))

        recBar = bar
        addView(bar, overlayParams(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
            Gravity.TOP or Gravity.END, dp(6), (screenH() * 0.12f).toInt()))
    }

    private fun cancelRecording() {
        voice?.destroy()
        voice = null
        removeView(recBar)
        recBar = null
        state = 0
        refresh()
    }

    // ---------------------------------------------------------------- result card

    private fun onHeard(text: String) {
        voice?.destroy()
        voice = null
        removeView(recBar)
        recBar = null
        state = 2
        mode = Prefs.lastMode(this)
        output = ""
        calParsed = null
        val conv = Converter(Langs.all[langIdx].code, Prefs.words(this), Prefs.names(this))
        converter = conv
        showCard()
        cardText?.text = ""
        cardStatus?.text = "Converting…"
        val isCallCmd = CallParser.isCommand(text)
        if (isCallCmd) {
            mode = callMode
            autoCall = true
        }
        conv.prepare(text) { err ->
            if (mode == callMode) {
                // the Call tab is already showing
            } else if (err != null) {
                cardStatus?.text = err
            } else {
                renderMode()
            }
        }
        if (isCallCmd) renderMode()
    }

    private fun chip(text: String, onClick: () -> Unit): TextView {
        val t = TextView(this)
        t.text = text
        t.textSize = 12f
        t.gravity = Gravity.CENTER
        t.setTextColor(Color.WHITE)
        t.setPadding(dp(12), dp(9), dp(12), dp(9))
        t.setOnClickListener { onClick() }
        return t
    }

    private fun showCard() {
        val outer = LinearLayout(this)
        outer.orientation = LinearLayout.VERTICAL
        outer.setPadding(dp(12), dp(10), dp(12), dp(12))
        outer.background = rounded(Color.parseColor("#1A2040"), 28)

        // header
        val head = LinearLayout(this)
        head.orientation = LinearLayout.HORIZONTAL
        head.gravity = Gravity.CENTER_VERTICAL
        val lang = TextView(this)
        lang.textSize = 12f
        lang.setTextColor(C.accentText)
        lang.setPadding(dp(8), dp(6), dp(8), dp(6))
        lang.text = langLabel() + " ▾"
        lang.setOnClickListener {
            pickLanguage {
                lang.text = langLabel() + " ▾"
                cardStatus?.text = "Language set. Close this and tap the 🎤 to speak " + Langs.all[langIdx].name
            }
        }
        head.addTo(lang, WRAP, WRAP)
        head.addTo(label("fastchat", 17f, C.accentText, true).also { it.gravity = Gravity.CENTER }, 0, WRAP, 1f)
        val close = TextView(this)
        close.text = "✕"
        close.textSize = 20f
        close.setTextColor(C.accentText)
        close.setPadding(dp(8), dp(4), dp(8), dp(4))
        close.setOnClickListener { closeCard() }
        head.addTo(close, WRAP, WRAP)
        outer.addTo(head, MATCH, WRAP, 0f, 0, 0, 0, 6)

        // inner panel
        val inner = LinearLayout(this)
        inner.orientation = LinearLayout.VERTICAL
        inner.background = rounded(Color.parseColor("#0A0F24"), 22)
        inner.setPadding(dp(8), dp(6), dp(8), dp(10))

        val chipScroll = HorizontalScrollView(this)
        chipScroll.isHorizontalScrollBarEnabled = false
        val chipRow = LinearLayout(this)
        chipRow.orientation = LinearLayout.HORIZONTAL
        chips.clear()
        for (i in modeNames.indices) {
            val c = chip(modeNames[i]) {
                mode = i
                if (i in 0..4) Prefs.setLastMode(this, i)
                renderMode()
            }
            chips.add(c)
            chipRow.addTo(c, WRAP, WRAP, 0f, if (i == 0) 0 else 4, 0, 0, 0)
        }
        chipScroll.addView(chipRow)
        inner.addTo(chipScroll, MATCH, WRAP, 0f, 0, 0, 0, 4)
        val hint = TextView(this)
        hint.textSize = 11f
        hint.setTextColor(C.accentText)
        hint.setPadding(dp(6), 0, dp(6), 0)
        modeHint = hint
        inner.addTo(hint, MATCH, WRAP, 0f, 0, 0, 0, 6)
        updateChips()

        val scroll = ScrollView(this)
        val txt = label("", 19f, Color.WHITE)
        txt.setPadding(dp(8), dp(4), dp(8), dp(4))
        cardText = txt
        scroll.addView(txt)
        inner.addTo(scroll, MATCH, dp(110))

        val st = label("", 12f, C.accentText)
        st.setPadding(dp(8), 0, dp(8), 0)
        cardStatus = st
        inner.addTo(st, MATCH, WRAP, 0f, 0, 2, 0, 6)

        // footer for the text modes
        val foot = LinearLayout(this)
        foot.orientation = LinearLayout.HORIZONTAL
        foot.gravity = Gravity.CENTER_VERTICAL
        foot.addTo(pill("✎  Edit", C.darkChip, Color.WHITE) { insert(false) }, WRAP, WRAP)
        foot.addTo(View(this), 0, 1, 1f)
        foot.addTo(pill("⧉", C.darkChip, Color.WHITE) { copyOut() }, WRAP, WRAP, 0f, 0, 0, 8, 0)
        foot.addTo(pill("Insert ↵", C.primary, Color.WHITE) { insert(true) }, WRAP, WRAP)
        footNormal = foot
        inner.addTo(foot, MATCH, WRAP)

        // footer for the calendar tab
        val footC = LinearLayout(this)
        footC.orientation = LinearLayout.HORIZONTAL
        footC.gravity = Gravity.CENTER_VERTICAL
        footC.addTo(pill("AM ⇄ PM", C.darkChip, Color.WHITE) {
            calTime = calTime.plusHours(12)
            showCalendarPreview()
        }, WRAP, WRAP)
        footC.addTo(View(this), 0, 1, 1f)
        footC.addTo(pill("Save to calendar ✓", Color.parseColor("#22C55E"), Color.WHITE) { saveCalendar() }, WRAP, WRAP)
        footC.visibility = View.GONE
        footCal = footC
        inner.addTo(footC, MATCH, WRAP)

        // footer for the call tab
        val footK = LinearLayout(this)
        footK.orientation = LinearLayout.HORIZONTAL
        footK.gravity = Gravity.CENTER_VERTICAL
        val nx = pill("Next ▸", C.darkChip, Color.WHITE) {
            if (callMatches.isNotEmpty()) {
                cancelCallTimer()
                callIdx = (callIdx + 1) % callMatches.size
                showCallMatch()
            }
        }
        callNextBtn = nx
        footK.addTo(nx, WRAP, WRAP)
        footK.addTo(View(this), 0, 1, 1f)
        val cn = pill("Cancel", C.darkChip, Color.WHITE) {
            cancelCallTimer()
            cardStatus?.text = "Cancelled. Tap Call when you are ready."
            callCancelBtn?.visibility = View.GONE
        }
        callCancelBtn = cn
        footK.addTo(cn, WRAP, WRAP, 0f, 0, 0, 8, 0)
        val go = pill("📞 Call", Color.parseColor("#22C55E"), Color.WHITE) {
            cancelCallTimer()
            val c = callMatches.getOrNull(callIdx)
            if (c != null) dial(c)
        }
        callGoBtn = go
        footK.addTo(go, WRAP, WRAP)
        footK.visibility = View.GONE
        footCall = footK
        inner.addTo(footK, MATCH, WRAP)

        outer.addView(inner)
        card = outer

        val sh = screenH()
        val kb = imeTop() ?: (if (focusedInput() == null) sh - dp(16) else (sh * 0.55f).toInt())
        addView(outer, overlayParams(resources.displayMetrics.widthPixels - dp(24), WindowManager.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL, 0, sh - kb + dp(8)))
    }

    /** Shows the list of languages you can speak, so the right one is chosen on purpose. */
    private fun pickLanguage(onDone: () -> Unit) {
        val names = Langs.all.map { it.native + "  (" + it.name + ")" }.toTypedArray()
        val d = android.app.AlertDialog.Builder(android.view.ContextThemeWrapper(this, android.R.style.Theme_DeviceDefault_Dialog_Alert))
            .setTitle("I speak…")
            .setSingleChoiceItems(names, langIdx) { dlg, which ->
                langIdx = which
                Prefs.setImeLang(this, Langs.all[which].code)
                dlg.dismiss()
                onDone()
            }
            .create()
        d.window?.setType(WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY)
        d.show()
    }

    private fun langLabel() = Langs.all[langIdx].native + " → English"

    private fun updateChips() {
        modeHint?.text = modeHints[mode.coerceIn(0, modeHints.size - 1)]
        for (i in chips.indices) {
            chips[i].background = rounded(if (i == mode) C.primary else C.darkChip, 18)
        }
    }

    private fun renderMode() {
        updateChips()
        val conv = converter ?: return
        cancelCallTimer()
        val isCal = mode == calMode
        val isCall = mode == callMode
        footNormal?.visibility = if (isCal || isCall) View.GONE else View.VISIBLE
        footCal?.visibility = if (isCal) View.VISIBLE else View.GONE
        footCall?.visibility = if (isCall) View.VISIBLE else View.GONE
        cardStatus?.text = ""
        if (isCall) {
            showCallPreview()
            return
        }
        if (isCal) {
            if (calParsed == null) {
                val p = EventParser.parse(conv.calendarSource())
                calParsed = p
                calTitle = p.title
                calDate = p.date
                calTime = p.time
            }
            showCalendarPreview()
            return
        }
        val asked = mode
        output = ""
        conv.render(asked) { r, err ->
            if (asked != mode) return@render
            if (r != null) {
                output = r
                cardText?.text = r
                cardStatus?.text = ""
            } else {
                cardStatus?.text = err ?: "Something went wrong"
            }
        }
    }

    // ---------------------------------------------------------------- calendar tab

    private fun reminderPlan(): List<LocalDateTime> {
        val style = ReminderPlanner.defaultStyle(calDate, LocalDate.now())
        return ReminderPlanner.plan(LocalDateTime.of(calDate, calTime), style, LocalDateTime.now(), Prefs.config(this))
    }

    private fun showCalendarPreview() {
        val p = calParsed ?: return
        val rems = reminderPlan()
        val sb = StringBuilder()
        sb.append("📅 ").append(calTitle).append("\n")
        sb.append(Fmt.date(calDate)).append(" · ").append(Fmt.time(calTime)).append("\n")
        if (rems.isEmpty()) {
            sb.append("No reminder time left before the event")
        } else {
            sb.append("🔔 ")
            sb.append(rems.joinToString("  ·  ") { r ->
                if (r.toLocalDate() == calDate) Fmt.time(r.toLocalTime())
                else Fmt.short(r.toLocalDate()) + " " + Fmt.time(r.toLocalTime())
            })
        }
        cardText?.text = sb.toString()
        cardStatus?.text = when {
            !p.hadTime -> "No time heard, using " + Fmt.time(calTime) + ". Say a time, e.g. \"at 8 pm\"."
            p.amPmGuessed -> "AM or PM was not said. Check it, tap AM ⇄ PM to flip."
            else -> ""
        }
    }

    private fun saveCalendar() {
        if (calParsed == null) return
        val at = LocalDateTime.of(calDate, calTime)
        val style = ReminderPlanner.defaultStyle(calDate, LocalDate.now())
        val rems = reminderPlan()
        val ev = EventItem(System.currentTimeMillis(), calTitle, at, style, rems)
        EventStore.add(this, ev)
        Reminders.ensureChannel(this)
        Reminders.schedule(this, ev)

        var note = "Saved · " + rems.size + (if (rems.size == 1) " reminder" else " reminders")
        if (Prefs.syncPhone(this) && PhoneCalendar.hasPermission(this)) {
            val pid = PhoneCalendar.insert(this, ev)
            if (pid > 0) EventStore.replace(this, ev.copy(phoneId = pid))
        } else if (Prefs.syncPhone(this)) {
            note += ". Open FastChat > Home > step 5 to connect the phone calendar."
        }
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            note += ". Open FastChat > Settings to allow notifications."
        }
        toast(note)
        closeCard()
    }

    // ---------------------------------------------------------------- card actions

    // ---------------------------------------------------------------- call tab

    private fun cancelCallTimer() {
        val t = callTimer
        if (t != null) main.removeCallbacks(t)
        callTimer = null
        callCancelBtn?.visibility = View.GONE
    }

    private fun showCallPreview() {
        callMatches = emptyList()
        callIdx = 0
        callNextBtn?.visibility = View.GONE
        callGoBtn?.visibility = View.GONE
        val heard = converter?.transcript ?: ""
        val spoken = CallParser.parse(heard) ?: heard
        val auto = autoCall
        autoCall = false
        if (!Contacts.hasPermission(this)) {
            cardText?.text = "📞 Calling by name needs Contacts access."
            cardStatus?.text = "Open FastChat > Home > step 6 and tap Allow."
            return
        }
        val found = Contacts.find(this, spoken)
        callMatches = found
        if (found.isEmpty()) {
            cardText?.text = "📞 No contact found for \"" + spoken + "\""
            cardStatus?.text = "Check the name in your Contacts, or say it again."
            return
        }
        showCallMatch()
        if (auto && found.size == 1) startCountdown(found[0])
    }

    private fun showCallMatch() {
        val c = callMatches.getOrNull(callIdx) ?: return
        cardText?.text = "📞 " + c.name + "\n" + c.number
        callGoBtn?.visibility = View.VISIBLE
        callCancelBtn?.visibility = View.GONE
        if (callMatches.size > 1) {
            callNextBtn?.visibility = View.VISIBLE
            cardStatus?.text = callMatches.size.toString() + " contacts match. Tap Next to see the others."
        } else {
            callNextBtn?.visibility = View.GONE
            cardStatus?.text = ""
        }
    }

    private fun startCountdown(c: Contact) {
        var n = 3
        callCancelBtn?.visibility = View.VISIBLE
        val r = object : Runnable {
            override fun run() {
                if (card == null || mode != callMode) return
                if (n <= 0) {
                    dial(c)
                    return
                }
                cardStatus?.text = "Calling " + c.name + " in " + n + "…  tap Cancel to stop"
                n--
                main.postDelayed(this, 1000)
            }
        }
        callTimer = r
        main.post(r)
    }

    private fun dial(c: Contact) {
        val uri = android.net.Uri.parse("tel:" + android.net.Uri.encode(c.number))
        val action = if (Contacts.canCallDirectly(this)) Intent.ACTION_CALL else Intent.ACTION_DIAL
        try {
            startActivity(Intent(action, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            closeCard()
        } catch (e: Exception) {
            toast("Could not start the call")
        }
    }

    private fun closeCard() {
        cancelCallTimer()
        removeView(card)
        card = null
        cardText = null
        cardStatus = null
        footNormal = null
        footCal = null
        footCall = null
        callNextBtn = null
        callCancelBtn = null
        callGoBtn = null
        state = 0
        refresh()
    }

    private fun copyOut() {
        if (output.isBlank()) return
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("FastChat", output))
        cardStatus?.text = "Copied"
    }

    // ---------------------------------------------------------------- insert + send (any app)

    /** send = true also presses Send in the app. */
    private fun insert(send: Boolean) {
        val text = output
        if (text.isBlank()) return
        val node = focusedInput()
        var ok = false
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("FastChat", text))
        if (node != null) {
            ok = node.performAction(AccessibilityNodeInfo.ACTION_PASTE)
            if (!ok) {
                val current = if (node.isShowingHintText) "" else (node.text?.toString() ?: "")
                val args = Bundle()
                args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, current + text)
                ok = node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
            }
        }
        if (!ok) toast("Could not type it. The text is copied, paste it.")
        Prefs.addHistory(this, text)
        closeCard()
        if (send && ok) main.postDelayed({ trySend(0) }, 300)
    }

    private val sendWords = setOf(
        "send", "send message", "send sms", "send mms", "send now", "send reply", "send email",
        "send chat", "post", "reply", "submit", "भेजें", "भेजे", "भेजो"
    )

    private fun looksLikeSend(n: AccessibilityNodeInfo): Boolean {
        val cd = n.contentDescription?.toString()?.trim()?.lowercase()
        val tx = n.text?.toString()?.trim()?.lowercase()
        if (cd != null && cd.length <= 24 && (cd in sendWords || cd.startsWith("send "))) return true
        if (tx != null && tx.length <= 24 && tx in sendWords) return true
        val id = n.viewIdResourceName?.lowercase()
        if (id != null) {
            val s = id.substringAfter('/')
            if (s.contains("send") && !s.contains("sender") && !s.contains("sent") && !s.contains("resend")) return true
        }
        return false
    }

    private fun collectSend(n: AccessibilityNodeInfo, out: MutableList<AccessibilityNodeInfo>, budget: IntArray) {
        if (budget[0] <= 0) return
        budget[0]--
        if (looksLikeSend(n)) out.add(n)
        for (i in 0 until n.childCount) {
            val c = n.getChild(i) ?: continue
            collectSend(c, out, budget)
        }
    }

    private fun clickable(n: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        var cur = n
        var depth = 0
        while (cur != null && depth < 4) {
            if (cur.isClickable && cur.isEnabled) return cur
            cur = cur.parent
            depth++
        }
        return null
    }

    /** Finds the Send button next to the text box, in any app. */
    private fun findSend(root: AccessibilityNodeInfo, input: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        val found = ArrayList<AccessibilityNodeInfo>()
        collectSend(root, found, intArrayOf(1500))
        if (found.isEmpty()) return null
        val ib = Rect()
        input?.getBoundsInScreen(ib)
        val maxDy = ib.height() * 2 + dp(60)
        var best: AccessibilityNodeInfo? = null
        var bestScore = Int.MAX_VALUE
        for (n in found) {
            val target = clickable(n) ?: continue
            val r = Rect()
            target.getBoundsInScreen(r)
            if (r.width() > resources.displayMetrics.widthPixels / 2) continue
            var score = 0
            if (input != null && !ib.isEmpty) {
                val dy = Math.abs(r.centerY() - ib.centerY())
                if (dy > maxDy) continue
                score = dy
            }
            if (score < bestScore) {
                bestScore = score
                best = target
            }
        }
        return best
    }

    private fun trySend(attempt: Int) {
        val root = rootInActiveWindow
        val input = focusedInput()
        val target = if (root != null) findSend(root, input) else null
        if (target != null) {
            target.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            return
        }
        if (attempt < 2) {
            main.postDelayed({ trySend(attempt + 1) }, 450)
            return
        }
        if (Build.VERSION.SDK_INT >= 30 && input != null) {
            val ok = input.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
            if (!ok) toast("Text added. Tap Send in this app.")
        } else {
            toast("Text added. Tap Send in this app.")
        }
    }
}
