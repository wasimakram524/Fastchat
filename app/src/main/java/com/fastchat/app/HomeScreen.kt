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
            val names = Langs.all.map { it.native + "  (" + it.name + ")" }.toTypedArray()
            androidx.appcompat.app.AlertDialog.Builder(act)
                .setTitle("I speak…")
                .setSingleChoiceItems(names, Langs.indexOf(Prefs.imeLang(act))) { dlg, which ->
                    Prefs.setImeLang(act, Langs.all[which].code)
                    langBtn.text = Langs.all[which].native
                    dlg.dismiss()
                }
                .show()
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
        setup.addTo(stepRow("6. Allow calling by name (contacts)", Contacts.hasPermission(act) && Contacts.canCallDirectly(act), "Allow") {
            act.requestPerms(arrayOf(Manifest.permission.READ_CONTACTS, Manifest.permission.CALL_PHONE)) { _ -> act.recreate() }
        }, MATCH, WRAP, 0f, 0, 10, 0, 0)
        body.addTo(setup, MATCH, WRAP, 0f, 0, 0, 0, 14)

        // ---- How to use ----
        val how = act.card()
        how.addView(act.label("How to use FastChat", 18f, C.text, true))
        fun section(title: String, text: String) {
            how.addTo(act.label(title, 15f, C.text, true), MATCH, WRAP, 0f, 0, 12, 0, 3)
            how.addTo(act.label(text, 13f, C.muted), MATCH, WRAP, 0f, 0, 0, 0, 0)
        }
        section(
            "First, give these permissions (one time)",
            "1) Microphone: tap Allow in step 1 above, then Allow on the Android popup. This lets FastChat hear you.\n" +
                "2) Mic button: tap Open in step 2 → Installed apps → FastChat → switch On → Allow. This lets the 🎤 appear in other apps. If it says \"Restricted setting\", go to Phone Settings → Apps → FastChat → ⋮ → Allow restricted settings, then try again.\n" +
                "3) Calendar and notifications: tap Allow in step 5. This saves events to your phone calendar and lets reminders ring.\n" +
                "4) Contacts and calls: tap Allow in step 6 if you want to call people by voice.\n" +
                "After this, open any app and tap a text box. The 🎤 icon appears on the right. Tap it and speak."
        )
        section(
            "1. Speak and send in any app",
            "1) Open WhatsApp or any app and tap the message box.\n" +
                "2) A round 🎤 button appears on the right. Tap it.\n" +
                "3) Speak in your language, then tap ✓.\n" +
                "4) The card opens with your text in English. Choose a mode, then tap Insert ↵. The text goes into the chat and is sent."
        )
        section(
            "2. The modes",
            "• Neutral: clear, plain English\n• Casual: friendly, like texting a friend\n• Formal: polite and professional\n" +
                "• Hinglish: Hindi in English letters\n• हिंदी: Hindi in Devanagari\n" +
                "The card remembers the mode you used last."
        )
        section(
            "3. Edit, copy, insert",
            "• ✎ Edit: change the text before you insert it\n• ⧉ Copy: copy the text without inserting\n• Insert ↵: put it in the message box and send. It works in WhatsApp, SMS, email, Instagram and other apps. If an app has no send button FastChat can find, it just inserts the text.\n• ✕ at the top closes the card."
        )
        section(
            "4. Save an event by voice (📅 Calendar tab on the card)",
            "1) Tap the message box, tap 🎤 and say it, for example \"Meeting with Faraaz Sir on 26 January 2027 at 8\" or \"Tonight at 8 message Faraaz hi\".\n" +
                "2) Tap the 📅 Calendar tab on the card. You see the title, date, time and reminders.\n" +
                "3) If the time is wrong, tap AM ⇄ PM. Then tap Save to calendar ✓."
        )
        section(
            "Call by voice (like Siri)",
            "1) Tap the 🎤 button (it stays on your screen, drag it anywhere) and say \"Call Ibrahim\" or \"फराज सर को कॉल करो\".\n" +
                "2) The card opens on the 📞 Call tab and shows the contact it found.\n" +
                "3) If only one contact matches, FastChat calls in 3 seconds. Tap Cancel to stop it.\n" +
                "4) If more than one matches, tap Next ▸ to choose, then tap 📞 Call.\n" +
                "It matches names in Hindi or English, and ignores Sir, Madam, Bhai and Ji. Allow step 6 first."
        )
        section(
            "5. Reminders",
            "• Event on a later day: reminders at 6 AM, 6 PM and 7 PM on that day, plus 10 minutes before.\n• Event today: one reminder 10 minutes before.\n• Change these times in Settings.\n• Events are also added to your phone calendar, which Google Calendar syncs. Allow it in step 5 above."
        )
        section(
            "6. Calendar tab in the app",
            "• Bottom tab Calendar: tap a date to see its events.\n• Type or speak an event at the bottom and tap Add. Check the details and confirm.\n• Tap ✕ on an event to delete it. Its reminders and phone calendar entry are removed too."
        )
        section(
            "7. Sounds",
            "Settings → Sounds. Choose one sound for meetings (rings like an alarm until you dismiss it) and a different sound for other reminders. Tap each one to hear the choices."
        )
        section(
            "8. Names and special words",
            "Settings → Names. Type a name once with the right spelling, for example Faraaz, and tap Add. FastChat then fixes similar spellings like Faraz or Pharaj."
        )
        section(
            "9. Good to know",
            "• Step 3 above sets the language you speak. Change it any time.\n• Step 4 downloads language packs once. After that, translation works without internet.\n• If the 🎤 does not appear after an update, switch FastChat off and on again in Accessibility.\n• Passwords are never read, and FastChat has no server. Your data stays on your phone."
        )
        how.addTo(act.label("Try it here", 15f, C.text, true), MATCH, WRAP, 0f, 0, 14, 0, 0)
        val et = EditText(act)
        et.hint = "Tap this box, then tap the 🎤"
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
