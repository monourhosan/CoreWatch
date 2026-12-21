package com.corewatch.companion.face

/**
 * Style groups for the Watch face tab's filter chips. The watch only accepts the maker's signed faces
 * (see README, "Next steps" 1), so "styles" are groups of those ready-made faces, not editable designs.
 * The 18 collected faces are tagged by hand from their previews; an imported face with another name is
 * guessed from words in its name and always shows under "All".
 */
enum class FaceStyle(val label: String) {
    ALL("All"),
    ANALOG("Analog"),
    BIG_DIGITS("Digital"),
    ACTIVITY("Activity & health"),
    MINIMAL("Minimal"),
    NEON("Neon"),
}

object FaceStyles {
    private val known: Map<String, Set<FaceStyle>> = mapOf(
        "Activity Dashboard" to setOf(FaceStyle.ACTIVITY),
        "Activity Rings AM" to setOf(FaceStyle.BIG_DIGITS, FaceStyle.ACTIVITY),
        "Analog Activity" to setOf(FaceStyle.ANALOG, FaceStyle.ACTIVITY),
        "Big Digits Grey" to setOf(FaceStyle.BIG_DIGITS),
        "Blue Hands" to setOf(FaceStyle.ANALOG, FaceStyle.MINIMAL),
        "Cyan Dial AM" to setOf(FaceStyle.MINIMAL),
        "Eclipse" to setOf(FaceStyle.MINIMAL),
        "Flower Bloom" to setOf(FaceStyle.MINIMAL),
        "Green Analog" to setOf(FaceStyle.ANALOG, FaceStyle.ACTIVITY),
        "Green Arc AM" to setOf(FaceStyle.BIG_DIGITS, FaceStyle.ACTIVITY),
        "Green Ring" to setOf(FaceStyle.BIG_DIGITS, FaceStyle.ACTIVITY),
        "Minimal Analog" to setOf(FaceStyle.ANALOG, FaceStyle.MINIMAL),
        "Orange Rings" to setOf(FaceStyle.ANALOG, FaceStyle.ACTIVITY),
        "Pink Health" to setOf(FaceStyle.BIG_DIGITS, FaceStyle.ACTIVITY),
        "Red Blue Sport" to setOf(FaceStyle.ACTIVITY),
        "Red Health AM" to setOf(FaceStyle.BIG_DIGITS, FaceStyle.ACTIVITY),
        "Teal and Yellow" to setOf(FaceStyle.BIG_DIGITS),
        "Yellow Top" to setOf(FaceStyle.ACTIVITY),
        // The app's own faces (tools/face/designs.py, assets/faces/).
        "Neon Pulse" to setOf(FaceStyle.BIG_DIGITS, FaceStyle.ACTIVITY),
        "Classic Ivory" to setOf(FaceStyle.ANALOG),
        "Midnight Gold" to setOf(FaceStyle.ANALOG, FaceStyle.MINIMAL),
        "Sunset Card" to setOf(FaceStyle.BIG_DIGITS, FaceStyle.MINIMAL),
        "Terminal" to setOf(FaceStyle.ACTIVITY, FaceStyle.MINIMAL),
        "Activity Rings" to setOf(FaceStyle.ACTIVITY),
        "Bold Split" to setOf(FaceStyle.BIG_DIGITS),
        "Ocean Sport" to setOf(FaceStyle.ANALOG, FaceStyle.ACTIVITY),
        "Paper" to setOf(FaceStyle.MINIMAL, FaceStyle.BIG_DIGITS),
        "Pixel Arcade" to setOf(FaceStyle.BIG_DIGITS, FaceStyle.ACTIVITY),
        // Neon on black, all with AM/PM (tools/face/designs2.py).
        "Neon Mono" to setOf(FaceStyle.NEON, FaceStyle.BIG_DIGITS, FaceStyle.MINIMAL),
        "Orange Stack" to setOf(FaceStyle.NEON, FaceStyle.BIG_DIGITS, FaceStyle.MINIMAL),
        "Pink Glow" to setOf(FaceStyle.NEON, FaceStyle.BIG_DIGITS),
        "Lime Dashboard" to setOf(FaceStyle.NEON, FaceStyle.BIG_DIGITS, FaceStyle.ACTIVITY),
        "Segment" to setOf(FaceStyle.NEON, FaceStyle.BIG_DIGITS),
        "Big Hour" to setOf(FaceStyle.NEON, FaceStyle.BIG_DIGITS, FaceStyle.MINIMAL),
        "Cyber Grid" to setOf(FaceStyle.NEON, FaceStyle.BIG_DIGITS, FaceStyle.ACTIVITY),
        "Minimal Line" to setOf(FaceStyle.NEON, FaceStyle.BIG_DIGITS, FaceStyle.MINIMAL),
        "Neon Rings" to setOf(FaceStyle.NEON, FaceStyle.BIG_DIGITS, FaceStyle.ACTIVITY),
        "Pixel Neon" to setOf(FaceStyle.NEON, FaceStyle.BIG_DIGITS, FaceStyle.ACTIVITY),
        "Pure Minimal" to setOf(FaceStyle.NEON, FaceStyle.ANALOG, FaceStyle.MINIMAL),
        "Orange Sport" to setOf(FaceStyle.NEON, FaceStyle.ANALOG, FaceStyle.ACTIVITY),
        "Pink Elegance" to setOf(FaceStyle.NEON, FaceStyle.ANALOG, FaceStyle.MINIMAL),
        "Green Radar" to setOf(FaceStyle.NEON, FaceStyle.ANALOG),
        "Yellow Racing" to setOf(FaceStyle.NEON, FaceStyle.ANALOG, FaceStyle.ACTIVITY),
        "Chrono White" to setOf(FaceStyle.NEON, FaceStyle.ANALOG, FaceStyle.ACTIVITY),
        "Arc Minimal" to setOf(FaceStyle.NEON, FaceStyle.ANALOG, FaceStyle.MINIMAL),
        "Multicolor" to setOf(FaceStyle.NEON, FaceStyle.ANALOG),
        "Hybrid" to setOf(FaceStyle.NEON, FaceStyle.ANALOG, FaceStyle.ACTIVITY),
        "Glow Orbit" to setOf(FaceStyle.NEON, FaceStyle.ANALOG),
    )

    fun of(name: String): Set<FaceStyle> {
        known[name]?.let { return it + FaceStyle.ALL }
        val n = name.lowercase()
        val guessed = buildSet {
            if ("analog" in n || "hands" in n || "dial" in n) add(FaceStyle.ANALOG)
            if ("digit" in n || "big" in n) add(FaceStyle.BIG_DIGITS)
            if ("health" in n || "sport" in n || "activity" in n || "ring" in n || "step" in n) add(FaceStyle.ACTIVITY)
            if ("minimal" in n || "simple" in n || "clean" in n) add(FaceStyle.MINIMAL)
        }
        return guessed + FaceStyle.ALL
    }
}
