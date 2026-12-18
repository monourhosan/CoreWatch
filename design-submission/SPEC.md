# CoreWatch Studio: 10 face designs (240 x 280, rounded-rectangle screen, black background)

Live fields: time, hour, minute, weekday, date (the watch redraws these itself). Activity fields:
steps, heart rate, calories, SpO2, battery. Colours are 0xRRGGBB.

| # | Name | Style | Fields |
|---|---|---|---|
| 1 | Pure Cyan | clean | time (00E5FF, black-weight), weekday + date |
| 2 | Dashboard | busy | date, time (B6FF00), steps, heart rate, SpO2, kcal, battery |
| 3 | Stacked | clean | hour (FF9F1C) over minute (FFFFFF), date |
| 4 | Sport | busy | time (FFE600), big steps (2BFF88), heart rate, kcal, date, battery |
| 5 | Heart Beat | clean | time (FF3B4E), big heart rate (FFFFFF) |
| 6 | Terminal | busy | time (2BFF88, mono), 6 mono lines: date, steps, hr, spo2, kcal, battery |
| 7 | Light | clean | time (B388FF, light weight), steps |
| 8 | Quad | busy | time (00E5FF), date, 2x2 grid steps / hr / kcal / SpO2, battery |
| 9 | Step Count | clean | big steps (FF2E93), time (FFFFFF) |
| 10 | Pro | busy | weekday + date, hour (FFE600) : minute (FFFFFF), hr, steps, kcal, SpO2, battery |

Exact positions, fonts and sizes are in the app source: `app/src/main/java/com/corewatch/companion/face/PrebuiltFaces.kt`.
Mockups: `designs/01_Pure_Cyan.png` … `designs/10_Pro.png`. They are rendered with Android system fonts and
sample data, so a real face on the watch will use the watch's own digit images.
