package com.corewatch.companion.scale

import com.corewatch.companion.data.LogEntry
import com.corewatch.companion.data.LogKind
import com.corewatch.companion.data.toDay
import com.corewatch.companion.insights.Body
import com.corewatch.companion.insights.Sex
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.log10

// What a weight says about the body. Published equations only, each with its usual error; nothing here is a measurement
// of fat, water or muscle, and the pages say so.

/** A stored weight with the resistance the scale sent. Works for the user's own and for other people's weights. */
class Weighing(val entry: LogEntry) {
    val id get() = entry.id
    val time get() = entry.time
    val kg get() = entry.value
    /** Body fat in % that somebody typed in. */
    val typedFat get() = entry.value2
    val fromScale get() = entry.extra?.startsWith(SCALE) == true
    val ohm: Double? get() = entry.extra?.substringAfter(OHM, "")?.toDoubleOrNull()

    /** Somebody who steps off and on again within minutes corrects the weight, they don't add a second one. */
    fun repeatedBy(kg: Double, now: Long) = fromScale && now - time in 0..REPEAT_MS && abs(this.kg - kg) < 1.0

    companion object {
        private const val SCALE = "scale"
        private const val OHM = "ohm="
        private const val REPEAT_MS = 3 * 60_000L
        fun extra(ohm: Double?) = if (ohm == null) SCALE else "$SCALE;$OHM$ohm"
    }
}

/** Where a body-fat value comes from. [word] completes "worked out from …". */
enum class FatSource(val label: String, val word: String) {
    TYPED("Typed in", "the value you typed in"),
    RESISTANCE("From the scale's resistance", "your weight, height and the resistance the scale measured"),
    TAPE("From the tape measure", "your height and your tape measure"),
    SIZE("From weight and height", "your weight, height, age and sex"),
}

/** A value of body fat in %, give or take [margin] points in two out of three people. */
data class FatEstimate(val source: FatSource, val percent: Double, val margin: Double)

enum class Level(val word: String) { LOW("Low"), HEALTHY("Healthy"), HIGH("High"), VERY_HIGH("Very high") }

/** Circumferences in cm, null where nothing was measured. */
data class Tape(val neck: Double? = null, val waist: Double? = null, val belly: Double? = null, val hips: Double? = null)

/** Borders between low, healthy, high and very high. */
data class Bounds(val low: Double, val high: Double, val veryHigh: Double) {
    fun level(v: Double) = when { v < low -> Level.LOW; v < high -> Level.HEALTHY; v < veryHigh -> Level.HIGH; else -> Level.VERY_HIGH }
}

class BodyReport(val kg: Double, val body: Body, val estimates: List<FatEstimate>, private val ohm: Double?) {
    private val metres = body.heightCm / 100.0
    val bmi: Double? = if (metres > 0) kg / (metres * metres) else null

    /** The best estimate there is. */
    val fat: FatEstimate? = estimates.firstOrNull()
    val fatKg: Double? = fat?.let { kg * it.percent / 100 }
    /** Everything but fat: muscles, organs, bones, water. */
    val leanKg: Double? = fatKg?.let { kg - it }

    // The usual make-up of fat-free weight. The three always go up and down together.
    val waterKg: Double? = leanKg?.times(WATER)
    val proteinKg: Double? = leanKg?.times(PROTEIN)
    val mineralKg: Double? = leanKg?.times(MINERALS)

    /** The muscles that move the body, in kg: Janssen (2000) with a measured resistance, else Lee (2000), which holds up to a BMI of 30. */
    val muscleKg: Double? = when {
        body.age < ADULT || body.sex == Sex.UNSET || metres <= 0 -> null
        ohm != null -> body.heightCm * body.heightCm / ohm * 0.401 + male * 3.825 - body.age * 0.071 + 5.102
        bmi!! >= 30 -> null
        else -> 0.244 * kg + 7.80 * metres + 6.6 * male - 0.098 * body.age - 3.3
    }
    val muscleMargin get() = if (ohm != null) 2.7 else 2.8
    private val male get() = if (body.sex == Sex.MALE) 1 else 0

    val restKcal: Int? = body.copy(weightKg = kg.toFloat()).restKcal
    val bmiLevel: Level? = bmi?.takeIf { body.age == 0 || body.age >= ADULT }?.let(BMI::level)
    val fatBounds: Bounds? = fatBounds(body)
    val fatLevel: Level? = fat?.let { f -> fatBounds?.level(f.percent) }

    /** The weights that count as healthy for this height, in kg. */
    val healthyKg: ClosedFloatingPointRange<Double>? = if (metres > 0 && (body.age == 0 || body.age >= ADULT)) BMI.low * metres * metres..BMI.high * metres * metres else null

