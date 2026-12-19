package dev.reelguard

import android.Manifest
import android.app.TimePickerDialog
import android.app.admin.DevicePolicyManager
import android.content.Intent
import android.content.pm.PackageManager
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.text.InputFilter
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.MotionEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.button.MaterialButton
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.roundToInt

class MainActivity : AppCompatActivity() {
    private val store by lazy { GuardStore(this) }
    private val unlock by lazy { UnlockManager(store) }
    private val handler = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private val touchGuard = TouchGuard()
    private val secretFields = mutableListOf<EditText>()

    override fun dispatchTouchEvent(event: MotionEvent): Boolean =
        touchGuard.rejects(event) || super.dispatchTouchEvent(event)
    private val green = Color.rgb(17, 76, 65)
    private val ink = Color.rgb(25, 44, 40)
    private val muted = Color.rgb(74, 98, 91)
    private val lime = Color.rgb(207, 255, 169)
    private val mint = Color.rgb(224, 241, 231)
    private lateinit var scroll: ScrollView
    private lateinit var body: LinearLayout
    private enum class Page { SETUP, ACCESS, DISCLOSURE, PRIVACY, DASHBOARD, REQUEST, CONFIRM, HISTORY }
    private var page = Page.SETUP
    private var busy = false
    private var resumed = false
    private var counter: TextView? = null
    private var timer: TextView? = null
    private var lastPhase = Phase.LOCKED
    private var wasNight = false
    private var accessState = false
    private val detecting get() = ReelGuardService.connected && store.consented
    private val ready get() = detecting && store.overlaysEnabled
    private val battery get() = getSystemService(PowerManager::class.java)
        .isIgnoringBatteryOptimizations(packageName)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.protect()
        WindowCompat.setDecorFitsSystemWindows(window, false)
        scroll = ScrollView(this).apply { isFillViewport = true }
        body = column()
        scroll.addView(body, android.widget.FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        setContentView(scroll)
        ViewCompat.setOnApplyWindowInsetsListener(scroll) { view, insets ->
            val bars: Insets = insets.getInsets(WindowInsetsCompat.Type.systemBars() or
                WindowInsetsCompat.Type.displayCutout() or WindowInsetsCompat.Type.ime())
            val pad = maxOf(dp(20), (view.resources.displayMetrics.widthPixels - dp(530)) / 2)
            view.setPadding(pad + bars.left, bars.top + dp(12), pad + bars.right, bars.bottom + dp(24))
            insets
        }
    }

    override fun onResume() {
        super.onResume()
        resumed = true
        if (unlock.configured) {
            ProtectionMonitor.schedule(this)
            ProtectionMonitor.check(this)
        }
        if (!busy) startPage()
        handler.post(tick)
    }

    override fun onPause() {
        secretFields.forEach { it.text.clear() }
        resumed = false
        handler.removeCallbacks(tick)
        super.onPause()
    }

    override fun onDestroy() {
        worker.shutdown()
        super.onDestroy()
    }

    private fun startPage() = render(when {
        !unlock.configured -> Page.SETUP
        !ready -> Page.ACCESS
        else -> Page.DASHBOARD
    })

    private val tick = object : Runnable {
        override fun run() {
            if (!resumed) return
            if (page == Page.DASHBOARD || page == Page.ACCESS) {
                val state = unlock.state()
                if (accessState != ready) startPage()
                else if (state.phase != lastPhase || wasNight != (unlock.night.available(store.now().wall) == 0L))
                    render(page)
                else {
                    counter?.let { if (it.text.toString() != store.today.toString()) it.text = store.today.toString() }
                    timer?.text = duration(state.remaining)
                }
            }
            handler.postDelayed(this, 1000)
        }
    }

    private fun duration(ms: Long): String {
        val seconds = (ms + 999) / 1000
        return String.format(Locale.ROOT, "%02d:%02d:%02d", seconds / 3600,
            (seconds / 60) % 60, seconds % 60)
    }

