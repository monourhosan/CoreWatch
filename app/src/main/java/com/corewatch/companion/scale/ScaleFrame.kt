package com.corewatch.companion.scale

/**
 * One message of a bathroom scale. Scales made for the OKOK app (chips by Chipsea) don't have to be connected: while
 * somebody stands on them they send weight and body resistance several times a second to everyone who listens.
 */
data class ScaleFrame(
    val kg: Double,
    /** Resistance of the body in ohm, null when the scale didn't send one (yet). */
    val ohm: Double?,
    /** The scale has settled: this is the weight that stays on its display. */
    val final: Boolean,
    /** The scale says that it is made for body fat too, not only for weight. */
    val bodyFat: Boolean,
    /** Weight and resistance are scrambled with a key that only the maker has. */
    val encrypted: Boolean,
) {
    companion object {
        private const val VERSION = 0xC0
        private const val SIZE = 15

        /**
         * Reads the "manufacturer data" of a Bluetooth advertisement, its two bytes of company id included:
         * C0, counter, weight (2), resistance (2), product (2), properties, the scale's own address (6).
         * Null for everything that isn't such a scale. The address inside has to be the one that sent it, so other
         * devices that happen to start with C0 are never taken for a scale.
         */
        fun of(data: ByteArray, address: String): ScaleFrame? {
            if (data.size < SIZE || data[0].toInt() and 0xFF != VERSION) return null
            val inside = data.sliceArray(9 until SIZE).joinToString(":") { "%02X".format(it) }
            if (!inside.equals(address, ignoreCase = true)) return null
            fun word(at: Int) = (data[at].toInt() and 0xFF shl 8) or (data[at + 1].toInt() and 0xFF)
            val p = data[8].toInt() and 0xFF
            val resistance = word(4)
            return ScaleFrame(
                kg = kilograms(data[2].toInt() and 0xFF, data[3].toInt() and 0xFF, p),
                ohm = (resistance and 0x7FFF).takeIf { it > 0 }?.div(10.0),
                final = p and 1 != 0, bodyFat = p and 0x20 != 0, encrypted = resistance and 0x8000 != 0,
            )
        }

        /** The properties say in which unit the scale is set, and how many decimals it sends. */
        private fun kilograms(high: Int, low: Int, properties: Int): Double {
            val raw = high shl 8 or low
            val v = when (properties shr 1 and 3) { 1 -> raw.toDouble(); 2 -> raw / 100.0; else -> raw / 10.0 }
            val kg = when (properties shr 3 and 3) {
                1 -> v / 2 // jin
                2 -> v * LB
                3 -> (high * 14 + low / 10.0) * LB // stones and pounds
                else -> v
            }
            return Math.round(kg * 100) / 100.0
        }

        private const val LB = 0.45359237
    }
}

/** What a stream of [ScaleFrame]s means. */
sealed interface ScaleStep {
    /** Somebody is on the scale and it hasn't settled yet. 0 = it was just switched on, or they stepped off. */
    data class Live(val kg: Double) : ScaleStep

    /** A finished weighing. [again] = the same one as before, now with the resistance that came a moment later. */
    data class Done(val kg: Double, val ohm: Double?, val again: Boolean) : ScaleStep
}

/** Makes one weighing out of the many messages a scale sends for it. No Android code, so it can be tested on its own. */
class ScaleSession {
    private var last = 0L
    private var done: ScaleFrame? = null

    /** Null when the message says nothing new. */
    fun on(f: ScaleFrame, now: Long): ScaleStep? {
        if (now - last > QUIET_MS) done = null
        last = now
        val before = done
        if (!f.final) {
            // After settling, some scales go on sending the weight as if it were still moving.
            if (before != null && f.kg > MIN_KG && kotlin.math.abs(f.kg - before.kg) < 0.5) return null
            done = null
            return ScaleStep.Live(f.kg)
        }
        if (f.kg < MIN_KG || f.kg > MAX_KG) return null
        if (before != null && kotlin.math.abs(f.kg - before.kg) < 0.05) {
            if (before.ohm != null || f.ohm == null) return null
            done = f
            return ScaleStep.Done(f.kg, f.ohm, again = true)
        }
        done = f
        return ScaleStep.Done(f.kg, f.ohm, again = false)
    }

    companion object {
        /** The scale has switched itself off when nothing was heard for this long. */
        const val QUIET_MS = 20_000L
        const val MIN_KG = 5.0
        const val MAX_KG = 300.0
    }
}