    /** How far it is to the healthy range: negative = to lose, positive = to gain, 0 = inside. Null without a height. */
    val toHealthy: Double? = healthyKg?.let { r -> if (kg < r.start) r.start - kg else if (kg > r.endInclusive) r.endInclusive - kg else 0.0 }

    /**
     * Weight and fat seen together. Only with an estimate of fat that knows more than weight and height, or both sides of
     * the comparison would be the same number.
     */
    val type: BodyType? = if (fat == null || fat.source == FatSource.SIZE || bmiLevel == null || fatLevel == null) null else BodyType.of(bmiLevel, fatLevel)

    companion object {
        const val ADULT = 18
        const val WATER = 0.73
        const val PROTEIN = 0.20
        const val MINERALS = 0.07
        /** WHO's limits for adults. */
        val BMI = Bounds(18.5, 25.0, 30.0)

        /** Gallagher and others (2000): the body fat that goes with those limits, by sex and age. */
        fun fatBounds(b: Body): Bounds? = when {
            b.age < ADULT || b.sex == Sex.UNSET -> null
            b.sex == Sex.MALE -> if (b.age < 40) Bounds(8.0, 20.0, 25.0) else if (b.age < 60) Bounds(11.0, 22.0, 28.0) else Bounds(13.0, 25.0, 30.0)
            else -> if (b.age < 40) Bounds(21.0, 33.0, 39.0) else if (b.age < 60) Bounds(23.0, 34.0, 40.0) else Bounds(24.0, 36.0, 42.0)
        }

        /** [ohm] only when the scale really measured it (see [Resistance]). */
        fun of(kg: Double, typedFat: Double?, ohm: Double?, body: Body, tape: Tape = Tape()): BodyReport {
            val real = ohm?.takeIf { it in 200.0..1200.0 }
            val list = buildList {
                typedFat?.takeIf { it in 2.0..75.0 }?.let { add(FatEstimate(FatSource.TYPED, it, 0.0)) }
                if (body.age >= ADULT && body.sex != Sex.UNSET && body.heightCm > 0) {
                    val man = body.sex == Sex.MALE
                    // Sun and others (2003). Made for a current from hand to foot; from foot to foot it is a little less exact.
                    if (real != null) {
                        val index = body.heightCm * body.heightCm / real
                        val lean = if (man) -10.68 + 0.65 * index + 0.26 * kg + 0.02 * real else -9.53 + 0.69 * index + 0.17 * kg + 0.02 * real
                        add(FatEstimate(FatSource.RESISTANCE, (100 * (1 - lean / kg)).coerceIn(MOST), (if (man) 3.9 else 2.9) / kg * 100))
                    }
                    tapeFat(tape, body)?.let { add(FatEstimate(FatSource.TAPE, it.coerceIn(MOST), 3.6)) }
                    // Deurenberg and others (1991).
                    val bmi = kg / (body.heightCm / 100.0 * (body.heightCm / 100.0))
                    add(FatEstimate(FatSource.SIZE, (1.20 * bmi + 0.23 * body.age - (if (man) 10.8 else 0.0) - 5.4).coerceIn(MOST), 4.1))
                }
            }
            return BodyReport(kg, body, list, real)
        }

        private val MOST = 3.0..65.0

        /** Hodgdon and Beckett (1984), the US Navy's method: how much wider the belly is than the neck. */
        fun tapeFat(t: Tape, body: Body): Double? {
            val neck = t.neck ?: return null
            val man = body.sex == Sex.MALE
            val round = if (man) (t.belly ?: t.waist ?: return null) - neck else (t.waist ?: t.belly ?: return null) + (t.hips ?: return null) - neck
            if (round <= 5 || body.heightCm <= 0) return null
            val density = if (man) 1.0324 - 0.19077 * log10(round) + 0.15456 * log10(body.heightCm.toDouble()) else 1.29579 - 0.35004 * log10(round) + 0.22100 * log10(body.heightCm.toDouble())
            return 495 / density - 450
        }
    }
}

/** Weight for the height (up) against body fat (across). */
enum class BodyType(val label: String, val text: String) {
    VERY_THIN("Very thin", "Little weight and little fat for your height. Eat enough, and if you lost weight without wanting to, see a doctor."),
    SLIM("Slim", "Little weight for your height, with a usual share of fat. Strength training with enough food builds muscle."),
    SLIM_SOFT("Slim, little muscle", "Little weight for your height, but much of it is fat. Strength training twice a week helps most."),
    LEAN("Lean", "A healthy weight with little fat."),
    BALANCED("Balanced", "Your weight and your share of fat are both in the healthy range."),
    HIDDEN_FAT("Healthy weight, more fat", "Your weight is healthy, but more of it is fat than usual. More movement and strength training change that, even when the weight stays the same."),
    ATHLETIC("Athletic", "Heavy for your height, but with little fat: that is muscle."),
    STRONG("Strong", "Heavy for your height with a healthy share of fat, so muscle makes up much of it."),
    HEAVY("More weight, more fat", "Weight and fat are both above the healthy range. Losing 5 % of your weight already helps your blood pressure and blood sugar.");