    private fun render(next: Page) {
        page = next
        accessState = ready
        lastPhase = unlock.state().phase
        wasNight = unlock.configured && unlock.night.available(store.now().wall) == 0L
        timer = null
        counter = null
        secretFields.forEach { it.text.clear() }
        secretFields.clear()
        body.removeAllViews()
        val header = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        header.addView(ImageView(this).apply { setImageResource(R.drawable.ic_guard) }, dp(38), dp(38))
        header.addView(label("ReelGuard", 21, ink, true).apply { setPadding(dp(10), 0, 0, 0) })
        body.row(header, 4)
        when (next) {
            Page.SETUP -> credentials(true)
            Page.ACCESS -> permissions()
            Page.DISCLOSURE -> disclosure()
            Page.PRIVACY -> privacy()
            Page.DASHBOARD -> dashboard()
            Page.REQUEST -> credentials(false)
            Page.CONFIRM -> credentials(false, confirming = true)
            Page.HISTORY -> history()
        }
        scroll.post { scroll.scrollTo(0, 0) }
    }

    private fun credentials(setup: Boolean, confirming: Boolean = false) {
        val intro = card(green)
        intro.line(when {
            setup -> "Strict Mode"
            confirming -> "Approve the pause"
            else -> "Request unlock"
        }, 28, Color.WHITE, true, 0)
        intro.line(when {
            setup -> "Ask someone you trust to set and keep the passphrase. They’ll need to enter it twice for each pause, with a waiting period in between."
            confirming -> "Enter the same passphrase again. Blocking resumes after one hour or at bedtime, whichever comes first."
            else -> "This starts a ${unlock.hours}-hour wait. A new request replaces the previous one. Blocking stays on until a second approval outside night hours."
        }, 16, lime)
        var bed = 22 * 60
        var wake = 9 * 60
        var hours = 48
        val setupControls = mutableListOf<View>()
        if (setup) {
            body.line("Waiting period", 18, ink, true, 20)
            val choice = body.button("48 hours · Change", false)
            setupControls.add(choice)
            choice.setOnClickListener {
                hours = if (hours == 48) 72 else 48
                choice.text = "$hours hours · Change"
            }
            body.line("Night lock", 18, ink, true, 12)
            body.line("No pauses during these hours. Times stay in ${ZoneId.systemDefault().id} even when travelling.", 14, muted)
            fun picker(title: String, value: Int, save: (Int) -> Unit) {
                var minutes = value
                fun caption() = "$title   ·   ${LocalTime.of(minutes / 60, minutes % 60)}"
                val button = body.button(caption(), false)
                setupControls.add(button)
                button.setOnClickListener {
                    val guard = TouchGuard()
                    val dialog = object : TimePickerDialog(this, { _, hour, minute ->
                        minutes = hour * 60 + minute
                        save(minutes)
                        button.text = caption()
                    }, minutes / 60, minutes % 60, true) {
                        override fun dispatchTouchEvent(event: MotionEvent): Boolean =
                            guard.rejects(event) || super.dispatchTouchEvent(event)
                    }
                    dialog.window?.protect()
                    dialog.show()
                }
            }
            picker("Lock from", bed) { bed = it }
            picker("Until", wake) { wake = it }
            body.line("These choices and the passphrase are fixed after setup. Android controls stay available.", 14, muted)
        }
        body.line("PIN or passphrase", 18, ink, true, 20)
        fun field(prompt: String) = EditText(this).apply {
            hint = prompt
            isSingleLine = true
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            filters = arrayOf(InputFilter.LengthFilter(128))
            isSaveEnabled = false
            filterTouchesWhenObscured = true
            if (Build.VERSION.SDK_INT >= 30) importantForContentCapture = View.IMPORTANT_FOR_CONTENT_CAPTURE_NO
            if (Build.VERSION.SDK_INT >= 34) setAccessibilityDataSensitive(View.ACCESSIBILITY_DATA_SENSITIVE_YES)
            secretFields.add(this)
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
            imeOptions = imeOptions or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
            minimumHeight = dp(54)
            body.row(this, 6)
        }
        val first = field(if (setup) "6–128 characters" else "Enter passphrase")
        val confirm = if (setup) field("Repeat passphrase") else null
        val message = body.line("", 14, Color.rgb(159, 52, 40), false, 4)
        val action = body.button(when {
            setup -> "Save and continue"
            confirming -> "Approve pause"
            else -> "Start ${unlock.hours}-hour wait"
        })
        val cancel = if (setup) null else body.button("Cancel", false) { render(Page.DASHBOARD) }
        if (setup) body.button("Privacy policy", false) { render(Page.PRIVACY) }
        action.setOnClickListener {
            if (busy) return@setOnClickListener
            if (setup && bed == wake) {
                message.text = "Choose two different times for night lock."
                return@setOnClickListener
            }
            val secret = CharArray(first.length()) { first.text[it] }
            if (secret.size < 6 || secret.all { it.isWhitespace() } ||
                (confirm != null && (confirm.length() != secret.size ||
                    secret.indices.any { secret[it] != confirm.text[it] }))) {
                secret.fill('\u0000')
                message.text = if (setup) "Use at least six characters and match both entries." else "Check the passphrase."
                return@setOnClickListener
            }
            busy = true
            action.isEnabled = false
            cancel?.isEnabled = false
            first.text.clear()
            confirm?.text?.clear()
            message.text = "Checking…"
            getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(first.windowToken, 0)
            val night = Night(bed, wake)
            setupControls.forEach { it.isEnabled = false }
            worker.execute {
                val result = try {
                    if (setup) {
                        unlock.setup(secret, hours, night)
                        Outcome.SAVED
                    } else unlock.submit(secret, confirming)
                } catch (_: Exception) { null } finally { secret.fill('\u0000') }
                runOnUiThread {
                    if (isDestroyed || isFinishing) return@runOnUiThread
                    busy = false
                    action.isEnabled = true
                    cancel?.isEnabled = true
                    setupControls.forEach { it.isEnabled = true }
                    when (result) {
                        Outcome.SAVED -> {
                            ProtectionMonitor.schedule(this)
                            ProtectionMonitor.check(this)
                            render(if (setup) Page.ACCESS else Page.DASHBOARD)
                        }
                        Outcome.INCORRECT, Outcome.THROTTLED -> {
                            val delay = unlock.cooldown()
                            message.text = if (delay > 0) "Too many attempts. Retry in ${duration(delay)}."
                                else "Incorrect passphrase. Please try again."
                        }
                        Outcome.NIGHT -> message.text = "Night lock is active. Try again after it ends."
                        Outcome.EXPIRED -> message.text = "This request is no longer ready."
                        Outcome.CLOCK -> message.text = "Android’s boot clock is unavailable."
                        null -> message.text = "Secure storage unavailable. Unlock your device and retry."
                    }
                }
            }
        }
    }

