package com.corewatch.companion.island

import android.app.Activity
import android.app.Application
import android.app.KeyguardManager
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.util.DisplayMetrics
import android.util.Log
import android.view.Display
import android.view.Gravity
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
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Messages that open from the camera hole while another app or the home screen is in front, like the Dynamic Island of an
 * iPhone. They come on top of the normal notifications and never replace them: those stay for the lock screen, for later,
 * and for a phone that doesn't allow the island.
 *
 * It uses two windows over other apps: a tiny one with a ring around the camera, and the message
 * itself, which exists only while it is open. Android draws the clock and the status icons above both, so the message
 * opens below the status bar and only a neck joins it to the camera. Everything here runs on the main thread.
 */
class Island(private val app: Application, private val prefs: AppPrefs) {
    private val main = Handler(Looper.getMainLooper())
    private val windows = app.getSystemService(WindowManager::class.java)
    private val displays = app.getSystemService(DisplayManager::class.java)

    val settings = MutableStateFlow(prefs.island)

    private var screens = 0
    private var preview = false

    private var ring: RingView? = null
    private var ringAt: Spot? = null
    private var steps = 0f

    private var card: ComposeView? = null
    private var owner: Owner? = null
    private var shown by mutableStateOf<IslandMessage?>(null)
    private var closing by mutableStateOf(false)
    private val waiting = mutableListOf<IslandMessage>()