    companion object {
        /** Rows from heavy to light, each from little fat to much. */
        val GRID = listOf(listOf(ATHLETIC, STRONG, HEAVY), listOf(LEAN, BALANCED, HIDDEN_FAT), listOf(VERY_THIN, SLIM, SLIM_SOFT))
        private fun Level.step() = when (this) { Level.LOW -> 0; Level.HEALTHY -> 1; else -> 2 }
        fun of(weight: Level, fat: Level) = GRID[2 - weight.step()][fat.step()]
    }
}

/** Tells a real resistance from one the scale makes up. */
object Resistance {
    private const val LOOK_AT = 10

    /**
     * The number a scale sends instead of measuring, or null when it seems to measure. A real resistance is a little
     * different on every day; some cheap scales always send the same one, mostly a round number, and leave it to the app
     * to turn weight, height and age into "body fat".
     */
    fun madeUp(all: List<Weighing>, zone: ZoneId = ZoneId.systemDefault()): Double? {
        val last = all.filter { it.ohm != null }.sortedBy { it.time }.takeLast(LOOK_AT)
        val ohm = last.lastOrNull()?.ohm ?: return null
        if (last.any { abs(it.ohm!! - ohm) > 0.05 }) return null
        return ohm.takeIf { last.map { w -> w.time.toDay(zone) }.distinct().size >= 2 || ohm % 50.0 == 0.0 }
    }
}

/** Decides whose weight it is when several people use one scale. */
object Whose {
    const val ME = "me"
    private const val DAY = 86_400_000.0

    /** Someone's last weight; [time] = 0 when it isn't known when. */
    data class Known(val who: String, val kg: Double, val time: Long)

    /** [ME], the id of another person, or null when it isn't clear and the user should say. */
    fun of(kg: Double, now: Long, known: List<Known>): String? {
        // The very first weight on a scale that nobody else uses.
        if (known.isEmpty()) return ME
        fun room(k: Known) = maxOf(3.0, k.kg * 0.04) + (if (k.time > 0) ((now - k.time) / DAY / 30).coerceIn(0.0, 6.0) else 6.0)
        val near = known.filter { abs(it.kg - kg) <= room(it) }.sortedBy { abs(it.kg - kg) }
        return when {
            near.isEmpty() -> null
            near.size == 1 || abs(near[1].kg - kg) - abs(near[0].kg - kg) >= 2.0 -> near[0].who
            else -> null
        }
    }
}

/** Somebody else who uses the scale. The year of birth, so the age stays right. */
@kotlinx.serialization.Serializable
data class Person(val id: String, val name: String, val born: Int, val male: Boolean, val heightCm: Float) {
    fun body(kg: Double, year: Int) = Body(age = (year - born).coerceAtLeast(0), sex = if (male) Sex.MALE else Sex.FEMALE, heightCm = heightCm, weightKg = kg.toFloat())
}

/** What can be measured with a tape. The keys are stored: don't rename them. */
enum class Part(val key: String, val label: String, val how: String) {
    NECK("neck", "Neck", "Just below the larynx, the tape a little lower in front."),
    SHOULDERS("shoulders", "Shoulders", "Around the widest part, arms hanging down."),
    CHEST("chest", "Chest", "At the height of the nipples, after breathing out."),
    WAIST("waist", "Waist", "Halfway between your lowest rib and the top of your hip bone, after breathing out."),
    BELLY("belly", "Belly", "At the height of the navel, without pulling it in."),
    HIPS("hips", "Hips", "Around the widest part of your bottom."),
    ARM_L("arm_l", "Upper arm, left", "In the middle, arm hanging loose."),
    ARM_R("arm_r", "Upper arm, right", "In the middle, arm hanging loose."),
    FOREARM_L("forearm_l", "Forearm, left", "Around the widest part."),
    FOREARM_R("forearm_r", "Forearm, right", "Around the widest part."),
    THIGH_L("thigh_l", "Thigh, left", "Around the widest part, standing."),
    THIGH_R("thigh_r", "Thigh, right", "Around the widest part, standing."),
    CALF_L("calf_l", "Calf, left", "Around the widest part, standing."),
    CALF_R("calf_r", "Calf, right", "Around the widest part, standing.");

    companion object {
        private const val DAY = 86_400_000L

        /** The tape measurements that belong to a weight of the time [at]: the latest before it (or soon after), not older than two months. */
        fun tape(measures: List<LogEntry>, at: Long): Tape {
            fun get(p: Part) = measures.lastOrNull { it.kind == LogKind.MEASURE && it.text == p.key && it.time in at - 60 * DAY..at + 3 * DAY }?.value
            return Tape(get(NECK), get(WAIST), get(BELLY), get(HIPS))
        }
    }
}