    private fun disclosure() {
        body.line("How ReelGuard uses Accessibility", 26, ink, true, 20)
        body.line("Android can give this service access to sensitive screen content and let it act on your behalf.", 16, ink)
        val notice = card()
        notice.line("What it reads", 18, ink, true, 0)
        notice.line("ReelGuard checks the active app and reads Instagram control labels, IDs, positions and selection state. It uses these to recognize Reels and detect when you leave Instagram.", 15, muted)
        notice.line("What it does", 18, ink, true, 16)
        notice.line("When the Reels viewer appears, ReelGuard selects Home or presses Back. Optional overlays intercept touches on the Reels tab and swipe edge and show a counter.", 15, muted)
        notice.line("What stays on your phone", 18, ink, true, 16)
        notice.line("Screen content is processed in memory and never saved or shared. Only counts, settings and activity history are kept for this feature. You can withdraw consent here or disable the service in Android Settings.", 15, muted)
        body.button(if (ReelGuardService.connected) "Agree and start detection" else "Agree and open Accessibility") {
            store.setAccess(true, store.overlaysEnabled)
            ProtectionMonitor.check(this)
            render(Page.ACCESS)
            if (!ReelGuardService.connected) settings(Settings.ACTION_ACCESSIBILITY_SETTINGS)
        }
        body.button("Decline", false) { render(Page.ACCESS) }
    }

