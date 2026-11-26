package com.fastchat.app

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class HomeScreen(private val act: MainActivity) {

    val view: View

    init {
        val scroll = ScrollView(act)
        val body = LinearLayout(act)
        body.orientation = LinearLayout.VERTICAL
        body.setPadding(act.dp(16), act.dp(20), act.dp(16), act.dp(24))
        scroll.addView(body)

        body.addView(act.label("fastchat", 28f, C.primary, true))
        body.addTo(act.label("Speak in your language. Send polished English.", 14f, C.muted), MATCH, WRAP, 0f, 0, 2, 0, 14)

        // ---- Setup card ----
        val setup = act.card()
        setup.addView(act.label("Set up the floating mic", 18f, C.text, true))

        val micOk = ContextCompat.checkSelfPermission(act, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        val enabledServices = Settings.Secure.getString(act.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: ""
        val a11yOn = enabledServices.contains(act.packageName + "/") && enabledServices.contains("BubbleService")

        setup.addTo(stepRow("1. Allow microphone", micOk, "Allow") {
            act.requestPerms(arrayOf(Manifest.permission.RECORD_AUDIO)) { _ -> act.recreate() }
        }, MATCH, WRAP, 0f, 0, 10, 0, 0)
        setup.addTo(stepRow("2. Turn on FastChat mic button", a11yOn, "Open") {
            act.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }, MATCH, WRAP, 0f, 0, 6, 0, 0)
        setup.addTo(
            act.label(
                "In that list open FastChat and switch it on. If Android says \"Restricted setting\": Phone Settings > Apps > FastChat > ⋮ menu > Allow restricted settings, then try again.",
                12f, C.muted
            ), MATCH, WRAP, 0f, 0, 4, 0, 0
        )

        // speaking language
        val langRow = LinearLayout(act)
        langRow.orientation = LinearLayout.HORIZONTAL
        langRow.gravity = Gravity.CENTER_VERTICAL
        langRow.addTo(act.label("3. I speak", 15f, C.text), 0, WRAP, 1f)
        val langBtn = act.pill(Langs.all[Langs.indexOf(Prefs.imeLang(act))].native, C.primarySoft, C.primary) {}
        langBtn.setOnClickListener {
            val next = (Langs.indexOf(Prefs.imeLang(act)) + 1) % Langs.all.size
            Prefs.setImeLang(act, Langs.all[next].code)
            langBtn.text = Langs.all[next].native
        }
        langRow.addTo(langBtn, WRAP, WRAP)
        setup.addTo(langRow, MATCH, WRAP, 0f, 0, 10, 0, 0)

        val packs = act.label("", 12f, C.muted)
        setup.addTo(act.pill("4. Download offline language packs", C.primarySoft, C.primary) {
            downloadPacks(packs)
        }, MATCH, WRAP, 0f, 0, 12, 0, 0)
        setup.addTo(packs, MATCH, WRAP, 0f, 0, 6, 0, 0)
        setup.addTo(stepRow("5. Connect phone calendar & reminders", PhoneCalendar.hasPermission(act), "Allow") {
            val perms = ArrayList<String>()
            perms.add(Manifest.permission.READ_CALENDAR)
            perms.add(Manifest.permission.WRITE_CALENDAR)
            if (android.os.Build.VERSION.SDK_INT >= 33) perms.add(Manifest.permission.POST_NOTIFICATIONS)
            act.requestPerms(perms.toTypedArray()) { _ ->
                PhoneCalendar.syncPending(act)
                act.recreate()
            }
        }, MATCH, WRAP, 0f, 0, 12, 0, 0)
        body.addTo(setup, MATCH, WRAP, 0f, 0, 0, 0, 14)

        // ---- How to use ----
        val how = act.card()
        how.addView(act.label("How to use", 18f, C.text, true))
        how.addTo(
            act.label(
                "Open any chat and tap the message box. A round 🎤 button appears on the right. Tap it, speak, tap ✓. Pick Neutral, Casual, Formal, Hinglish or हिंदी, then tap Insert ↵ to put it in the chat and send.",
                14f, C.muted
            ), MATCH, WRAP, 0f, 0, 6, 0, 8
        )
        how.addTo(act.label("What the buttons do", 15f, C.text, true), MATCH, WRAP, 0f, 0, 4, 0, 4)
        how.addTo(
            act.label(
                "• Neutral: clear, plain English\n• Casual: friendly, like texting a friend\n• Formal: polite and professional\n• Hinglish: Hindi in English letters\n• हिंदी: Hindi in Devanagari\n• 📅 Calendar: say an event like \"Meeting with Faraaz Sir on 26 Jan at 8\" and tap Save. FastChat sets the reminders and adds it to your phone calendar.\n• Edit: change the text before inserting\n• ⧉ Copy: copy the text\n• Insert ↵: put the text in the chat and send it",
                13f, C.muted
            ), MATCH, WRAP, 0f, 0, 0, 0, 10
        )
        val et = EditText(act)
        et.hint = "Try it here: tap this box"
        et.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        et.minLines = 2
        how.addView(et)
        body.addTo(how, MATCH, WRAP, 0f, 0, 0, 0, 14)

        // ---- History ----
        val hist = act.card()
        hist.addView(act.label("History", 18f, C.text, true))
        val items = Prefs.history(act)
        if (items.isEmpty()) {
            hist.addTo(act.label("Texts you insert will show here.", 13f, C.muted), MATCH, WRAP, 0f, 0, 6, 0, 0)
        } else {
            val fmt = SimpleDateFormat("h:mma · dd-MM-yy", Locale.ENGLISH)
            for (h in items.take(15)) {
                val row = LinearLayout(act)
                row.orientation = LinearLayout.VERTICAL
                row.setPadding(0, act.dp(10), 0, act.dp(10))
                row.addView(act.label(h.text, 15f, C.text))
                row.addTo(act.label(fmt.format(Date(h.ts)) + "  ·  tap to copy", 11f, C.muted), MATCH, WRAP, 0f, 0, 3, 0, 0)
                row.setOnClickListener {
                    val cm = act.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("FastChat", h.text))
                    act.toast("Copied")
                }
                hist.addTo(row, MATCH, WRAP, 0f, 0, 4, 0, 0)
            }
            hist.addTo(act.pill("Clear history", Color.parseColor("#FDECEC"), C.danger) {
                Prefs.clearHistory(act)
                act.recreate()
            }, MATCH, WRAP, 0f, 0, 10, 0, 0)
        }
        body.addTo(hist, MATCH, WRAP)

        view = scroll
    }

    private fun stepRow(text: String, done: Boolean, btn: String, onClick: () -> Unit): View {
        val row = LinearLayout(act)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.addTo(act.label(text, 15f, C.text), 0, WRAP, 1f)
        if (done) {
            row.addTo(act.label("✓ Done", 14f, Color.parseColor("#16A34A"), true), WRAP, WRAP)
        } else {
            row.addTo(act.pill(btn, C.primary, Color.WHITE, onClick), WRAP, WRAP)
        }
        return row
    }

    private fun downloadPacks(status: TextView) {
        val pairs = listOf("hi" to "en", "kn" to "en", "te" to "en", "ta" to "en", "en" to "hi")
        fun next(i: Int) {
            if (i >= pairs.size) {
                status.text = "All language packs ready. FastChat now works offline."
                return
            }
            val p = pairs[i]
            status.text = "Downloading ${p.first} → ${p.second} (${i + 1}/${pairs.size})…"
            Translate.prefetch(p.first, p.second) { ok ->
                if (ok) {
                    next(i + 1)
                } else {
                    status.text = "Download failed. Check internet and try again."
                }
            }
        }
        next(0)
    }
}
