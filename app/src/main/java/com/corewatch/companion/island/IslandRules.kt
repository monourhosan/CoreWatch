package com.corewatch.companion.island

import kotlin.math.max
import kotlin.math.min

/** What the island is about: decides its icon, its colour and the word in the small pill. */
enum class IslandKind(val short: String) {
    MOVE("Move"), WATER("Water"), HEART("Heart"), WEEK("Week"), GOAL("Goal"), BADGE("Badge"), MEDICINE("Medicine"), ALARM("Alarm"),
    BATTERY("Battery"), SLEEP("Sleep"), BEDTIME("Bedtime"), WORKOUT("Workout"), FACE("Watch face"), WEIGHT("Weight"), FAST("Fasting"),
}

/**
 * Something the island shows. The small pill has the icon and [short], the card has the rest. [open] runs when the card is
 * tapped, [actions] are its buttons. On the lock screen the card says [lockedTitle] instead of [title] when that is private.
 */
data class IslandMessage(
    val id: Int,
    val kind: IslandKind,
    val title: String,
    val text: String,
    val actions: List<Pair<String, () -> Unit>> = emptyList(),
    val short: String = kind.short,
    val lockedTitle: String = title,
    val lasts: Long = IslandRules.millis(title.length + text.length, actions.isNotEmpty()),
    val open: () -> Unit,
)

/** What the user chose. [lock] = also on the lock screen, [tap] = tapping the camera opens it. */
data class IslandSettings(val on: Boolean = false, val lock: Boolean = true, val tap: Boolean = true)

/** What the phone is doing right now, as far as the island cares. */
data class PhoneState(
    /** The user has switched on the island's accessibility service. */
    val allowed: Boolean,
    val awake: Boolean,
    val locked: Boolean,
    val upright: Boolean,
    /** Do Not Disturb is on. */
    val quiet: Boolean,
    /** One of this app's own screens is in front. */
    val inApp: Boolean,
)

/** The camera hole in pixels, and the height of the status bar. */
data class Spot(val cx: Float, val cy: Float, val size: Float, val bar: Float)

/** When, where and how big the island is. No Android in here, so it is tested on the PC. */
object IslandRules {
    private fun fits(s: IslandSettings, p: PhoneState) = s.on && p.allowed && p.upright && !p.inApp && (s.lock || !p.locked)

    /** A message can go into the island now. If not, its normal notification has to do. An [alarm] also comes through Do Not Disturb. */
    fun takesMessage(s: IslandSettings, p: PhoneState, alarm: Boolean = false): Boolean = fits(s, p) && p.awake && (alarm || !p.quiet)

    /** Something that is going on (a workout, a watch face on its way) is there for as long as it lasts, also with the screen off. */
    fun showsLive(s: IslandSettings, p: PhoneState): Boolean = fits(s, p)

    /** Tapping the camera does something. Nothing is drawn for it. */
    fun tappable(s: IslandSettings, p: PhoneState): Boolean = s.tap && fits(s, p)

    /** A message comes as the big card, but on the lock screen as the small pill. */
    fun startsBig(p: PhoneState): Boolean = !p.locked

    /** How long a message stays: time to read it, and a little more to reach a button. */
    fun millis(letters: Int, buttons: Boolean): Long = (3_500L + letters * 45L + if (buttons) 2_500L else 0L).coerceIn(5_000L, 12_000L)

    /**
     * Where the camera is. [left]..[bottom] is the hole as the phone reports it, or all zero when there is none. A wide
     * notch or a hole in a corner is no good place for an island: then it is the middle of the screen.
     */
    fun spot(width: Float, left: Float, top: Float, right: Float, bottom: Float, statusBar: Float, density: Float): Spot {
        val bar = max(statusBar, bottom)
        val cx = (left + right) / 2
        val hole = right > left && bottom > top && right - left < width * 0.3f && cx > width * 0.35f && cx < width * 0.65f
        return if (hole) Spot(cx, (top + bottom) / 2, min(right - left, bottom - top), bar) else Spot(width / 2, bar / 2, 22 * density, bar)
    }

    /** Which message comes after the current one: an alarm first, then in the order they came. */
    fun next(waiting: List<IslandMessage>): IslandMessage? = waiting.firstOrNull { it.kind == IslandKind.ALARM } ?: waiting.firstOrNull()
}

/** Keeps the time of a workout from what the watch says about it: 1 running, 2 paused, anything else over. */
class WorkoutClock {
    private var state: Int? = null
    private var began: Long? = null
    private var pausedAt = 0L
    private var paused = 0L

    /** Tells the clock the watch's [now] state. A workout that was already running when the app started has no known beginning. */
    fun update(now: Int?, at: Long) {
        val before = state
        state = now
        when {
            now != 1 && now != 2 -> { began = null; paused = 0 }
            before != 1 && before != 2 -> { began = if (before == null) null else at; paused = 0; pausedAt = at }
            before == 1 && now == 2 -> pausedAt = at
            before == 2 && now == 1 -> paused += at - pausedAt
        }
    }

    /** When the workout began, or null when that isn't known. */
    val since: Long? get() = began

    /** The time so far as 4:05 or 1:02:03, without the pauses, or null when the beginning isn't known. */
    fun text(at: Long): String? {
        val b = began ?: return null
        val s = ((if (state == 2) pausedAt else at) - b - paused).coerceAtLeast(0) / 1000
        return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
    }
}