    private fun privacy() {
        body.line("ReelGuard privacy policy", 26, ink, true, 20)
        body.line("ReelGuard runs offline. It has no ads, tracking or account. The developer receives no app data.", 16, muted)
        val policy = card()
        policy.line("Screen access", 18, ink, true, 0)
        policy.line("With consent, Accessibility checks the active app and Instagram controls to exit Reels. Optional overlays handle tab and edge touches. Screen content and touch coordinates are never stored or shared.", 15, muted)
        policy.line("Local data", 18, ink, true, 16)
        policy.line("App storage holds a passphrase verifier, settings, timers, counters, permission status and the last 100 history entries. Clear app data or uninstall to delete them. Android controls Accessibility, notifications and optional Device Admin. Deactivate admin before uninstalling.", 15, muted)
        policy.line("Contact the maintainer at github.com/krithikvarshan1/ReelGuard/security. Never send your passphrase or private screen content.", 15, muted)
        body.button("Back") { render(if (unlock.configured) Page.ACCESS else Page.SETUP) }
    }

    private fun permissions() {
        body.line(if (ready) "Review access" else "Finish protection", 29, ink, true, 24)
        body.line("ReelGuard works locally. Android controls access and removal.", 16, muted)
        val service = card()
        service.line("1   Accessibility", 19, ink, true, 0)
        service.line("Finds the Reels viewer and returns to Home or goes back. Detection needs your consent here and Android’s permission.", 15, muted)
        if (!store.consented) {
            service.button("Review Accessibility use") { render(Page.DISCLOSURE) }
        } else {
            service.button(if (detecting) "Connected · Review in Settings" else "Open Accessibility",
                !detecting) { settings(Settings.ACTION_ACCESSIBILITY_SETTINGS) }
            service.button("Withdraw consent", false) {
                store.setAccess(false, false)
                ProtectionMonitor.check(this)
                render(Page.ACCESS)
            }
        }
        if (!store.consented && ReelGuardService.connected) {
            service.line("Detection is off. You can also disconnect the service in Android Settings.", 14, muted)
            service.button("Review in Android Settings", false) { settings(Settings.ACTION_ACCESSIBILITY_SETTINGS) }
        }
        val overlay = card()
        overlay.line("2   Touch overlays", 19, ink, true, 0)
        overlay.line("Uses the Accessibility service to cover the Reels tab, intercept every touch starting in the narrow swipe strip and show your session count. Viewer detection works without overlays.", 15, muted)
        if (store.consented) {
            val allowed = store.overlaysEnabled
            overlay.button(if (allowed) "Turn off overlays" else "Enable overlays", !allowed) {
                store.setAccess(true, !allowed)
                ProtectionMonitor.check(this)
                render(Page.ACCESS)
            }
        } else overlay.line("Review Accessibility use first.", 14, muted)
        body.button("Privacy policy", false) { render(Page.PRIVACY) }
        optionalAccess()
        batteryCard()
        body.button(if (ready) "Done" else "View dashboard anyway", ready) { render(Page.DASHBOARD) }
    }

