package com.corewatch.companion.island

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.app.Activity
import android.app.Application
import android.app.KeyguardManager
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.util.DisplayMetrics
import android.util.Log
import android.view.Display
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import android.view.accessibility.AccessibilityManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.corewatch.companion.data.AppPrefs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.math.roundToInt

/**
 * A black island around the camera hole, like the Dynamic Island of an iPhone, for when this app isn't in front.
 *
 * It has two sizes: a small pill (icon and a word or number) and a big card (text and buttons). And three reasons to be
 * there: a message (a reminder, comes and goes), something that is going on (a workout, a watch face on its way), or a tap
 * on the camera. Without one of these nothing at all is drawn. Messages also stay normal notifications.
 *
 * The windows belong to [IslandService], because only an accessibility service may draw above the status bar and the lock
 * screen. Everything here runs on the main thread.
 */
class Island(private val app: Application, private val prefs: AppPrefs) {
    private val main = Handler(Looper.getMainLooper())
    private val displays = app.getSystemService(DisplayManager::class.java)
    private val host get() = IslandService.running.value

    val settings = MutableStateFlow(prefs.island)

    /** What a tap on the camera shows. */
    var glance: () -> IslandMessage? = { null }

    private var screens = 0
    private var preview = false

    /** A message, for a short time. It goes before [live]. */
    private var message: IslandMessage? = null
    private val waiting = mutableListOf<IslandMessage>()

    /** What is going on, for as long as it does. [liveAway] = the user swiped it away. */
    private var live: IslandMessage? = null
    private var liveAway = false
    private var big = false

    private var shown by mutableStateOf<Shown?>(null)
    private var window: ComposeView? = null
    private var owner: Owner? = null
    private var hot: View? = null