    init {
        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityStarted(activity: Activity) { screens++; refresh() }
            override fun onActivityStopped(activity: Activity) { screens--; refresh() }
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
            override fun onActivityResumed(activity: Activity) = Unit
            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) = Unit
        })
        displays.registerDisplayListener(object : DisplayManager.DisplayListener {
            override fun onDisplayAdded(displayId: Int) = Unit
            override fun onDisplayRemoved(displayId: Int) = Unit
            override fun onDisplayChanged(displayId: Int) { if (displayId == Display.DEFAULT_DISPLAY) refresh() }
        }, main)
        ContextCompat.registerReceiver(app, object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) { waiting.clear(); remove() }
        }, IntentFilter(Intent.ACTION_SCREEN_OFF), ContextCompat.RECEIVER_NOT_EXPORTED)
        main.post(::refresh)
    }

    // ---- what is allowed ----

    val allowed: Boolean get() = Settings.canDrawOverlays(app)

    fun set(s: IslandSettings) {
        prefs.island = s
        settings.value = s
        if (!s.on) { waiting.clear(); remove() }
        refresh()
    }

    /** The settings page is open: show the island there too, so its switches can be seen working. */
    fun preview(on: Boolean) { preview = on; refresh() }

    private fun phone(): PhoneState {
        val m = metrics()
        return PhoneState(
            allowed = allowed,
            awake = app.getSystemService(PowerManager::class.java).isInteractive,
            locked = app.getSystemService(KeyguardManager::class.java).isKeyguardLocked,
            upright = m.heightPixels > m.widthPixels,
            quiet = app.getSystemService(NotificationManager::class.java).currentInterruptionFilter > NotificationManager.INTERRUPTION_FILTER_ALL,
            inApp = screens > 0 && !preview,
        )
    }

    /** Whether a message would show in the island right now. */
    fun takes(alarm: Boolean = false) = IslandRules.takesMessage(settings.value, phone(), alarm)

    // ---- messages ----

    /** Shows [m] now or after the one that is open. Does nothing when the island can't be used at the moment. */
    fun show(m: IslandMessage, test: Boolean = false) {
        if (!takes(alarm = test || m.kind == IslandKind.ALARM)) return
        main.post {
            waiting.removeAll { it.id == m.id }
            when {
                shown == null -> open(m)
                // The same reminder again, or an alarm: it can't wait for the old one.
                (shown?.id == m.id || m.kind == IslandKind.ALARM) && !closing -> { shown = m; startTimer(m) }
                else -> waiting += m
            }
        }
    }

    /** The message was dealt with somewhere else, for example in the notification. */
    fun dismiss(id: Int) {
        main.post {
            waiting.removeAll { it.id == id }
            if (shown?.id == id) close()
        }
    }

    private fun open(m: IslandMessage) {
        val screen = metrics()
        val spot = spot(screen)
        val width = min(screen.widthPixels - 20 * screen.density, 420 * screen.density)
        val left = (screen.widthPixels - width) / 2
        val o = Owner()
        val v = ComposeView(app).apply {
            setViewTreeLifecycleOwner(o)
            setViewTreeSavedStateRegistryOwner(o)
            setContent {
                shown?.let { now ->
                    IslandCard(
                        now, spot.copy(cx = spot.cx - left), steps.takeIf { settings.value.ring }, closing,
                        onTap = { close(); runCatching { now.open() }.onFailure { Log.w(TAG, "Couldn't open the message: ${it.message}") } },
                        onAction = { act -> close(); runCatching(act).onFailure { Log.w(TAG, "The button didn't work: ${it.message}") } },
                        onSwipe = ::close,
                        onClosed = ::remove,
                    )
                }
            }
        }
        shown = m
        closing = false
        o.start()
        val added = runCatching { windows.addView(v, params(width.roundToInt(), LayoutParams.WRAP_CONTENT, left.roundToInt(), 0)) }
            .onFailure { Log.w(TAG, "Couldn't show the island: ${it.message}") }.isSuccess
        if (!added) { o.end(); shown = null; return }
        card = v
        owner = o
        startTimer(m)
    }

    private val timeUp = Runnable { close() }

    /** In case the closing animation never ends, for example because the screen went dark in the middle of it. */
    private val gone = Runnable { remove() }

    private fun startTimer(m: IslandMessage) {
        main.removeCallbacks(timeUp)
        // People who use TalkBack or need more time can ask Android for longer messages.
        val flags = AccessibilityManager.FLAG_CONTENT_TEXT or if (m.actions.isEmpty()) 0 else AccessibilityManager.FLAG_CONTENT_CONTROLS
        val lasts = app.getSystemService(AccessibilityManager::class.java).getRecommendedTimeoutMillis(m.lasts.toInt(), flags)
        main.postDelayed(timeUp, lasts.toLong())
    }

    private fun close() {
        main.removeCallbacks(timeUp)
        if (shown == null || closing) return
        closing = true
        main.postDelayed(gone, 1_500)
    }

    /** Takes the message window away at once and shows the next message, if there is one. */
    private fun remove() {
        main.removeCallbacks(timeUp)
        main.removeCallbacks(gone)
        val v = card
        card = null
        shown = null
        closing = false
        if (v != null) runCatching { windows.removeViewImmediate(v) }
        owner?.end()
        owner = null
        IslandRules.next(waiting)?.let { m ->
            waiting.remove(m)
            if (takes(m.kind == IslandKind.ALARM)) open(m) else waiting.clear()
        }
    }

    // ---- the ring around the camera ----

    /** Today's steps as a share of the goal. */
    fun setSteps(share: Float) {
        steps = share.coerceIn(0f, 1f)
        ring?.share = steps
    }

    /** Puts everything where it belongs after something changed: the settings, the permission, the rotation, the app in front. */
    private fun refresh() {
        val p = phone()
        val open = shown
        if (open != null && !IslandRules.takesMessage(settings.value, p, alarm = true)) { waiting.clear(); remove() }

        val spot = spot(metrics()).takeIf { IslandRules.showsRing(settings.value, p) }
        if (spot == ringAt) return
        ring?.let { v -> runCatching { windows.removeViewImmediate(v) } }
        ring = null
        ringAt = null
        if (spot == null) return
        val density = metrics().density
        val size = (spot.size + 2 * IslandRules.RING_DP * density).roundToInt()
        val v = RingView(app, IslandRules.RING_DP * density).apply { share = steps }
        runCatching { windows.addView(v, params(size, size, (spot.cx - size / 2f).roundToInt(), (spot.cy - size / 2f).roundToInt())) }
            .onSuccess { ring = v; ringAt = spot }
            .onFailure { Log.w(TAG, "Couldn't show the ring: ${it.message}") }
    }

    // ---- the screen ----

    private val display: Display get() = displays.getDisplay(Display.DEFAULT_DISPLAY)

    @Suppress("DEPRECATION") // The newer way needs Android 11, and gives the same numbers.
    private fun metrics() = DisplayMetrics().also { display.getRealMetrics(it) }

    @Suppress("DiscouragedApi", "InternalInsetResource") // A window over other apps is told no insets, so it has to ask for the height.
    private fun spot(m: DisplayMetrics): Spot {
        val hole = display.cutout?.boundingRectTop
        val id = app.resources.getIdentifier("status_bar_height", "dimen", "android")
        val bar = if (id != 0) app.resources.getDimension(id) else 24 * m.density
        return IslandRules.spot(
            m.widthPixels.toFloat(), hole?.left?.toFloat() ?: 0f, hole?.top?.toFloat() ?: 0f, hole?.right?.toFloat() ?: 0f, hole?.bottom?.toFloat() ?: 0f,
            bar, m.density, settings.value.shift,
        )
    }

    // Not FLAG_NOT_TOUCHABLE for the ring: Android draws such windows at 80% only, and then the black looks grey. Nobody
    // misses the touches, because the status bar lies above the ring and gets them first.
    private fun params(width: Int, height: Int, x: Int, y: Int) = LayoutParams(
        width, height, LayoutParams.TYPE_APPLICATION_OVERLAY,
        LayoutParams.FLAG_NOT_FOCUSABLE or LayoutParams.FLAG_LAYOUT_IN_SCREEN or LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            LayoutParams.FLAG_HARDWARE_ACCELERATED,
        PixelFormat.TRANSLUCENT,
    ).apply {
        @Suppress("RtlHardcoded") // x counts from the left on every phone.
        gravity = Gravity.TOP or Gravity.LEFT
        this.x = x
        this.y = y
        title = "CoreWatch island"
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

    /** The resting island: black behind the camera, and a ring that fills up towards the step goal. */
    private class RingView(context: Context, private val line: Float) : View(context) {
        var share = 0f
            set(value) { if (field != value) { field = value; invalidate() } }
        private val black = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.BLACK }
        private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = line; strokeCap = Paint.Cap.ROUND }

        override fun onDraw(canvas: Canvas) {
            val r = width / 2f
            canvas.drawCircle(r, r, r, black)
            stroke.color = RING_TRACK.toInt()
            canvas.drawCircle(r, r, r - line / 2, stroke)
            if (share <= 0f) return
            stroke.color = (if (share >= 1f) RING_DONE else RING_STEPS).toInt()
            canvas.drawArc(line / 2, line / 2, width - line / 2, width - line / 2, -90f, 360 * share, false, stroke)
        }
    }

    companion object {
        private const val TAG = "CoreWatch"
        internal const val RING_TRACK = 0xFF3A3A3C
        internal const val RING_STEPS = 0xFFFF9F0A
        internal const val RING_DONE = 0xFF30D158
    }
}