    private fun optionalAccess() {
        val admin = card()
        val active = GuardAdminReceiver.enabled(this)
        admin.line("Device Admin · " + if (active) "Active" else "Optional", 18, ink, true, 0)
        admin.line(getString(R.string.admin_description), 15, muted)
        if (active) {
            admin.button("Review in Security settings", false) { settings(Settings.ACTION_SECURITY_SETTINGS) }
        } else if (packageManager.hasSystemFeature(PackageManager.FEATURE_DEVICE_ADMIN)) {
            admin.button("Review Device Admin", false) {
                val intent = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
                    .putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, GuardAdminReceiver.component(this))
                    .putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, getString(R.string.admin_description))
                try { startActivity(intent) } catch (_: RuntimeException) {
                    Toast.makeText(this, "Device Admin is unavailable on this device.", Toast.LENGTH_LONG).show()
                }
            }
        } else admin.line("Unavailable on this device", 14, muted)
        val reminders = card()
        reminders.line("Protection reminders", 18, ink, true, 0)
        reminders.line("Local alerts when access is missing or Device Admin is deactivated. Android may delay checks.", 15, muted)
        reminders.button(if (ProtectionMonitor.notifications(this)) "Review notifications" else "Allow reminders", false) {
            if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED && !store.prefs.getBoolean("asked", false)) {
                store.prefs.edit().putBoolean("asked", true).apply()
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 48)
            } else {
                val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
                try { startActivity(intent) } catch (_: RuntimeException) {
                    settings(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, true)
                }
            }
        }
    }

    private fun batteryCard() {
        val power = card()
        power.line("Battery access · Optional", 18, ink, true, 0)
        power.line(if (battery) "Battery optimisation is off for ReelGuard."
            else "If your phone stops the service, choose All apps → ReelGuard → Don’t optimise. This may use more battery.", 15, muted)
        power.button("Review battery settings", false) { settings(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS) }
    }

    private fun dashboard() {
        val paused = lastPhase == Phase.PAUSED
        val summary = card(green)
        summary.line(when {
            paused -> "Protection paused"
            ready -> "Protection on"
            detecting -> "Partial protection"
            else -> "Protection off"
        }, 21, lime, true, 0)
        counter = summary.line(store.today.toString(), 58, Color.WHITE, true, 14)
        summary.line("Blocked attempts today", 16, Color.WHITE, false, 0)
        summary.line("Strict Mode   ·   ${unlock.hours}-hour wait", 15, lime, true, 14)
        val plan = card()
        plan.line(when (lastPhase) {
            Phase.LOCKED -> "Two-stage unlock"
            Phase.WAITING -> "Second approval available in"
            Phase.READY -> if (wasNight) "Waiting for morning" else "Ready for second approval"
            Phase.PAUSED -> "Protection resumes in"
        }, 18, ink, true, 0)
        when (lastPhase) {
            Phase.LOCKED -> plan.line("Start the wait with your passphrase. Enter it again after the wait for a pause of up to one hour.", 15, muted)
            Phase.READY -> plan.line("Blocking stays on until your trusted person enters the passphrase again outside night hours.", 15, muted)
            else -> timer = plan.line(duration(unlock.state().remaining), 30, green, true)
        }
        plan.line(if (wasNight) "Night lock active" else "Night lock", 15, green, true, 14)
        plan.line(unlock.night.toString(), 14, muted, false, 2)
        if (lastPhase == Phase.READY && !wasNight)
            plan.button("Second approval") { render(Page.CONFIRM) }
        plan.button(if (lastPhase == Phase.LOCKED) "Request unlock" else "Restart unlock request",
            lastPhase == Phase.LOCKED) { render(Page.REQUEST) }
        if (lastPhase != Phase.LOCKED) plan.button(if (paused) "Resume now" else "Cancel request", false) {
            unlock.cancel()
            render(Page.DASHBOARD)
        }
        val access = card()
        access.line("Protection layers", 18, ink, true, 0)
        access.line("Viewer detection   ·   " + if (detecting) "Connected" else "Off", 15, muted)
        access.line("Touch overlays   ·   " + if (ready) "On" else "Off", 15, muted)
        access.line("Device Admin   ·   " + if (GuardAdminReceiver.enabled(this)) "Active" else "Optional, off", 15, muted)
        access.line("Reminders   ·   " + if (ProtectionMonitor.notifications(this)) "Allowed" else "Off", 15, muted)
        access.button("Review permissions", false) { render(Page.ACCESS) }
        access.button("Activity history", false) { render(Page.HISTORY) }
        val zone = card()
        fun zoneName(dp: Int) = if (dp == 0) "Edge blocking off" else "Swipe edge   ·   $dp dp"
        val width = zone.line(zoneName(store.edgeDp), 18, ink, true, 0)
        zone.line("The middle half of the edge on Home consumes every touch that starts there.", 14, muted)
        if (!paused) zone.line("Locked until second approval", 14, green, true)
        zone.row(SeekBar(this).apply {
            isEnabled = paused
            max = 24
            progress = store.edgeDp
            minimumHeight = dp(48)
            contentDescription = "Swipe edge width in dp"
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                private var dragging = false
                override fun onProgressChanged(bar: SeekBar, value: Int, user: Boolean) {
                    width.text = zoneName(value)
                    if (user && !dragging && !unlock.changeEdge(value)) bar.progress = store.edgeDp
                }
                override fun onStartTrackingTouch(bar: SeekBar) { dragging = true }
                override fun onStopTrackingTouch(bar: SeekBar) {
                    dragging = false
                    if (!unlock.changeEdge(bar.progress)) bar.progress = store.edgeDp
                }
            })
        }, 6)
    }

    private fun history() {
        body.line("Activity history", 28, ink, true, 22)
        body.line("Last 100 events on this device. Times use the current local zone and show when a change was detected.", 15, muted)
        body.button("Back to dashboard", false) { render(Page.DASHBOARD) }
        val format = DateTimeFormatter.ofPattern("dd MMM yyyy · HH:mm").withZone(ZoneId.systemDefault())
        val entries = card()
        for (event in store.history) {
            val time = event.substringBefore('|').toLongOrNull() ?: continue
            entries.line(format.format(Instant.ofEpochMilli(time)), 13, muted, false, 14)
            entries.line(event.substringAfter('|'), 16, ink, true, 3)
        }
    }

    private fun settings(action: String, app: Boolean = false) {
        val intent = Intent(action)
        if (app) intent.data = Uri.parse("package:$packageName")
        try { startActivity(intent) } catch (_: RuntimeException) {
            Toast.makeText(this, "Open this permission manually in Settings.", Toast.LENGTH_LONG).show()
        }
    }

    private fun dp(n: Int) = (n * resources.displayMetrics.density).roundToInt()
    private fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    private fun LinearLayout.row(view: View, space: Int) =
        addView(view, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(space) })

    private fun card(color: Int = Color.WHITE) = column().apply {
        background = GradientDrawable().apply { setColor(color); cornerRadius = dp(24).toFloat() }
        setPadding(dp(20), dp(18), dp(20), dp(18))
        body.row(this, 16)
    }

    private fun label(value: String, size: Int, color: Int, bold: Boolean) = TextView(this).apply {
        text = value
        textSize = size.toFloat()
        setTextColor(color)
        if (bold) setTypeface(Typeface.DEFAULT, Typeface.BOLD)
    }

    private fun LinearLayout.line(value: String, size: Int, color: Int, bold: Boolean = false,
                                  space: Int = 8) = label(value, size, color, bold).also { row(it, space) }

    private fun LinearLayout.button(value: String, primary: Boolean = true, click: () -> Unit = {}) =
        MaterialButton(this@MainActivity).also {
            it.filterTouchesWhenObscured = true
            it.text = value
            it.isAllCaps = false
            it.minimumHeight = dp(54)
            it.cornerRadius = dp(28)
            it.backgroundTintList = ColorStateList.valueOf(if (primary) green else mint)
            it.setTextColor(if (primary) Color.WHITE else green)
            it.setOnClickListener { click() }
            row(it, 10)
        }
}
