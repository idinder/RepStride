package com.example.repstride

import android.app.Activity
import android.app.KeyguardManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/** Explicitly enabled, temporary workout-only overlay. Never shown over a locked device. */
object RestFullScreen {
    private val handler = Handler(Looper.getMainLooper())
    private var overlay: View? = null
    private var windows: WindowManager? = null
    private var overlayOwner: String? = null
    private var overlayTimeout: Runnable? = null
    private const val PREFS = "repstride_rest_full_screen_v1"
    fun enabled(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("enabled", false)
    fun setEnabled(c: Context, value: Boolean) {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("enabled", value).apply()
        if (!value) hide()
    }
    fun overlayPermission(c: Context) = Build.VERSION.SDK_INT >= 26 && Settings.canDrawOverlays(c)
    fun fullIntentPermission(c: Context) = Build.VERSION.SDK_INT < 34 ||
        (c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).canUseFullScreenIntent()
    fun overlaySettings(c: Context) = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${c.packageName}"))
    fun fullIntentSettings(c: Context) = Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:${c.packageName}"))
    fun current(c: Context, owner: String, token: Long): Boolean = RestFullScreenPolicy.current(
        BackgroundRestStore(c, owner).load(), ActiveProfile.key() == owner, token)
    fun hide(owner: String? = null) {
        if (owner != null && overlayOwner != owner) return
        overlayTimeout?.let { handler.removeCallbacks(it) }; overlayTimeout = null
        overlay?.let { v -> try { windows?.removeViewImmediate(v) } catch (_: RuntimeException) { } }
        overlay = null; windows = null; overlayOwner = null
    }
    fun showOverlay(context: Context, owner: String, token: Long): Boolean {
        val c = context.applicationContext
        val keyguard = c.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
        val power = c.getSystemService(Context.POWER_SERVICE) as PowerManager
        if (!RestFullScreenPolicy.overlayAllowed(enabled(c), overlayPermission(c), !keyguard.isKeyguardLocked, power.isInteractive) || !current(c, owner, token)) return false
        hide()
        val wm = c.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val dismiss = { hide(owner); RestAlerts.dismissCompletion(c, owner, token) }
        val v = page(c, dismiss = dismiss, returnToApp = {
            returnToRepStrides(c, owner, token, dismiss)
        })
        val params = WindowManager.LayoutParams(WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT).apply { gravity = Gravity.CENTER }
        return try {
            wm.addView(v, params); overlay = v; windows = wm; overlayOwner = owner
            val timeout = object : Runnable {
                private val expires = android.os.SystemClock.elapsedRealtime() + 30_000L
                override fun run() {
                    if (overlay !== v) return
                    if (!current(c, owner, token) || !overlayPermission(c) || !enabled(c) || keyguard.isKeyguardLocked || !power.isInteractive || android.os.SystemClock.elapsedRealtime() >= expires) hide(owner)
                    else handler.postDelayed(this, 500L)
                }
            }
            overlayTimeout = timeout; handler.postDelayed(timeout, 500L); true
        } catch (_: RuntimeException) { hide(); false }
    }
    /** Only a user tap launches the app. Keep the overlay visible until the launch request
     * is made, since newer Android versions restrict background activity launches. */
    fun returnToRepStrides(c: Context, owner: String, token: Long, dismiss: () -> Unit) {
        try {
            if (!current(c, owner, token)) return
            RestVibration.stop(owner, token)
            c.startActivity(Intent(c, MainActivity::class.java).addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
        } catch (_: RuntimeException) {
            Toast.makeText(c, "Open RepStrides from your Home screen.", Toast.LENGTH_SHORT).show()
        } finally { dismiss() }
    }
    fun page(c: Context, dismiss: () -> Unit, returnToApp: () -> Unit): View {
        val green = Color.rgb(185,245,104)
        val bg = Color.rgb(16,18,16)
        fun dp(n: Int) = (n * c.resources.displayMetrics.density).toInt()
        fun label(value: String, size: Float, color: Int, bold: Boolean = false) = TextView(c).apply {
            text = value; textSize = size; setTextColor(color); gravity = Gravity.CENTER
            if (bold) setTypeface(typeface, Typeface.BOLD)
            setPadding(dp(8),dp(8),dp(8),dp(8))
        }
        val column = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setPadding(dp(28),dp(40),dp(28),dp(40)) }
        column.addView(label("REPSTRIDES  /  REST TIMER", 14f, green, true))
        column.addView(label("✓", 76f, green, true))
        column.addView(label("Rest complete!", 34f, Color.WHITE, true))
        column.addView(label("00:00", 54f, green, true))
        column.addView(label("You're ready for your next set.", 18f, Color.rgb(182,192,178)))
        column.addView(Button(c).apply {
            text = "Return to app"; isAllCaps = false; textSize = 18f; setTextColor(bg); minHeight = dp(56)
            background = GradientDrawable().apply { setColor(green); cornerRadius = dp(18).toFloat() }
            setOnClickListener { returnToApp() }
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(28) })
        column.addView(Button(c).apply {
            text = "Dismiss"; isAllCaps = false; textSize = 18f; setTextColor(green); minHeight = dp(56)
            background = GradientDrawable().apply {
                setColor(bg); setStroke(dp(1), green); cornerRadius = dp(18).toFloat()
            }
            setOnClickListener { dismiss() }
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(10) })
        return ScrollView(c).apply { setBackgroundColor(bg); isFillViewport = true; addView(column) }
    }
}

/** Opened by the system alarm notification or by tapping it; never exported. */
class RestCompleteActivity : Activity() {
    private var owner: String? = null
    private var token = -1L
    private val handler = Handler(Looper.getMainLooper())
    private val check = object : Runnable {
        override fun run() {
            if (owner?.let { RestFullScreen.current(this@RestCompleteActivity,it,token) } != true) finish()
            else handler.postDelayed(this, 500L)
        }
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        owner = intent.getStringExtra("owner"); token = intent.getLongExtra("completion", -1L)
        val key = owner
        if (key == null || !RestFullScreen.current(this,key,token)) { finish(); return }
        RestFullScreen.hide(key)
        if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true) }
        else { @Suppress("DEPRECATION") window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON) }
        setContentView(RestFullScreen.page(this, dismiss = { dismiss() }, returnToApp = {
            RestFullScreen.returnToRepStrides(this, key, token) { dismiss() }
        }))
    }
    override fun onResume() { super.onResume(); handler.post(check) }
    override fun onPause() { handler.removeCallbacks(check); super.onPause() }
    @Suppress("DEPRECATION")
    override fun onBackPressed() { dismiss() }
    private fun dismiss() { owner?.let { RestAlerts.dismissCompletion(this,it,token) }; finish() }
}