    init {
        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityStarted(activity: Activity) { screens++; render() }
            override fun onActivityStopped(activity: Activity) { screens--; render() }
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
            override fun onActivityResumed(activity: Activity) = Unit
            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) = Unit
        })
        displays.registerDisplayListener(object : DisplayManager.DisplayListener {
            override fun onDisplayAdded(displayId: Int) = Unit
            override fun onDisplayRemoved(displayId: Int) = Unit
            override fun onDisplayChanged(displayId: Int) { if (displayId == Display.DEFAULT_DISPLAY) render() }
        }, main)
        ContextCompat.registerReceiver(app, object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (intent.action == Intent.ACTION_SCREEN_OFF) { waiting.clear(); message = null; big = false }
                render()
                // No animation runs in the dark.
                if (shown == null) removeWindow()
            }
        }, IntentFilter(Intent.ACTION_SCREEN_OFF).apply { addAction(Intent.ACTION_SCREEN_ON); addAction(Intent.ACTION_USER_PRESENT) }, ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    // ---- what is allowed ----

    fun set(s: IslandSettings) {
        prefs.island = s
        settings.value = s
        render()
    }

    /** The settings page is open: the island may show there too, to try it. */
    fun preview(on: Boolean) { preview = on; render() }

    /** The service was switched on or off: its windows are new or gone. */
    fun hostChanged() {
        removeWindow()
        removeHot()
        render()
    }

    private fun phone(): PhoneState {
        val m = metrics()
        return PhoneState(
            allowed = host != null,
            awake = app.getSystemService(PowerManager::class.java).isInteractive,
            locked = app.getSystemService(KeyguardManager::class.java).isKeyguardLocked,
            upright = m.heightPixels > m.widthPixels,
            quiet = app.getSystemService(NotificationManager::class.java).currentInterruptionFilter > NotificationManager.INTERRUPTION_FILTER_ALL,
            inApp = screens > 0 && !preview,
        )
    }

    /** Whether the island can hold the alarm's buttons now. On a locked phone the alarm has its own screen. */
    fun takesAlarm(): Boolean = phone().let { !it.locked && IslandRules.takesMessage(settings.value, it, alarm = true) }

    // ---- what there is to show ----

    /** Shows [m] now, or after the message that is open. Does nothing when the island can't be used at the moment. */
    fun show(m: IslandMessage, test: Boolean = false, small: Boolean = false) {
        main.post {
            val p = phone()
            if (!IslandRules.takesMessage(settings.value, p, alarm = test || m.kind == IslandKind.ALARM)) return@post
            waiting.removeAll { it.id == m.id }
            // An alarm can't wait for the old message, and the same reminder again replaces itself.
            if (message == null || message?.id == m.id || m.kind == IslandKind.ALARM) start(m, IslandRules.startsBig(p) && !small) else waiting += m
        }
    }

    /** The message was dealt with somewhere else, for example in the notification. */
    fun dismiss(id: Int) {
        main.post {
            waiting.removeAll { it.id == id }
            if (message?.id == id) finish()
        }
    }

    /** What is going on right now, or null when nothing is. Call it again whenever a number in it changes. */
    fun setLive(m: IslandMessage?) {
        if (m == null && live == null) return
        if (m?.id != live?.id) liveAway = false
        live = m
        // Nobody sees the seconds of a workout run in the dark. ACTION_SCREEN_ON draws them again.
        if (m == null || app.getSystemService(PowerManager::class.java).isInteractive) render()
    }

    private fun start(m: IslandMessage, asCard: Boolean) {
        message = m
        big = asCard
        render()
        startTimer(m)
    }

    /** The message is over. */
    private fun finish() {
        main.removeCallbacks(timeUp)
        message = null
        big = false
        render()
        if (waiting.isNotEmpty()) { main.removeCallbacks(nextOne); main.postDelayed(nextOne, 700) }
    }

    private val nextOne = Runnable {
        if (message != null) return@Runnable
        val m = IslandRules.next(waiting) ?: return@Runnable
        waiting.remove(m)
        val p = phone()
        if (IslandRules.takesMessage(settings.value, p, m.kind == IslandKind.ALARM)) start(m, IslandRules.startsBig(p)) else waiting.clear()
    }

    private val timeUp = Runnable { if (message != null) finish() else { big = false; render() } }

    private fun startTimer(m: IslandMessage) {
        main.removeCallbacks(timeUp)
        // People who use TalkBack or need more time can ask Android for longer messages.
        val flags = AccessibilityManager.FLAG_CONTENT_TEXT or if (m.actions.isEmpty()) 0 else AccessibilityManager.FLAG_CONTENT_CONTROLS
        main.postDelayed(timeUp, app.getSystemService(AccessibilityManager::class.java).getRecommendedTimeoutMillis(m.lasts.toInt(), flags).toLong())
    }

    // ---- what the user does with it ----

    private fun tapped() {
        val now = shown ?: return
        when {
            !now.big -> { big = true; render(); startTimer(now.m) }
            else -> {
                if (message != null) finish() else { big = false; render() }
                runCatching { now.m.open() }.onFailure { Log.w(TAG, "Couldn't open it: ${it.message}") }
            }
        }
    }

    private fun pressed(act: () -> Unit) {
        // The buttons of a workout stay, so Pause can become Resume.
        if (message != null) finish() else shown?.let { startTimer(it.m) }
        runCatching(act).onFailure { Log.w(TAG, "The button didn't work: ${it.message}") }
    }

    private fun swipedUp() {
        when {
            message != null -> finish()
            big -> { main.removeCallbacks(timeUp); big = false; render() }
            else -> { liveAway = true; render() }
        }
    }

    /** The island lies on the part of the status bar where a swipe down opens the notifications. That has to keep working. */
    private fun swipedDown() { host?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS) }

    private fun cameraTapped() {
        if (shown != null) { tapped(); return }
        glance()?.let { show(it, test = true, small = true) }
    }

    // ---- drawing it ----

    /** Puts on the screen what should be there now. Safe to call at any time. */
    private fun render() {
        val s = settings.value
        val p = phone()
        if (message != null && !IslandRules.takesMessage(s, p, alarm = true)) { main.removeCallbacks(timeUp); waiting.clear(); message = null; big = false }
        val m = message ?: live?.takeIf { !liveAway && IslandRules.showsLive(s, p) }
        if (m == null) big = false
        if (IslandRules.tappable(s, p)) addHot() else removeHot()
        if (m != null && window == null) addWindow()
        shown = m?.takeIf { window != null }?.let { Shown(it, big, p.locked) }
        main.removeCallbacks(gone)
        // Normally the island says when it has closed. In case its animation never ends:
        if (shown == null && window != null) if (p.inApp || !p.upright || host == null) removeWindow() else main.postDelayed(gone, 1_500)
    }

    private val gone = Runnable { if (shown == null) removeWindow() }

    private fun addWindow() {
        val service = host ?: return
        val m = metrics()
        val spot = spot(m)
        val o = Owner()
        val v = ComposeView(service).apply {
            setViewTreeLifecycleOwner(o)
            setViewTreeSavedStateRegistryOwner(o)
            setContent {
                IslandShape(shown, spot, m.widthPixels, onTap = ::tapped, onAction = ::pressed, onUp = ::swipedUp, onDown = ::swipedDown, onClosed = { main.post(gone) })
            }
        }
        o.start()
        runCatching { service.windows().addView(v, params(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, (spot.cx - m.widthPixels / 2f).roundToInt())) }
            .onSuccess { window = v; owner = o }
            .onFailure { o.end(); Log.w(TAG, "Couldn't show the island: ${it.message}") }
    }

    private fun removeWindow() {
        window?.let { v -> runCatching { v.context.windows().removeViewImmediate(v) } }
        window = null
        owner?.end()
        owner = null
    }

    /** An invisible window over the camera that notices a tap. */
    @SuppressLint("ClickableViewAccessibility") // performClick is called for the tap.
    private fun addHot() {
        if (hot != null) return
        val service = host ?: return
        val m = metrics()
        val spot = spot(m)
        val v = View(service).apply {
            contentDescription = "Core Health island"
            setOnClickListener { cameraTapped() }
        }
        val gestures = GestureDetector(service, object : GestureDetector.SimpleOnGestureListener() {
            private var pulled = false
            override fun onDown(e: MotionEvent): Boolean { pulled = false; return true }
            override fun onSingleTapUp(e: MotionEvent): Boolean = v.performClick()
            override fun onScroll(e1: MotionEvent?, e2: MotionEvent, dx: Float, dy: Float): Boolean {
                if (!pulled && e1 != null && e2.y - e1.y > 8 * m.density) { pulled = true; swipedDown() }
                return true
            }
        }, main)
        v.setOnTouchListener { _, e -> gestures.onTouchEvent(e) }
        val width = spot.size + 16 * m.density
        runCatching { service.windows().addView(v, params(width.roundToInt(), spot.bar.roundToInt(), (spot.cx - m.widthPixels / 2f).roundToInt())) }
            .onSuccess { hot = v }.onFailure { Log.w(TAG, "Couldn't listen for the camera: ${it.message}") }
    }

    private fun removeHot() {
        hot?.let { v -> runCatching { v.context.windows().removeViewImmediate(v) } }
        hot = null
    }

    // ---- the screen ----

    private fun Context.windows() = getSystemService(WindowManager::class.java)

    private val display: Display get() = displays.getDisplay(Display.DEFAULT_DISPLAY)

    @Suppress("DEPRECATION") // The newer way needs Android 11, and gives the same numbers.
    private fun metrics() = DisplayMetrics().also { display.getRealMetrics(it) }

    @Suppress("DiscouragedApi", "InternalInsetResource") // These windows are told no insets, so they have to ask for the height.
    private fun spot(m: DisplayMetrics): Spot {
        val hole = display.cutout?.boundingRectTop
        val id = app.resources.getIdentifier("status_bar_height", "dimen", "android")
        val bar = if (id != 0) app.resources.getDimension(id) else 24 * m.density
        return IslandRules.spot(m.widthPixels.toFloat(), hole?.left?.toFloat() ?: 0f, hole?.top?.toFloat() ?: 0f, hole?.right?.toFloat() ?: 0f, hole?.bottom?.toFloat() ?: 0f, bar, m.density)
    }

    /** A window at the top edge, [x] pixels right of the middle. */
    private fun params(width: Int, height: Int, x: Int) = LayoutParams(
        width, height, LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        LayoutParams.FLAG_NOT_FOCUSABLE or LayoutParams.FLAG_LAYOUT_IN_SCREEN or LayoutParams.FLAG_LAYOUT_NO_LIMITS or LayoutParams.FLAG_HARDWARE_ACCELERATED,
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
        this.x = x
        title = "Core Health island"
        windowAnimations = 0
        if (Build.VERSION.SDK_INT >= 30) {
            layoutInDisplayCutoutMode = LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            fitInsetsTypes = 0
        } else layoutInDisplayCutoutMode = LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
    }

    /** A window without an activity has to bring its own lifecycle for Compose. */
    private class Owner : SavedStateRegistryOwner {
        private val registry = LifecycleRegistry(this)
        private val saved = SavedStateRegistryController.create(this)
        override val lifecycle: Lifecycle get() = registry
        override val savedStateRegistry get() = saved.savedStateRegistry
        fun start() { saved.performRestore(null); registry.currentState = Lifecycle.State.RESUMED }
        fun end() { registry.currentState = Lifecycle.State.DESTROYED }
    }

    private companion object { const val TAG = "CoreWatch" }
}

/** What the island shows at the moment, and in which size. */
internal data class Shown(val m: IslandMessage, val big: Boolean, val locked: Boolean)
