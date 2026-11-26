package com.fastchat.app

import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {

    private lateinit var content: FrameLayout
    private val tabViews = ArrayList<TextView>()
    private var calendarScreen: CalendarScreen? = null
    private var permCallback: ((Boolean) -> Unit)? = null

    private val permLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
            val cb = permCallback
            permCallback = null
            cb?.invoke(res.values.all { it })
        }

    private var soundCb: (() -> Unit)? = null
    private var soundMeeting = true
    private val soundLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
            if (res.resultCode == RESULT_OK) {
                @Suppress("DEPRECATION")
                val uri: android.net.Uri? = res.data?.getParcelableExtra(android.media.RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
                Prefs.setSound(this, soundMeeting, uri?.toString() ?: "silent")
                Reminders.ensureChannel(this)
                soundCb?.invoke()
            }
        }

    /** Opens the phone's sound list so the person can choose the meeting or reminder sound. */
    fun pickSound(meeting: Boolean, cb: () -> Unit) {
        soundMeeting = meeting
        soundCb = cb
        val i = android.content.Intent(android.media.RingtoneManager.ACTION_RINGTONE_PICKER)
        i.putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_TYPE,
            if (meeting) android.media.RingtoneManager.TYPE_ALARM else android.media.RingtoneManager.TYPE_NOTIFICATION)
        i.putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
        i.putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, true)
        i.putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, Reminders.soundUri(this, meeting))
        soundLauncher.launch(i)
    }

    /** Asks for permissions if needed, then calls cb(true/false). */
    fun requestPerms(perms: Array<String>, cb: (Boolean) -> Unit) {
        val missing = perms.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isEmpty()) {
            cb(true)
            return
        }
        permCallback = cb
        permLauncher.launch(missing.toTypedArray())
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Reminders.ensureChannel(this)

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(C.bgLight)

        content = FrameLayout(this)
        root.addTo(content, MATCH, 0, 1f)

        val bar = LinearLayout(this)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.setBackgroundColor(Color.WHITE)
        bar.setPadding(dp(8), dp(8), dp(8), dp(8))
        val names = listOf("Home", "Calendar", "Settings")
        for (i in names.indices) {
            val t = TextView(this)
            t.text = names[i]
            t.textSize = 14f
            t.gravity = Gravity.CENTER
            t.setPadding(dp(8), dp(10), dp(8), dp(10))
            t.setOnClickListener { showTab(i) }
            tabViews.add(t)
            bar.addTo(t, 0, WRAP, 1f, 4, 0, 4, 0)
        }
        root.addTo(bar, MATCH, WRAP)
        setContentView(root)

        showTab(0)
    }

    override fun onResume() {
        super.onResume()
        PhoneCalendar.syncPending(this)
        // refresh the setup checklist when coming back from system settings
        if (tabViews.isNotEmpty() && currentTab == 0) showTab(0)
    }

    override fun onDestroy() {
        calendarScreen?.destroy()
        super.onDestroy()
    }

    private var currentTab = 0

    private fun showTab(i: Int) {
        currentTab = i
        calendarScreen?.destroy()
        calendarScreen = null
        content.removeAllViews()
        val v: View = when (i) {
            0 -> HomeScreen(this).view
            1 -> {
                val s = CalendarScreen(this)
                calendarScreen = s
                s.view
            }
            else -> SettingsScreen(this).view
        }
        content.addView(v, FrameLayout.LayoutParams(MATCH, MATCH))
        for (k in tabViews.indices) {
            val sel = k == i
            tabViews[k].setTextColor(if (sel) C.primary else C.muted)
            tabViews[k].background = if (sel) rounded(C.primarySoft, 22) else null
        }
    }
}
