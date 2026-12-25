package com.corewatch.companion.insights

import com.corewatch.companion.data.LogEntry

/** Intermittent fasting: a clock for the hours without food. No Android code, so it can be tested on its own. */
object Fasting {
    /** Hours without food, and what is left of the day to eat in. */
    data class Plan(val hours: Int, val note: String) { val label get() = "$hours:${24 - hours}" }

    val plans = listOf(
        Plan(12, "Easiest. Mostly the night."),
        Plan(14, "Easy: no late snacks, a later breakfast."),
        Plan(16, "The best known. Two or three meals within 8 hours."),
        Plan(18, "Hard. Two meals within 6 hours."),
        Plan(20, "Very hard. Not for every day."),
    )
    const val MIN = 10
    const val MAX = 24

    /** What usually happens in the body from this hour on. It differs a lot from person to person. */
    class Stage(val from: Int, val title: String, val text: String)

    val stages = listOf(
        Stage(0, "Using your last meal", "Blood sugar and insulin rise after eating and come down again."),
        Stage(4, "Living on stores", "Insulin is low. Your liver gives off the sugar it has stored."),
        Stage(12, "More fat burning", "The sugar stores run low and your body burns more fat."),
        Stage(18, "Ketones rise", "The liver makes ketones out of fat, which also feed the brain."),
    )

    fun stage(hours: Double) = stages.lastOrNull { hours >= it.from } ?: stages.first()

    /** A fast that is over, as it is stored: value = minutes, value2 = the hours that were planned. */
    fun reached(e: LogEntry) = e.value2 == null || e.value >= e.value2 * 60 - 1

    /** Fasts in a row that reached their goal, counted back from the latest. */
    fun streak(done: List<LogEntry>) = done.asReversed().takeWhile(::reached).size
}
