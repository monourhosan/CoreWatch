package com.corewatch.companion.island

import kotlin.math.max
import kotlin.math.min

/** What a message is about: decides its icon and colour. */
enum class IslandKind { MOVE, WATER, HEART, WEEK, GOAL, BADGE, MEDICINE, ALARM, BATTERY, SLEEP, BEDTIME }

/** One message in the island. [open] runs when it is tapped, [actions] are its buttons. */
class IslandMessage(
    val id: Int,
    val kind: IslandKind,
    val title: String,
    val text: String,
    val actions: List<Pair<String, () -> Unit>> = emptyList(),
    val lasts: Long = IslandRules.millis(title.length + text.length, actions.isNotEmpty()),
    val open: () -> Unit,
)

/** What the user chose. [shift] moves the ring down (or up, below zero) in dp, for a camera that isn't quite where the phone says. */
data class IslandSettings(val on: Boolean = false, val ring: Boolean = true, val shift: Int = 0)

/** What the phone is doing right now, as far as the island cares. */
data class PhoneState(
    /** Android lets the app draw over other apps. */
    val allowed: Boolean,
    val awake: Boolean,
    val locked: Boolean,
    val upright: Boolean,
    /** Do Not Disturb is on. */
    val quiet: Boolean,
    /** One of this app's own screens is in front. */
    val inApp: Boolean,
)

/** Where the island grows from, in pixels: the middle of the camera hole, its size, and the height of the status bar. */
data class Spot(val cx: Float, val cy: Float, val size: Float, val bar: Float)

/** When and where the island shows. No Android in here, so it is tested on the PC. */
object IslandRules {
    const val RING_DP = 2.5f
    const val SHIFT_MAX = 8

    /** A message can go into the island now. If not, its normal notification has to do. An [alarm] also comes through Do Not Disturb. */
    fun takesMessage(s: IslandSettings, p: PhoneState, alarm: Boolean = false): Boolean =
        s.on && p.allowed && p.awake && !p.locked && p.upright && !p.inApp && (alarm || !p.quiet)

    /** The thin ring around the camera is there. Android itself hides it on the lock screen. */
    fun showsRing(s: IslandSettings, p: PhoneState): Boolean = s.on && s.ring && p.allowed && p.upright && !p.inApp

    /** How long a message stays open: time to read it, and a little more to reach a button. */
    fun millis(letters: Int, buttons: Boolean): Long = (3_500L + letters * 45L + if (buttons) 2_500L else 0L).coerceIn(5_000L, 12_000L)

    /**
     * The place the island grows from. [left]..[bottom] is the camera hole as the phone reports it, or all zero when there
     * is none. A wide notch or a hole in a corner is no good place to grow from: then it is the middle of the screen.
     */
    fun spot(width: Float, left: Float, top: Float, right: Float, bottom: Float, statusBar: Float, density: Float, shift: Int): Spot {
        val bar = max(statusBar, bottom)
        val cx = (left + right) / 2
        val hole = right > left && bottom > top && right - left < width * 0.3f && cx > width * 0.25f && cx < width * 0.75f
        val size = if (hole) min(right - left, bottom - top) else 22 * density
        val r = size / 2 + RING_DP * density
        val cy = (if (hole) (top + bottom) / 2 else bar / 2) + shift.coerceIn(-SHIFT_MAX, SHIFT_MAX) * density
        // Never off the top edge, however far it is moved.
        return Spot(if (hole) cx else width / 2, max(cy, r), size, bar)
    }

    /** Which message comes after the current one: an alarm first, then in the order they came. */
    fun next(waiting: List<IslandMessage>): IslandMessage? = waiting.firstOrNull { it.kind == IslandKind.ALARM } ?: waiting.firstOrNull()
}
