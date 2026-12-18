package com.corewatch.companion.face

/**
 * Ten ready-made designs for the Studio: black background, bright digits, activity data.
 * Some are busy (several data fields), some are clean. Drawn for 240 x 280 and scaled by the studio.
 */
object PrebuiltFaces {
    const val CYAN = 0xFF00E5FF
    const val LIME = 0xFFB6FF00
    const val ORANGE = 0xFFFF9F1C
    const val PINK = 0xFFFF2E93
    const val RED = 0xFFFF3B4E
    const val YELLOW = 0xFFFFE600
    const val GREEN = 0xFF2BFF88
    const val BLUE = 0xFF3DA5FF
    const val VIOLET = 0xFFB388FF
    const val WHITE = 0xFFFFFFFF
    const val GREY = 0xFF9AA5B1

    private fun t(
        name: String, text: String, size: Float, color: Long, x: Float, y: Float,
        font: FaceFont = FaceFont.MEDIUM, align: TextAlign = TextAlign.CENTER, spacing: Float = 0f,
    ) = FaceElement(name = name, text = text, font = font, sizePx = size, color = color, x = x, y = y, align = align, letterSpacing = spacing)

    private fun face(name: String, vararg e: FaceElement) = WatchFace(name = name, elements = e.toList())

    val all: List<WatchFace> = listOf(
        // 1. Clean
        face(
            "Pure Cyan",
            t("Time", "{time}", 78f, CYAN, 0.5f, 0.46f, FaceFont.BLACK),
            t("Date", "{day}  {date}", 22f, WHITE, 0.5f, 0.68f),
        ),
        // 2. Busy
        face(
            "Dashboard",
            t("Date", "{day} {date}", 18f, GREY, 0.5f, 0.09f),
            t("Time", "{time}", 64f, LIME, 0.5f, 0.27f, FaceFont.BLACK),
            t("Steps", "▶ {steps}", 24f, CYAN, 0.5f, 0.5f, FaceFont.BLACK),
            t("Heart", "♥ {hr}", 24f, RED, 0.27f, 0.68f, FaceFont.BLACK),
            t("SpO2", "O₂ {spo2}%", 24f, BLUE, 0.73f, 0.68f, FaceFont.BLACK),
            t("Kcal", "★ {kcal} kcal", 20f, ORANGE, 0.5f, 0.83f),
            t("Batt", "{battery}%", 16f, GREEN, 0.5f, 0.95f),
        ),
        // 3. Clean
        face(
            "Stacked",
            t("Hour", "{hour}", 96f, ORANGE, 0.5f, 0.28f, FaceFont.BLACK),
            t("Minute", "{min}", 96f, WHITE, 0.5f, 0.60f, FaceFont.BLACK),
            t("Date", "{day} {date}", 20f, GREY, 0.5f, 0.88f),
        ),
        // 4. Busy
        face(
            "Sport",
            t("Time", "{time}", 46f, YELLOW, 0.5f, 0.12f, FaceFont.BLACK),
            t("Steps", "{steps}", 62f, GREEN, 0.5f, 0.38f, FaceFont.BLACK),
            t("StepsL", "STEPS", 15f, GREY, 0.5f, 0.54f, spacing = 0.2f),
            t("Heart", "♥ {hr}", 26f, RED, 0.27f, 0.72f, FaceFont.BLACK),
            t("Kcal", "{kcal} kcal", 22f, ORANGE, 0.74f, 0.72f, FaceFont.BLACK),
            t("Date", "{day} {date}   {battery}%", 17f, WHITE, 0.5f, 0.92f),
        ),
        // 5. Clean
        face(
            "Heart Beat",
            t("Time", "{time}", 60f, RED, 0.5f, 0.3f, FaceFont.BLACK),
            t("Heart", "{hr}", 84f, WHITE, 0.5f, 0.58f, FaceFont.BLACK),
            t("Unit", "♥ BPM", 18f, RED, 0.5f, 0.78f, spacing = 0.2f),
        ),
        // 6. Busy
        face(
            "Terminal",
            t("Time", "{time}", 56f, GREEN, 0.5f, 0.17f, FaceFont.MONO, spacing = 0.05f),
            t("L1", "> date  {day} {date}", 16f, GREEN, 0.08f, 0.38f, FaceFont.MONO, TextAlign.LEFT),
            t("L2", "> steps {steps}", 16f, CYAN, 0.08f, 0.50f, FaceFont.MONO, TextAlign.LEFT),
            t("L3", "> hr    {hr} bpm", 16f, RED, 0.08f, 0.62f, FaceFont.MONO, TextAlign.LEFT),
            t("L4", "> spo2  {spo2} %", 16f, BLUE, 0.08f, 0.74f, FaceFont.MONO, TextAlign.LEFT),
            t("L5", "> kcal  {kcal}", 16f, ORANGE, 0.08f, 0.86f, FaceFont.MONO, TextAlign.LEFT),
            t("L6", "> batt  {battery} %", 16f, YELLOW, 0.08f, 0.96f, FaceFont.MONO, TextAlign.LEFT),
        ),
        // 7. Clean
        face(
            "Light",
            t("Time", "{time}", 82f, VIOLET, 0.5f, 0.46f, FaceFont.LIGHT),
            t("Steps", "{steps} steps", 20f, WHITE, 0.5f, 0.68f, FaceFont.LIGHT),
        ),
        // 8. Busy
        face(
            "Quad",
            t("Time", "{time}", 58f, CYAN, 0.5f, 0.15f, FaceFont.BLACK),
            t("Date", "{day} {date} {month}", 16f, WHITE, 0.5f, 0.3f),
            t("Steps", "{steps}", 30f, GREEN, 0.27f, 0.50f, FaceFont.BLACK),
            t("StepsL", "steps", 13f, GREY, 0.27f, 0.58f),
            t("Heart", "{hr}", 30f, RED, 0.73f, 0.50f, FaceFont.BLACK),
            t("HeartL", "bpm", 13f, GREY, 0.73f, 0.58f),
            t("Kcal", "{kcal}", 30f, ORANGE, 0.27f, 0.76f, FaceFont.BLACK),
            t("KcalL", "kcal", 13f, GREY, 0.27f, 0.84f),
            t("Spo2", "{spo2}%", 30f, BLUE, 0.73f, 0.76f, FaceFont.BLACK),
            t("Spo2L", "SpO₂", 13f, GREY, 0.73f, 0.84f),
            t("Batt", "battery {battery}%", 13f, YELLOW, 0.5f, 0.96f),
        ),
        // 9. Clean
        face(
            "Step Count",
            t("Steps", "{steps}", 70f, PINK, 0.5f, 0.42f, FaceFont.BLACK),
            t("Label", "STEPS TODAY", 15f, GREY, 0.5f, 0.57f, spacing = 0.2f),
            t("Time", "{time}", 34f, WHITE, 0.5f, 0.78f, FaceFont.MEDIUM),
        ),
        // 10. Busy
        face(
            "Pro",
            t("Day", "{day}", 20f, ORANGE, 0.08f, 0.08f, FaceFont.BLACK, TextAlign.LEFT),
            t("Date", "{date} {month}", 20f, WHITE, 0.92f, 0.08f, FaceFont.MEDIUM, TextAlign.RIGHT),
            t("Hour", "{hour}", 68f, YELLOW, 0.26f, 0.34f, FaceFont.BLACK),
            t("Minute", "{min}", 68f, WHITE, 0.75f, 0.34f, FaceFont.BLACK),
            t("Dot", ":", 54f, ORANGE, 0.505f, 0.33f, FaceFont.BLACK),
            t("Heart", "♥ {hr}", 24f, RED, 0.08f, 0.62f, FaceFont.BLACK, TextAlign.LEFT),
            t("Steps", "{steps}", 24f, GREEN, 0.92f, 0.62f, FaceFont.BLACK, TextAlign.RIGHT),
            t("Kcal", "{kcal} kcal", 20f, ORANGE, 0.08f, 0.78f, FaceFont.MEDIUM, TextAlign.LEFT),
            t("Spo2", "SpO₂ {spo2}%", 20f, BLUE, 0.92f, 0.78f, FaceFont.MEDIUM, TextAlign.RIGHT),
            t("Batt", "{battery}%", 17f, CYAN, 0.5f, 0.94f),
        ),
    )
}
