# Core Health: companion app for the XINJI-C1 / CORE C1 watch

*Called CoreWatch until version 1.4. The project, the package and the code keep that name, so that an update keeps all data and permissions.*

An Android app (Kotlin, Jetpack Compose) that connects to the watch over Bluetooth, reads all of its
health data, writes it to **Health Connect** (the store Google's health apps read from), and has a
**watch face editor** that can install faces on the watch.

This file is the hand-over document: it records everything learned so far, so work can continue in a
new chat. Start a new chat with: *"Read README.md and continue"*.

- Watch: XINJI-C1 / CORE C1 · firmware V0.05 4150 · UI 4150-01
- The maker's app: OnWear Pro (`com.linwear.top`) 1.5.1.35. Its protocol was decoded from its own
  code, pulled from the user's phone (see "Reverse-engineering material").
- Package: `com.corewatch.companion`
- GitHub (public): https://github.com/monourhosan/CoreWatch, branch `main`. Build output, APKs and
  `local.properties` are left out by `.gitignore`. **Because it is public:** no addresses, serial numbers, pairing keys, real readings, habits, names or personal folders in code, tests, texts or commit messages.

---

## Status (25 Dec 2026)

**25 Dec: the big health plan.** `docs/HEALTH_PLAN.md`: what the watch can tell when it is worn day and night, what Apple, Google, Oura, WHOOP, Garmin, Samsung and
others do, what the research says, and what to build in which order (phases 0 to 6, with formulas, files and limits). The tests with made-up data behind it: `tools/research/`.

**25 Dec: the bathroom scale, body values, tape measure and fasting (version 1.8).** Reads Bluetooth scales made for the app "OKOK International" and brings that app's features here.
- **The scale needs no connection:** it broadcasts every weighing, and `scale/` only listens (see "Bathroom scale"). OKOK can stay installed. With a page open the app listens closely; otherwise, if the user wants, with a low-power scan for that one address.
- **Weight** (page `weight` and the pages behind it): live weight, level band, change, trend of weight, BMI, fat, muscle and water, calendar and list by time of day, two weights side by side, notes, CSV. The latest weight is also the one all calorie calculations use.
- **Whose weight:** others on the scale have their own page. The app decides by the last weights and asks when it isn't clear (`Whose`). Stepping off and on again within 3 minutes corrects a weight instead of adding one.
- **Body values are estimates** from published equations (`scale/BodyReport.kt`), best source first: typed in, the scale's resistance (Sun 2003), a tape measure (US Navy), weight and height (Deurenberg 1991). Each shows its usual error.
  So the numbers differ from OKOK's, whose equations are its maker's secret. The body type (weight against fat) only shows when fat isn't worked out from the weight itself.
- **The tested scale doesn't measure resistance:** it sends exactly 600.0 ohm every time. `Resistance.madeUp` notices this, leaves the value out and says so on the page.
- **Body measurements** (14 places, page `measures`): waist against height takes the place of OKOK's "visceral fat". **Fasting** (page `fasting`): 12 to 24 hours, clock, stages, history, reminders.
- **Health Connect** also gets weight, and body fat when it was typed in or measured. The user has to allow these two once (Health > Health Connect).
- **Left out:** account, ads, AI texts, food scale, other units than kg, "body age" and "visceral fat level" (no scale can measure them), photos of the body.
- **Checked:** 167 unit tests; a real weighing with the page open; real messages played back; the background, "whose weight", family, tape, fasting and CSV on the phone, in light and dark. **Not tested:** a real weighing with the app closed, writing to Health Connect.

**25 Dec: walking first, and calories hour by hour (version 1.7).** Walking outdoors is the sport this app puts first, and it shows how fast calories are burned through the day.
- **Walking** (`insights/Walks.kt`, page `walking`): recorded walks, and walks of 10 minutes or more found in the steps. Minutes, distance, brisk minutes (100 steps a minute), the last 7 days against the 7 before, and the next step:
  first more brisk minutes, then more days, then speed.
- **Heart rate at the same pace:** only minutes at the usual steps a minute count (within 8, after the first 10 minutes), so a fast walk doesn't look like a weak heart. 6 beats or more away from usual is a headline.
  A trend needs four walks from the last two weeks and four from one to three months ago.
- **Calories burned** (`insights/Burn.kt`, page `burn`): for every minute what the body needs at rest (awake 1.4 times as much) plus walking, from weight, steps a minute and step length; other sport from the heart rate. Shows kcal for each hour
  against the usual hour, so far, in the last hour, and expected by midnight. An estimate: 10 to 20 % off is normal.
- The watch's own "active calories" are not used for this: it counts a recorded walk about twice as high as the same steps without a recording. They are still shown, with that name.
- **Corrected, important:** up to 1.6 the app read the wrong byte of 0x0184 and stored **steps a minute as heart rate** for every minute of a workout (see "Exercise detail"). Version 1.7 removes these values once, fetches 30 days of workouts
  again and repairs the same hours in Health Connect. Workouts older than the watch remembers lose their minute values. Effort, zones and training load of days with workouts change a little.
- **False start:** in most workouts the first minute has a heart rate far above the second. A first value 20 or more above the next one is left out, so the highest rate can be lower than the watch's own.
- **Front page:** walking and calories come right after the dials. Two guided walks (`train/Training.kt`): "Brisk half hour" and "Fast and easy walk" (5 times 3 minutes fast, 3 easy).
- **Checked:** 140 unit tests; on the phone all recorded walks against the watch's own totals (steps, metres, average heart rate), and the new pages in light and dark. **Not tested:** the "Start a walk" button with the watch
  (it uses the same call as the workout page), and the trend, which needs readings from more than a month.

**25 Dec: phases 0 and 1 of the plan are built (version 1.6).** The user chose them; the later phases wait.
- **Body signs** (`insights/BodySigns.kt`, page `signs`): none, minor or major, from the night heart rate against the usual one of this person. Major ones take the place of the sleep
  summary in the morning notice, minor ones only on request. Known reasons (hard training, alcohol, late meal, cycle) are named next to them.
- **Rest mode:** for days of illness. Step goal, move reminders, challenges and plans wait, streaks hold, and these days don't count as usual. After two normal nights it asks whether to end.
  Stored as `LogKind.REST` with an entry on the first day (1) and on the day it is over (0), not one for every day.
- **Regular sleep** (`sleep/SleepRegularity.kt`, page `regular`): sleep regularity index, 14 nights as a picture, and how much later sleep is on free days. It replaces the spread of bedtimes in the sleep score.
- **Headlines** (`insights/Headlines.kt`): up to three things that stand out, on the front page. A seen one stays for the day and then keeps quiet for three days.
- **Readiness in four words:** Rest, Easy, Steady, Push. Body signs, rest mode or a very hard week allow no more than a certain word, whatever the number says.
- **Front page:** word, sentence and dials first; then signs or rest mode, headlines, advice, quick log, steps, energy. The lists only have pages used in the last 30 days, the rest is under *All tools*.
- **A better "usual"** (`insights/Baseline.kt`): median of 28 days instead of an average. Days with the watch mostly off (`Wear`, under 60 %) and ill days are left out.
- **Sleep report:** the heart rate through the night, and the first three hours against the rest (`sleep/NightShape.kt`).
- **Corrected:** the injury claim, the step curve, the journal (needs 10 nights on each side and corrects for looking at many habits), blood pressure no longer counts as a habit and says "not calibrated".
- **Found on real readings:** three low values within minutes during a workout counted as the resting heart rate. Now three samples must span at least 15 minutes (`HeartMath.resting`). (They looked like misreadings, but were steps a minute, see 1.7.)
- **Blood oxygen and blood pressure are measured every 10 minutes**, day and night, like the heart rate (plan 0.1). Quite a few of the samples are empty. The app writes the pace into its log at each sync.
- **Checked:** 124 unit tests; on the phone the new and changed pages in light and dark, rest mode on and off, the notice, and major signs with made-up values. **Not tested:** a real morning notice with
  signs, the question to end rest mode, the evening tip to charge. Body signs had only three weeks of readings to look back on; look again after 60 days (goal: at most two episodes without a known reason).

**25 Dec: new name, icon and look (version 1.5).** The user chose the name **Core Health** and, from two drawings, the look in the style of Apple
Health (the other one was in the style of Google Health). Name and icon are the app's own, no names or logos of those companies.
- **Icon:** a pink heart with a white pulse line on white (`mipmap-anydpi/ic_launcher.xml`, adaptive, with a one-colour version for themed icons).
  The notification icon is the same heart as lines.
- **Colours:** `ui/Theme.kt`. Pink-red for tabs, buttons and links, light grey page, white cards; the dark theme has a lighter pink on black. One
  colour for each kind of data on every page: heart pink, movement orange, sleep violet, oxygen and water blue, food green, body purple.
  Coloured **text** goes through `ink()`, which makes the colour darker or lighter until it can be read (contrast 4.5; `LookTest`).
- **Health page:** one white card for each kind of data, with its name in its colour, when it was measured, and a big number with a small grey
  unit (`CardTitle` and `ValueText` in `ui/Kit.kt`). The three rings that stood there are gone; Today still has its rings.
- **Tab bar:** flat and grey, the open tab in pink (`ui/TabBar.kt`; the floating bar is gone). "Face Gallery" is called "Faces" there.
- **Sleep stages** have new colours, checked to be told apart by colour-blind people on white and on black.
- **Must not change:** `applicationId`, `MainActivity` and `island.IslandService`. Android ties data, permissions and the accessibility switch to them.
- **Checked:** 93 unit tests; on the phone the four tabs, about 30 pages in light and 10 in dark, icon, notification, island and widget (as a picture).

**25 Dec: a black island around the camera (version 1.4).** Like the Dynamic Island of an iPhone (`island/`), for when the app is closed. The first
try (1.3: a ring that was always there, messages below the status bar) was not what the user wanted. They chose two drawings: a card around the
camera, and a small pill that also works on the lock screen, and **nothing on the screen while nothing happens**.
- It comes for a reminder, a workout running on the watch, a watch face on its way, or a tap on the camera (latest heart rate; steps and watch
  battery on the second tap). Switches: My Watch > Reminders and alarm.
- A message opens as the card, on the lock screen as the pill. Tap: bigger, then the app's page (a locked phone asks to be unlocked first).
  Swipe up: away. Swipe down on the pill or the camera: the notifications, because the island covers that part of the status bar.
- **It is an accessibility service** (`IslandService`): only those may draw above the status bar and the lock screen. It asks for no events and no
  window content, so it can't read the screen (`adb shell dumpsys accessibility` says `capabilities=0, eventTypes=`). Android still shows its
  standard "full control" warning. The user switches it on: Accessibility > Downloaded apps > Core Health island. `SYSTEM_ALERT_WINDOW` is gone.
- The normal notification is always posted as well: for a dark screen, sideways, Do Not Disturb, or when the island is off.
- The watch sends no live heart rate, so the workout pill shows the time, and the card a reading only if it was taken during that workout.
- **Alarm:** when the watch buzzes and the phone is in use, Stop and Snooze are in the island. When the phone itself rings, `AlarmActivity` opens;
  while the service is on, Android lets it do so from the background too.
- **Testing:** `uiautomator dump` pauses all accessibility services, so the island disappears for a moment. Use screenshots.
  `adb shell am force-stop` (used to measure a cold start) makes Android switch the island's accessibility service **off**; the user then has to switch it on again.

**25 Dec: the Today tab, with the features of the big fitness apps (version 1.2).** The user asked to study the best five tracker apps and build
their features. Compared: Google Health, Garmin Connect, Samsung Health, WHOOP and Zepp. The app now opens on a new tab, **Today**
(`ui/TodayScreen.kt`); all calculations are plain Kotlin in `insights/` and tested on the PC (77 unit tests in all).
- **Body:** readiness (sleep score, night heart rate, yesterday's effort, sleep debt), energy through the day, stress (from heart rate at rest),
  vitals against the user's own 30-day range, tonight's sleep plan, VO2max and fitness age, cycle calendar (hidden when the sex is male).
- **Train:** effort 0-21 and training load against the usual week, heart-rate zones, recovery time, 12 guided workouts, 3 plans (5 km, strength,
  stretching), interval timer, strength log, details of each workout (zones, training effect, heart-rate recovery).
- **Track:** water, food (55 dishes, own entries), weight, mood and habits with their effect on sleep, medicines, blood sugar, breathing.
- **Progress:** trends up to a year, calendar, records, 26 badges, challenges against oneself, 7 or 30-day report (also PDF), rule-based coach.
- **Reminders:** alarm on the wrist (the phone rings when the watch isn't linked or worn), time to move, water, high heart rate, medicines,
  weekly report, goals. A home screen widget.
- **Storage:** `databases/logs.db` holds what the user enters, the badges and one summary per day (`DayFacts`), so trends reach further back than
  the 120 days of readings in memory. It isn't sent to Health Connect.
- **Not possible with this watch:** ECG, HRV, skin temperature, breathing rate, body composition, GPS. **Left out on purpose:** friends and
  leaderboards, an AI coach, food photos and barcodes (they need a server or an outside database). **Not built yet:** routes with the phone's
  GPS, writing water, weight and food to Health Connect.
- **Rules worth knowing:** zones, load and stress count from the *median* resting rate of 14 days, because single days jump around too much. Sleep
  under 3 hours is no night (`SleepAnalysis.isNight`): the watch already reports the first part of a night while its wearer is still asleep.
- **Realme/Oppo delays "exact" alarms.** `setExactAndAllowWhileIdle` came 3.5 minutes late for a reminder set 5 minutes ahead: the system gives it a
  window of 75% of the waiting time. `setAlarmClock` came after 0.06 s, so the alarm and the medicines use that; water and the weekly report don't.
- **Checked on the phone:** every page (eight of them also in dark), logging and deleting, a guided workout, PDF, all reminders, the watch buzz, the alarm
  screen, the release build. **Not tested:** the alarm on a locked phone, spoken cues (the phone was muted), a guided workout recorded on the watch, the
  widget on a real home screen (only drawn into a picture), cycle and plans over real weeks.

**24 Dec: Chinese weekday names repaired in all generated faces.** They had been garbled (wrong encoding in `facelib.py`) since 21 Dec; only
visible with the watch set to Chinese. 129 faces rebuilt from source and compared image by image with the old files: 123 differ only in
those names, 6 (Field Instrument, Minimal Line, Tall Bronze, Tall Numerals, World Bronze, World Ring) also got back the cut-off top row
of the English weekday. Lunar Gold / Ring: the weekday cell ran 6 px off the screen, now trimmed. The old layouts were placed around the wide cells of the garbled names, so `facelib.WEEK_ROOM` keeps that cell
size. App: `BUNDLE_VERSION` 15 with the new `NEW_SINCE`; an update now also refreshes faces that are in the library (same place in the
gallery) and still leaves deleted ones deleted (`FaceLists.toCopy`, unit tested). With new faces: raise `BUNDLE_VERSION`, set
`NEW_SINCE` to it and fill `NEW_FACES`; with only rebuilt faces: raise `BUNDLE_VERSION` alone.
A face that is already on the watch keeps the old names until it is installed again.
**24 Dec: 16 live variants of those 8 faces.** `tools/face/designs11.py`, two per photo: Duo Live Coral / Lime, Orbit Live Cyan / Amber,
Cloud Live Pink / Mint, Garden Live Candy / Night, Pansy Live Blue / Peach, Meadow Live Sun / Ice, Poppy Live Gold / Violet, Daisy Live
Pink / White. Heart rate, steps, battery and weekday + day on all; kcal on the flowers; seconds in digits on Orbit and Daisy, as a hand
on the flowers. The flowers carry the numbers on petals or in their centres (hands pass over them); the cloud's face changes with the
battery (asleep to 20-29 %, laughing from 70 %). `BUNDLE_VERSION` 14, 187 faces in the picker. Not yet looked at on the watch.
**24 Dec: 8 more faces that follow the user's photos.** `tools/face/designs10.py`, compared side by side with the photos: Duo Blue
(stacked block numerals), Orbit Dials (number rings, minutes in a pill), Cloud Buddy (little cloud), Garden Red, Garden Violet,
Pansy Violet, Poppy Red, Daisy Green (cut-paper flowers traced by hand as shapes, real hour, minute and seconds hands).
Differences: Duo Blue has two equally wide digits (both digits of a number share one cell size, the photo has narrow tens and wide
ones); the number rings of Orbit Dials do not turn; its circles show kcal, heart rate and battery %. `BUNDLE_VERSION` 13, 171 faces
in the picker. Not yet looked at on the watch.
**24 Dec: Face Gallery redesigned.** `ui/WatchFaceScreen.kt` and the new `ui/FaceSheet.kt` (replaces FacePreviewDialog, also used
by My Faces). Title, search and filter chips stay in place while the grid scrolls; chips All / New / Favorites / styles; newest
faces first (`face/FaceLists.kt`, unit tested); search takes names, colours and styles in any order; the star is under the
picture. A face opens in a bottom sheet: swipe sideways through the same list, "Same design, other colours" (names that differ
only in the last word), one big button (Connect watch / Install on watch / progress), delete asks first. Pictures: the memory
held 150 while the library had 163, so scrolling decoded them again; it now holds 400 and `FacePreviews.warm` loads them ahead.
**24 Dec: 14 all-live variants of the photo faces.** `tools/face/designs9.py`, two per photo: Live 1 Mint / Coral, Live 2 Blue /
Orange, Live 3 Green / Violet, Live 4 Red / Gold, Live 5 Yellow / Cyan, Live 6 Lime / Pink, Live 7 Sky / Rose. No made-up numbers:
the photos' weather, song, appointment and graph are replaced by heart rate, steps, kcal, battery, seconds, AM/PM, date.
Distance and Bluetooth left out (still unconfirmed). Live 4: the ring is the battery, the number in it the heart rate.
Live 6: the seconds are a hand image that is empty except for its tip, so a dot runs round the edge (not tried on the watch yet);
its right arc is decoration. `BUNDLE_VERSION` 12, 163 faces in the picker. Not yet looked at on the watch.
**24 Dec: 7 faces that follow the photos closely.** The user asked for the 7 photos of designs7 to be matched "100%".
`tools/face/designs8.py`: Photo 1 Cream ... Photo 7 Rose, same places, sizes and colours, compared side by side with the photos.
Live: time on all; weekday, date, heart rate, steps, battery, seconds where the photo has such a field. Fixed pictures because
the watch has no such data: weather, UV, music, heart-rate graph, appointment, activity line. Differences: day/month as numbers,
hour always two digits, plain stroke instead of the sports maker's logo, fonts close but not the same. Whether the watch can
draw a month by name or an hour without the 0 (mode 4 with show 1 or 3) has never been tried.
`BUNDLE_VERSION` 11, 149 faces in the picker. Not yet looked at on the watch.
**24 Dec (just after midnight): 21 more faces, white and neon.** From 7 more photos, in `tools/face/designs7.py`. The user asked for
white text first and then bright neon with bold numerals, all on black. Layouts: Tower (very tall numerals), Frame (ticks round
the edge, bar chart that shows the battery), Globe (leaning numerals on a wire globe), Column (tall numerals over three dials,
running seconds), Corner (dial top right, data strip), Sprint (largest leaning numerals), Poster (huge hour, small minute). Each
comes in White and two neon versions. The maker's logo in the photos was left out on purpose. 85-191 KB each.
`BUNDLE_VERSION` 10; `NEW_FACES` is now a list, and the gallery shows new faces in that order. The picker shows 142 faces.
Not yet looked at on the watch.
**23 Dec (late night): 21 more faces on black (7 layouts x 3 themes).** From 7 photos the user sent, in
`tools/face/designs6.py`; the first theme of each keeps the photo's colours. Solar Teal / Wine / Violet (sun arc in the
middle, battery arc on top), Scale Blue / Ember / Lime (three scales inside each other), Summit Pink / Aqua / Gold (marked
ring, seconds arrow round a small heart-rate dial), Dots White / Amber / Cyan (numerals of dots, squares, diamonds), Depth
Aqua / Coral / Volt (two filled cards), Twin Navy / Forest / Violet (two-colour ring), Stripe Rainbow / Ocean / Neon (nested
stripes, hands only). Sun arc, compass marks, coloured arcs and the two-colour ring are fixed art. 72-156 KB each.
`BUNDLE_VERSION` 9, the picker shows 121 faces. Not yet looked at on the watch.
**23 Dec (night): 5 faces on black that install faster.** The user sent 5 screenshots and asked for each on a dark
background with another dial colour, font or style. `tools/face/designs5.py`: Pilot Ice (big numerals, analog), Moon Month
Gold (30-day ring of moon phases, serif time), Chrono Mint (coloured ring, sub-dials for battery, heart rate and a running
seconds hand), World Plum (24 cities next to their standard-time UTC offset), Rail Amber (rails round the edge, the lower
right one is the battery; steps, heart rate, seconds, kcal). The moon ring and the city ring are fixed art.
- **Compressed background** (`build(..., pack_bg=True)`, +19 = 1 on the background entry): 60-122 KB per face instead of
  178-226 KB. Several market faces do the same, also with hands (Blue Hands, Green Analog, Analog Activity). The 5 faces
  pass `check_ui.py`. Chrono Mint was installed from the app the same night: the watch accepted it and restarted 14 s after
  the tap, and was connected again after 31 s. That is hardly less than the 15 s noted for a 244 KB market face, so the
  file size is not what takes most of the time. The user saw the minute
  and seconds hands but **no hour hand**: that file stored the hands as second, hour, minute. All market faces store them as
  hour, minute, second; Chrono Mint was rebuilt that way and `facelib.build` now refuses another order. **The user confirmed the hour hand is
  back**, so the order matters.
- Corner fields stay inside a 42-pixel corner radius (a safe guess, the watch does not report its radius).
- `check_ui.py` now knows hands, alignment, data fields, the padded footer and the image hash.
- `BUNDLE_VERSION` 8 at that point, and an update from the version before only adds the faces in `NEW_FACES`, so deleted faces stay
  deleted. Update both when faces are added. The picker shows 100 faces.
- **Two more themes of each layout** (same file, `FACES` now holds 5 layouts x 3 themes, all on black): Pilot Lime / Rose, Moon
  Month Silver / Jade, Chrono Sun / Sky, World Forest / Cobalt, Rail Ocean / Candy. Not yet looked at on the watch.
- `wkd` in `designs4.py` drew weekdays at half-pixel heights, which cut off the top row of letters in some fonts. Fixed;
  World Plum was rebuilt. The older faces from `designs4.py` were not rebuilt and may still show it.
**23 Dec (later): faster sync, times on every reading, "not worn", tabs keep their place.**
- **Quick and full syncs:** once a day (from 00:30, or when the last sync is too old) a sync asks for everything, as before.
  The syncs in between only ask for what is new since the last complete one, with some overlap: 2 hours for the
  10-minute records, 24 hours for workouts and measurements by hand, last night for sleep (`SyncRange.quick`). The pause
  between two requests went from 150 to 20 ms, and the link runs at high priority during a sync (`WatchLink.hurry`).
  Measured on the phone (debug build): a quick sync takes 1.1-2.6 s, a full one 4.6-4.9 s (before 5.9 s for every sync).
  A full sync after several quick ones found nothing new, so the quick ones miss nothing. Cold start is still 0.7-0.8 s in
  the release build, and the idle My Watch page draws nothing.
- **Times:** every tile and page says when its value was measured, with the phone's own 12 or 24-hour clock (`ui/Times.kt`).
  A total says "Today until 6:10 PM" when the last sync is more than 30 minutes ago. A night only counts as "last night"
  when it ended today. Before, yesterday's steps could still be shown as today's after midnight.
- **Not worn:** the watch stores a 0 when it looks for a pulse and finds none. Two in a row at the end mean that it is off
  the wrist (`WornRule`); My Watch and the heart tile then say "Not worn".
- **My Watch, "Heart":** always showed "--", because this watch sends no live heart rate. It now shows the latest reading.
- **Tabs keep their open page, scroll position and search** (`SaveableStateProvider` in `MainActivity`). Tapping the open
  tab again leads to its front page, and then to the top.
- **Heart rate every 5 minutes is not possible.** Tried on the watch: it refuses the setting and stays at 10 minutes. See
  "Extra record probe", 0207.

**23 Dec: data fixes, reconnecting, speed, reminders (version 1.1).**
- **Storage:** readings moved from one JSON file (rewritten on every change, capped at 20,000) to SQLite
  (`data/ReadingDb.kt`, `databases/readings.db`). The old file is imported once and kept as
  `files/readings.before-db.json`. Checked on the phone: every reading arrived unchanged. A reading is only written and
  sent to Health Connect again when its content really changed (`ReadingMerge`).
- **Day totals:** calories and distance of finished days now come from the days report (0x0110). Before, a day kept
  whatever total the last sync of that day had seen, so days could be far too low. Today's total still comes from 0x0102.
- **No gaps:** a full sync asks for everything since the last *complete* sync (`SyncRange`, 1 to 7 days; the watch keeps about a
  week). A request that gets no reply is asked once more; if it fails again the sync does not count as complete.
- **Sleep report:** the "time to fall asleep" was removed from score, text and Health Connect notes. The watch never
  measured it (a night's record always starts asleep). Nights already in Health Connect were rewritten once.
- **One owner for the link:** `WatchHub` (`CoreWatchApp.kt`) lives as long as the process and owns the Bluetooth link, the
  readings, the reminders and the Health Connect sync. Before, swiping the app away left a link whose data nobody saved,
  and reopening started a second one that competed with it.
- **Reconnecting:** 20 s fast scan, then a background connection request without time limit (`autoConnect`), which costs
  almost no battery and links as soon as the watch shows up. Starts again by itself when Bluetooth is switched on, after a
  phone restart and after an app update. The screen turning on starts a short extra scan.
- **HID is skipped:** a subscription to the watch's remote-control service (0x1812) is never answered, because Android keeps it for itself,
  and cost 4 s on every connect.
- **Reminders (new, My Watch > Reminders):** morning sleep summary (on), watch battery at 20% (on), bedtime (off).
  `reminders/`. On a locked screen that hides private content they only say "New reminder".
- **Speed**, measured on the phone (before = old debug build, after = release build): cold start 4.7-6.1 s → 0.7 s (2.9 s
  in the new debug build); My Watch idle for 5 s 309 frames and 68% of a core → 0-1 frames and about 0%; Face Gallery
  scrolling 23% janky frames → 3%; "Connected" to the first sync about 5 s → 0.7 s; a daily sync about 10 s → 6-8 s;
  APK 62 MB → 4.5 MB.
- **Not tested:** the start after a phone restart (Realme/Oppo phones may also need "Auto launch" allowed for the app),
  a whole night with the new version, and a real low-battery warning. The three notifications themselves were shown with
  the debug broadcast.
- **Known cost:** while the watch is linked the app holds a wake lock, as before, because the 5-minute sync timer stands
  still when the phone sleeps. An alarm instead of the timer could replace it; that needs a test over night.

**22 Dec: sleep report in Health Connect.** Each night's `SleepSessionRecord` now has title `Sleep <score>/100 - <title>` and notes (summary, per-factor verdicts, top 3 tips) from `SleepAnalysis` (`WatchHub.sleepNotes`, passed to `HealthConnectManager.sync`). Health Connect has no sleep-score field, so title/notes is the only place. One-time rewrite of earlier nights via `AppPrefs.hcSleepReportV2Done` (same clientRecordId, newer version). Whether Google Health displays the notes is up to that app.

**22 Dec: sleep report v2 (from reading 12 days of the watch's data).** Findings: bedtimes can vary a lot, this watch reports far more deep sleep and less REM than the textbook ranges (13-23% / 20-25%), it can store short fragments as nights, and night heart rate comes about every 10 min. Changes: sessions < 3 h are fragments, not nights; new *Sleep regularity* factor (15 pts, SD of bed/wake over the last 7 nights); deep/REM (8 pts each) are judged against the textbook range widened to the user's own average from earlier nights; night HR also compared with the user's usual night HR; weights now duration 30, efficiency 15, regularity 15, continuity 10, deep 8, REM 8, HR 7, SpO2 7. New 7-night bar chart (score, bedtime, goal line) and *Patterns* card (swings, short nights, weekly debt, active-day vs quiet-day score once 2+ nights each).

**22 Dec: sleep report.** Health > *Last night's sleep report* (`SleepReportPage.kt`, analysis in `sleep/SleepAnalysis.kt`). Scores the newest non-nap night 0-100 from duration (30, vs age range 7-9 h etc.), efficiency (20), deep (15), REM (15), continuity = wakings + time to fall asleep (10), night heart-rate dip vs the 14 h before bed (5) and night SpO2 (5); parts without data are left out. Also shows hypnogram, stage bars, comparison with the previous 7 nights, bedtime shift, late-workout and low-steps hints, tailored tips, BMI note. Age/height/weight are entered on the page (`AppPrefs.ageYears/heightCm/weightKg`, phone only). Reference ranges are from AASM / Sleep Foundation guidance as I know it, not fetched live. This watch probably over-counts deep sleep; the report says so when deep > 35%.

**22 Dec: face preview.** Tapping a face (Face Gallery or My Faces) opens `FacePreviewDialog` - a big mock watch (straps, case, crown) around the face image, with Install / Delete / Cancel. The image is the static preview; live fields (time, steps...) show on the real watch.

**22 Dec (evening): more helpers.** Health: a *Today* card with progress rings (steps vs goal, sleep vs goal, watch battery;
goals in `AppPrefs.stepGoal` 8000 / `sleepGoalMin` 480, changed with − / + on the Steps and Sleep pages, which also mark
days/nights that reached the goal), a *Weekly summary* page (7-day averages, best day, goal days, from the stored readings),
and on the Health Connect page: Open Google Health / Health Connect buttons, a per-type list of what was collected and what is
still waiting, and *Export as CSV* (`AppViewModel.exportCsv`, saved to Downloads). Health Connect already receives every record
type this watch produces (heart rate, resting HR, SpO2, blood pressure, steps, calories, distance, sleep with stages,
workouts), so there was nothing more to add there. My Watch: an at-a-glance card (battery, steps, heart, last sync, Sync now,
Find watch). Face Gallery: star favourites (`AppPrefs.favoriteFaces`), a ★ Favorites chip and a name search. Checked on the
phone: Today card, My Watch card, stars and search. **Not yet looked at on the phone:** the Weekly summary page, the goal
cards on Steps/Sleep and the extra Health Connect cards (they compile and the app did not crash).

**22 Dec (later still): Health tab redesigned (`ui/HealthScreen.kt`, replaces `DashboardScreen`).** The front page is only a
grid of 8 tiles (Heart rate, Sleep, Steps, Calories, Blood oxygen, Blood pressure, Distance, Workouts) plus a Health
Connect row, each showing its latest value. Tapping a tile opens its own page: heart rate (now, today's low/avg/high,
chart, recent readings), sleep (the full `SleepCard`), steps / calories / distance (today and a bar per day for 7 days),
blood oxygen and blood pressure (latest and recent readings), workouts, and Health Connect (access, sync, auto-sync).
Checked on the phone.

**22 Dec (later): app redesigned like the iPhone watch app, with dark and light themes.** Tabs are now **My Watch /
Face Gallery / Health** on a floating pill bar (`ui/FloatingTabBar.kt`). `ui/MyWatchScreen.kt` is the new home: All Watches
pill (shows the watch + Connect/Disconnect), a sun/moon button (one-tap dark/light), the watch name, Search Settings,
**My Faces** (faces installed from the app, newest first, Edit removes them from the row; `AppPrefs.myFaces`, recorded when a
DFU install finishes) and grouped rows: Clock (12/24-hour), Find My Watch, Workout (control card + workouts list moved here
from the Health tab), Health (opens the Health tab), Appearance (Dark / Light / Same as the phone; `AppPrefs.themeMode`,
default dark) and General (the old Device screen: MAC, connect, info, packet log). Face Gallery is the old Watch face tab
with bezel-framed previews. `ui/Theme.kt` has a dark and a light scheme (orange accent); system bar icons follow the choice.
Apple Watch settings this watch has no protocol for (Notifications, Smart Stack, Control Center, App View, Action Button,
Cellular, Gestures, Accessibility) are deliberately not listed. Checked on the phone in both themes.

**22 Dec: 21 more smart-style faces (7 layouts x 3 themes).** The user sent 7 new screenshots and asked for each layout
in 3 versions (the original look, plus two with a different dial colour and font): `tools/face/designs4.py`. Original
designs in those styles, not copies. Tall Clock / Tall Bronze / Tall Mint (huge stretched numerals, 3 round buttons),
Vital Dash / Vital Navy / Vital Crimson (side rails, battery gauge card, 3 buttons), Trail Compass / Trail Forest /
Trail Dusk (compass ring, seconds sub-dial at (168, 208)), Face Art / Face Sunset / Face Mint (flat portrait, the nose
is the hour/minute divider), Daily Rings / Daily Navy / Daily Plum (HH:MM:SS, three rings whose outer ring is the battery),
Dive Bezel / Dive Green / Dive Orange (analog, coloured bezel, dot hours), Moon Stack / Moon Plum / Moon Ocean (time, moon
strip, heart rate and steps). All use the Smart chip; `BUNDLE_VERSION` 4, picker now shows 85 faces. Only live fields
the watch has are used; moon strip, compass marks, weekday letters row and the portrait are fixed art. Serif themes use
Times/Cambria (Georgia, Constantia and Candara have old-style digits that sit at different heights). **Not yet
installed on a watch**: all 21 build, are word-aligned and pass the opaque-glyph check, but look at them on the watch.

**21 Dec (night): 16 "smartwatch-style" faces.** The user sent screenshots of another maker's watch faces and asked
for the same layouts, plus each one again with a different dial colour and font. These are original designs in
those styles, not copies of the other maker's art. `tools/face/designs3.py` has 8 layouts in 2 themes each: Modular Pro /
Modular Amber, Rings Analog / Rings Violet, Lunar Ring / Lunar Gold, Tall Numerals / Tall Ice, Compass Duo / Duo Teal,
Field Instrument / Field Night, World Ring / World Bronze, Health Graph / Health Green. Every field is live data
the watch has (time, AM/PM, weekday, day, month, HR, steps, kcal, battery). Weather, compass heading, moon
phase, world time and music can't be live on this watch, so the compass, the 24-hour ring and the graphs are fixed art.
New chip **Smart**; `BUNDLE_VERSION` 3; the picker shows 64 faces (checked on the phone).
- Compass Duo turns its hands around an off-centre point: element +20/+22 = (156, 92), not (120, 140). The watch
  validated and installed it (`10 03 01`), and the user confirmed the hands turn around the right-hand dial. So the
  hand centre (+20/+22) can be anywhere on the screen (`Hand` cx/cy in `facelib.py`).

**21 Dec (evening): 20 neon faces + 12-hour clock.** `tools/face/designs2.py` builds 20 faces on pure black in neon
orange / pink / yellow / green / white, all with AM/PM: 10 digital (Neon Mono, Orange Stack, Pink Glow, Lime Dashboard,
Segment, Big Hour, Cyber Grid, Minimal Line, Neon Rings, Pixel Neon) and 10 analog (Pure Minimal, Orange Sport, Pink
Elegance, Green Radar, Yellow Racing, Chrono White, Arc Minimal, Multicolor, Hybrid, Glow Orbit), simple to busy. Many
use baked-in neon glow (`glow_glyphs`) or 7-segment glyphs with dim "ghost" segments (`seg_glyphs`). Bundled with the
first 10 (48 faces in the picker; new chip **Neon**, "Big digits" is now **Digital**). Verified on the watch:
"Lime Dashboard" (month, day, Bluetooth, steps, kcal, HR, battery %, battery icon, AM/PM) validated and installed.
- **12-hour time:** `AT+SHM:12` / `AT+SHM:24` (OnWear `setTimeFormat`), echoed by the watch. Watch face tab →
  "Watch clock: 12-hour AM/PM / 24-hour" (`WatchProtocol.setTimeFormat`). The watch is set to 12-hour now.
- AM/PM (show 6): image 0 = AM, 1 = PM. Bluetooth (show 9): 0 = disconnected, 1 = connected. (Seen in market faces.)
- **Face files must be a multiple of 4 bytes.** The watch rejects a last DFU buffer that isn't word-aligned
  (`10 0A 07`). Market faces end with a 16-byte footer plus FF padding; `facelib.build` and `UiDial.build` now do the
  same. 4 of the first 10 faces were 2 bytes off and were rebuilt.
- After a failed DFU the watch may keep rejecting a buffer at a 4 KB sector start (`10 0A 07` + offset 0x27000, every
  resend). `RealtekDfu` looped forever on that; it now gives up after 8 rejections in total. A new session (restart
  the app) installs fine.
- Bundled faces are written by name (`MarketFaces.importBundled`, `BUNDLE_VERSION` 2), so rebuilt faces replace the
  old copies.

**21 Dec (later): CUSTOM FACES WORK. The "integrity field" is a plain SHA-256, not a signature.** Realtek's DFU SDK
(`BaseBinInputStream.parseImageHeaderEx`, offset helper `a()` = 372 for IC type 9) reads a `sha256` from image-header
offset 372 = file [884:916]. It is **SHA-256 over file[524:884] + file[1172:]**: the image header after the 12-byte
control header up to the hash, then everything after the hash and the empty 256-byte RSA signature slot ([916:1172],
all FF). Matches all 18 market faces exactly. Earlier searches only tried one contiguous range, which is why they
failed. Verified on the watch: an inverted-colour "Big Digits Grey" with the hash rewritten validated (`10 03 01`,
the same edit without it was `10 03 05` on 19 Dec), and an app-designed face ("Ocean Sport") installed and validated.
- `UiDial.seal()` writes the hash; `UiDial.build` and `MarketFaces.recolorBackground` call it. `tools/face/seal.py`
  does the same for files.
- **10 new faces** (`tools/face/designs.py`, library `tools/face/facelib.py`, see "Making new faces" below): Neon Pulse,
  Classic Ivory, Midnight Gold, Sunset Card, Terminal, Activity Rings, Bold Split, Ocean Sport, Paper, Pixel Arcade.
  Shipped in `app/src/main/assets/faces/`, copied into the face library on first start (`MarketFaces.importBundled`,
  once per `BUNDLE_VERSION`; raise it when the bundled set changes). The picker shows 28 faces.
- Only "Ocean Sport" has been installed on the watch so far; whether it *looks* right on the watch (hands, centred
  numbers, battery, date) needs the user's eyes. The other 9 use the same element kinds.

**21 Dec: style filter for faces, and the signing question checked again.** The Watch face tab now has filter
chips (All · Analog · Big digits · Activity & health · Minimal, with counts). The 18 faces are tagged by hand from
their previews in `face/FaceStyles.kt`; an imported face with an unknown name is guessed from words in its name.
Checked on the phone. Three new findings, all negative for custom faces:
- OnWear's `CRC32Checksum.checksumOnlineDialData` only checks the UI_v2.1 footer's u32 at footer+12, and in
  market files that value is the build time (same as +60 in the UI block), not a CRC. It is not the watch's check.
- The 264 bytes before [884:916] are all FF. This fits Realtek's image header: an empty RSA public-key slot
  (256 + 4 bytes) followed by the 32-byte hash/signature slot. An exhaustive SHA-256 search on "Green Analog"
  (every 4-byte-aligned start 0–2600, every 4-byte end and the exact end, field zeroed / FF / cut out, digest
  plain / reversed / word-swapped; scratch script, not kept) matched nothing. So it is still treated as a vendor signature.
- No "switch to installed face N" command exists for this watch. `AT+GDM?` / `AT+SDM:<n>` ("default dial state")
  and `CPM` (photo mode) exist in OnWear's SDK but are untested here; `isSupportDialSwitch` belongs to the JieLi
  SDK, not this watch.
The only way to get more styles is more signed faces from OnWear's market (`api.linwear.top`, account-based), via
the steps in Next steps 2.

**App redesign (19 Dec):** the Studio tab is gone — this watch can never accept a custom or edited face
(see the 19 Dec integrity-check findings below), so the only real "design" feature, installing the 18
signed market faces, already lived in the **Watch face** tab and needed no duplicate page. The app now
has 3 tabs: Health, Watch face, Device. The whole app switched from the old dark theme to a **white/light
theme** (`ui/Theme.kt`, `res/values/themes.xml`, status/nav bar forced to dark icons in `MainActivity.onCreate`
regardless of the phone's own dark-mode setting, since the app no longer follows it). Cards now **flash
briefly when new data arrives** from the watch (`SectionCard`/`MetricTile`'s `flashKey` parameter, a short
tint animation keyed off the value that just changed), the heart-rate number animates when it changes, and
a small pulsing dot marks "connected"/"live" states — meant to make the app feel like it is receiving live
data rather than showing a static snapshot. **Sleep is now the dashboard's hero section**, placed right
under watch status: beyond the existing hypnogram and stage breakdown it now shows a locally-computed
"sleep quality" estimate (clearly labelled as the app's own formula, not a watch metric — see
`ui/SleepCard.kt`'s `qualityOf`), heart rate bucketed into 10-minute windows across the night (chart plus
an expandable list of every bucket), and blood pressure readings taken during that sleep window. **Body
temperature is explicitly shown as unavailable** — this watch has no temperature sensor, so the app says so
rather than inventing a number.

**Watch faces, the short version (18 Dec):** this watch (chip type 0 = Realtek Bee, IC type 9) ignores
the classic Fission custom face that goes over `03F0`. That applies to ours, to OnWear's own build, and even to an
OnWear *market* face file sent that way. OnWear installs market faces another way: as a Realtek image (id 0xFFFE,
"UI_v2.1" format) over **Realtek's silent GATT DFU**, encrypted with AES-256. Both the format (`face/UiDial.kt`)
and the DFU (`ble/RealtekDfu.kt`) are now implemented. The DFU is checked byte for byte against OnWear's own log
of a successful install. "Send to watch" uses this path when the watch reports chip type 0.

**Tested on the watch 18 Dec:** the DFU works. The market face (`market_4150.bin`) installs in ~15 s, validates
(`10 03 01`) and the watch restarts into it; installing it again (same version) works too. **Our own UI_v2.1 face is
rejected at validate with `10 03 05` (CRC/integrity error)** although every data buffer is accepted. The cause is the
32 bytes at [884:916]: the market file with only those bytes zeroed is rejected the same way. They are not SHA-256,
SHA3, BLAKE2, HMAC-SHA256 (DFU key) or an AES-wrapped hash of any start/end range tried (`tools/face` notes below),
so they are probably a keyed hash or signature made by the vendor's packing tool. It covers the image data:
the market file with **one background pixel changed** is also rejected (`10 03 05`), so no edited or app-built
face can be installed until the algorithm (or key) is known. OnWear has no code that builds
these files; market faces come ready-made from its server. See Next steps.

| Feature | State |
|---|---|
| Connect and bind to the watch | ✅ Works and is verified on the watch. The link stays up. |
| Battery | ✅ Works (`AT+GBS?`) |
| Heart rate, SpO2, blood pressure, steps | ✅ Works and is verified. Step totals match the watch's own day totals. |
| **Sleep with stages** (deep / light / REM / awake, minute by minute) | ✅ Verified 16 Dec: every night's segments add up exactly to the watch's own deep/light/REM totals. History (0x0113, last 7 days) plus last night (0x0117). Shown in the app's Sleep card (hypnogram, stage totals, earlier nights). |
| Today's steps, kcal and distance | ✅ Works (command 0x0102) |
| **Start / pause / resume / stop a workout from the app** (19 Dec) | ✅ Verified on the watch through the real UI: "Control watch" card on the Health tab, sport chips, Start, Pause/Resume, Stop. The card shows the watch's own state and re-reads it (`AT+GES?`) when the link comes up. See "Workout control and measuring" below. |
| **Hand measurements from the watch** (0x0118, 19 Dec) | ✅ Decoded: the spot HR / SpO2 readings taken by hand on the watch (60 days kept). Most were not in the history records, so they are new data and now go to Health Connect with the rest. |
| Find my watch | ✅ Verified: writes the standard Immediate Alert (0x2A06) level 1 for 4 s, then 0. The watch buzzed. |
| Spot HR / SpO2 / BP measurement started from the phone | ❌ No such command exists in this firmware or in OnWear's SDK (see below). |
| Write to Health Connect | ✅ Works: HR (one record per hour), BP, SpO2, steps, **sleep sessions with stages**, calories, distance, resting HR (new permission, the user must allow it). **Automatic:** 20 s after each batch from the watch, at app start, and every 15 min. Verified in Health Connect's own data screen. |
| Shown in Google Health (com.fitbit.FitbitMobile) | Heart rate shows on its Heart page. Sleep page still said "No data" right after the first staged write; Google Health reads Health Connect on its own schedule. Check again later. |
| **Face via Realtek DFU (UI_v2.1)** | ✅ 21 Dec: own faces validate and install once the SHA-256 image hash is written (`UiDial.seal`). 10 app faces bundled. |
| **Face actually shown on the watch (old 03F0 path)** | ❌ Never. Cause found 18 Dec: this firmware does not use 03F0 faces at all (a market face sent that way didn't show either). Every transfer completes (366 KB "Stacked Bold" on 16 Dec 19:45: 180/180 blocks, `FSS:23,100`), but the watch keeps its stock face, also after switching faces on the watch. Size is not the cause. The transfer steps match OnWear's code exactly (`startDial` type 1 → `AT+SUM:20`, 03F0, 2048-byte blocks, nothing after), so the watch must be rejecting the file contents. OnWear's own build `ref_1.bin` (233 KB, made by running OnWear's builder) dropped the link at block 50/114, twice. `AT+FSS:17,x` is music control, not a face result. |
| **Studio tab** | 🗑️ Removed 19 Dec: it only ever duplicated the Watch face tab's working "install a market face" picker, because a design made in the in-app editor can never be sent (the watch's integrity check covers virtually the whole file, confirmed 19 Dec, see below) and there is no way to add one outside the maker's own server. The builder code (`DialBuilder`, `UiDial`, `WatchFaceRenderer`, the face-editor state in `AppViewModel`) stays, reachable only through debug broadcasts, for research. |
| **Colour/text edits to a real market face** (19 Dec) | ✅ since 21 Dec with the hash rewritten (validated on the watch). 19 Dec, without it: rejected on the watch: `MarketFaces.recolorBackground` makes a new copy of a real face with its background colours inverted (not a stray byte — a real visible edit), sent by the same DFU path. Rejected the same way as a built-from-scratch face. Confirms the integrity check, not just the unknown DFU rejects custom files. |
| Official signing (18 Dec) | 🔎 No public tool found (searched Realtek/OnWear/XINJI). Next: ask the maker. Draft message, spec and 10 mockup PNGs are in `design-submission/`. PNGs come from the debug broadcast `--ez export_designs true` (files in the app's external `designs/` folder). |
| Watch-face editor (old Watch face tab) | 🗑️ Removed from the app 18 Dec (the watch refuses app-built faces). The builder code (`DialBuilder`, `UiDial`, `WatchFaceRenderer`, view-model face functions) stays for research, reachable only through the debug broadcasts. |
| Ready-made app faces | 🗑️ Removed 18 Dec (both the old 12 and the 10 redesigned ones). An old one left in the saved editor state is replaced by a plain face on load. |
| Read screen size and chip type (command 0x0101) | ✅ Verified: 240×280, preview 160×187, chip type 0 |
| **Install a face on the watch ("Send to watch")** | ✅ **Transfer works (16 Dec):** all blocks acknowledged, watch reports `AT+FSS:23,100`. Takes about 3.5 minutes. Whether the face *looks* right on the watch still needs the user's eyes (see Next steps). Three bugs were fixed to get here; see "Face upload: what went wrong". |

---

## Screens

| Tab | What it does |
|---|---|
| **Today** | Opens first. Readiness, effort and sleep, advice for the day, quick logging, steps by hour, energy, and lists that lead to all pages above. "Choose what to show" hides what isn't needed. |
| **My Watch** | Link status and battery, Sync now, Find watch, My Faces, and rows for Clock (12/24 h), Find My Watch, Workout, Health, **Reminders and alarm**, Appearance (light/dark) and General (address, connect, device info, packet log). |
| **Faces** | The faces this watch accepts, with filter chips, search and favourites. Tap one for a big preview, then Install (about 15 s, the watch restarts into it) or Delete. **Import** adds face files. |
| **Health** | A card for each kind of data; each opens its own page. Sleep report, weekly summary, Health Connect (access, sync, CSV export). |
### Placeholders and what stays live on the watch

The watch's custom-face format only redraws these itself: **`{time}` `{time12}` `{hour}` `{min}` `{day}` (weekday) `{date}` (day of month, "16")**.

Everything else is drawn into the background image when the face is sent and then never changes on the watch. That covers labels, symbols, `{hr}`, `{steps}`, `{battery}`, `{kcal}`, `{spo2}`, `{month}`, `{year}`, `{sec}` and `{ampm}`. The app says so when sending. The 10 ready-made faces use only live fields plus decoration.

The app no longer has ready-made or editor faces (removed 18 Dec): this watch only installs signed market faces.





---

## Building, installing and testing

```powershell
$env:JAVA_HOME="$HOME\jdk-21"; .\gradlew.bat assembleDebug -q --console=plain
```

```powershell
& 'D:\Android\Sdk\platform-tools\adb.exe' install -r app\build\outputs\apk\debug\app-debug.apk
```

- **JDK:** Microsoft OpenJDK 21, unpacked to `jdk-21` in the user folder on 25 Dec (the earlier one in Program Files is gone). Two Gradle runs at
  the same time in this folder break each other. `--configuration-cache --build-cache` makes builds much faster.
- **Tests:** `.\gradlew.bat testDebugUnitTest` (merge rules, days report, sync range, worn or not, times, sleep score, reminder rules, all scores, body signs, headlines, timers, foods, the scale and body values, when the island shows). They run on
  the PC. Never run `connectedAndroidTest` on the user's phone: it uninstalls the app and deletes the readings.
- **For everyday use install the release build:** `.\gradlew.bat assembleRelease`, then
  `app\build\outputs\apk\release\app-release.apk`. It is minified (about 4.5 MB instead of 62 MB) and much faster. It is signed with this PC's
  debug key, so it installs over the debug build and keeps the data. `run-as` and the debug broadcasts only work in the
  debug build. Building on another PC gives another key, and then the phone refuses the update: copy
  `~\.android\debug.keystore` over first.
- `local.properties` needs `sdk.dir=` and `dfu.key=` (see "How OnWear installs a market face"). Without the key the app builds, but cannot
  install faces.
- The SDK is at `D:\Android\Sdk`. Visual Studio's SDK in `C:\Program Files (x86)\Android\android-sdk` also works when
  `buildToolsVersion` is set to the version it has (37.0.0). `assembleRelease` and lint then stop with
  `For input string: "37.0"` because of its folder `platforms\android-37.0`; point `sdk.dir` to a folder with only
  `platforms\android-36`, `build-tools` and `platform-tools` (links to the real ones are enough).
- Drive D: is an external USB drive that dropped out during a build on 23 Dec. Commit and push often.
- Phone: connected over USB with USB debugging on. Its id is shown by `adb devices`.
- Read the app log, i.e. everything the watch and the app send (`-v raw` gives full hex lines):

```powershell
& 'D:\Android\Sdk\platform-tools\adb.exe' logcat -d -v raw -s CoreWatchBle:I
```

- App files (debug build): `databases/readings.db` with its `-wal` file (copy both; read them with `run-as com.corewatch.companion cat`
  through `cmd /c`, because PowerShell 5.1 damages binary output) and `shared_prefs/corewatch.xml` (holds `bind_key`).

**Debug broadcasts** (debug builds only), so tests can run without touching the phone:

```powershell
& 'D:\Android\Sdk\platform-tools\adb.exe' shell am broadcast -a com.corewatch.DEBUG_WRITE -p com.corewatch.companion --ez face_upload true
```

- `--ez face_upload true` does the same as tapping Send to watch.

- `--ez face_build true` builds the face and saves `files/face_last.bin` without sending it.
- `--es face_file <name>` sends a file from the app's external files folder as it is (an MP image goes by DFU).
- `--es char <uuid> --ez read true` reads a characteristic once; the value appears in the log as `R <char> <hex>`.
- The phone must be **unlocked** for any of this: on a locked Oppo/Realme phone the app is frozen.
- `--ez health_sync true` runs a Health Connect sync.
- `--ei theme 2` (dark; 1 = light, 0 = like the phone) changes the look until the app restarts, without storing it.
- `--es reminder morning` (or `signs`, `battery`, `bedtime`, `move`, `water`, `heart`, `week`) shows that reminder now; `alarm` really rings, `alarm_wrist` buzzes the watch even when nobody wears it. With another app in front they come in the island. `--ei sport 1` (2 = paused, 0 = over) and `--ei face 40` (-1 = over) pretend a workout or a watch face on its way; nothing goes to the watch.
- `--es scale <hex> [--el at <ms>]` works as if the bathroom scale had sent these bytes (see "Bathroom scale"; at least 15 bytes, starting with C0). `--es reminder weigh`, `fast` and `fast_done` show those reminders.
- `--ez widget true` draws the home screen widget into `files/widget.png`.
- `am start -f 0x24000000 -n com.corewatch.companion/.MainActivity --es page <key>` opens a page of the Today tab (also in the release build; without `-f` Android drops the page when the app was started by the same command); keys in `TodayScreen.kt`.
- `--es char <uuid> --es hex <hex>` (or `--es text <ascii>`) writes raw bytes to a characteristic.

**Important quirk:** after a restart of the app, a reinstall or a Bluetooth disconnect, the watch often stops advertising
until someone **taps it to wake it**. The app waits for it in the background and links by itself when it shows up.

Before using this app, unbind the watch in OnWear Pro. A watch only talks to one app at a time.
No watch address is built in: choose yours once under My Watch > General > Scan nearby, and the app remembers it.

---

**Android gotcha:** Android's regex engine (ICU) is stricter than desktop Java. Always escape `{` and
`}` in `Regex(...)`, e.g. with `Regex.escape`. Also check `adb logcat -d | Select-String Exception`
when a button "does nothing", because crashes inside `runCatching` only show up as a toast.

**The link does not need the app on screen** (since 23 Dec). After an install the app starts by itself and looks for the
watch.

---

## Code map (`app/src/main/java/com/corewatch/companion/`)

| File | Purpose |
|---|---|
| `CoreWatchApp.kt` | `WatchHub`, one per process: owns link, readings, reminders and Health Connect sync; handles all watch events; one-time repairs |
| `MainActivity.kt` | Permissions, tabs (Today / My Watch / Faces / Health), the debug broadcast receiver |
| `AppViewModel.kt` | State of the screens on top of `WatchHub`, settings, workout control, face library and installs, CSV export, the (UI-less, debug-only) face editor |
| `ui/Times.kt` | How the screens say when something was measured; the clock that keeps "today" and "5 min ago" true |
| `ui/Theme.kt` | Light and dark colour scheme, one colour for each kind of data, `ink()` for coloured text |
| `ble/WatchBleClient.kt` | Search, connect, background wait and retries (`ConnState`), MTU 247, GATT operation queue (logs which request got no answer), log. `WatchEvent` |
| `ble/WatchLinkService.kt` | Foreground service that keeps the app running while linked or waiting; `Restart` starts it after a phone restart or app update |
| `ble/ExerciseDetail.kt` | Workouts minute by minute (0x0184): heart rate, steps, metres |
| `ble/DaysReport.kt` | Final totals of finished days (0x0110) `SyncRange` (what a full and a quick sync ask for) and `WornRule` (on the wrist or not) |
| `reminders/*` | `ReminderRules` and `Reminders` (morning, battery, bedtime); `NudgeRules` and `Nudges` (alarm, medicines, water, move, high heart rate, week, badges); `AlarmActivity` (Stop and Snooze, also over the lock screen) |
| `insights/*` | `HeartMath` (zones, load, stress, VO2max), `DayFacts` (one summary per day), `Baseline` (what is usual), `Wear` (worn time), `Stats`, `Scores` (readiness, training, vitals, sleep plan, energy), `BodySigns` (signs, episodes, rest mode), `Walks` (walks, heart rate at the usual pace, advice), `Burn` (calories by the minute and hour), `Headlines`, `Progress` (records, badges, challenges, journal, cycle), `Insights` (puts it together, advice, trends) |
| `island/*` | `IslandRules` (when it shows, how long, where the camera is; tested on the PC), `Island` (the windows, what is shown and what taps do), `IslandShape` (the drawing), `IslandFeed` (workout, watch face, tap on the camera), `IslandService` (the accessibility service) |
| `scale/*` | `ScaleFrame` (one message, and `ScaleSession`: one weighing out of many messages), `ScaleReader` (the Bluetooth scan), `BodyReport` (body values, levels, body type, `Resistance`, `Whose`, tape places), `WeightTable` (CSV) |
| `insights/Fasting.kt` | Plans, stages and streak of intermittent fasting |
| `train/Training.kt` | Guided workouts, plans, timer, breathing, food list |
| `data/Logs.kt` | What the user enters, badges and day summaries (`logs.db`) |
| `report/Report.kt`, `widget/TodayWidget.kt` | The 7 or 30-day report with PDF; the home screen widget |
| `ui/TodayScreen.kt`, `WalkPages`, `BodyPages`, `SignsPages`, `WeightPages`, `MeasurePages` (tape, fasting), `TrackPages`, `TrainPages`, `ProgressPages`, `Kit` | The Today tab, its pages, and the charts and dialogs they share |
| `sleep/*` | `SleepAnalysis` (score and report), `SleepRegularity` (index, picture, free days), `NightShape` (heart rate through the night) |
| `ble/WatchProtocol.kt` | `WatchLink` and `WatchProtocol` interfaces, `ScreenInfo` |
| `ble/FissionProtocol.kt` | **The watch protocol:** handshake and bind, sync queue, all decoders, hardware info, face upload |
| `face/WatchFace.kt` | Face model, placeholders, `DefaultFaces.first()` (plain default for the debug builder), storage |
| `face/WatchFaceRenderer.kt` | Draws a face, shared by the preview and PNG export |
| `face/DialBuilder.kt` | (Research/debug only) turns a face model into a watch file. It splits live fields from static text and renders glyphs. |
| `face/UiDial.kt` | **UI_v2.1 face file (market format) — what this watch shows.** Built by `DialBuilder` for chip type 0 |
| `assets/faces/*.bin` | The app's 10 own faces, built by `tools/face/designs.py` |
| `face/FaceStyles.kt` | Style groups (Analog, Big digits, Activity & health, Minimal) for the Watch face tab's filter chips |
| `face/MarketFaces.kt` | Library of imported market faces (files/market_faces/), validation, preview decoding |
| `ble/RealtekDfu.kt` | Realtek silent GATT DFU (AES-256, buffer check) that installs UI_v2.1 faces. Started by `FissionProtocol.uploadWatchFace` when the file is an MP image |
| `face/FissionDial.kt` | Classic Fission face file (03F0). This watch accepts the transfer but never shows the face |
| `face/RtkDial.kt` | Realtek "album" face file plus QuickLZ block framing (other Fission watches, chip type 2) |
| `data/*` | Readings: `ReadingDb` (SQLite) and `ReadingRepository` (one background worker, merge by id, keeps 120 days of dense data in memory). Prefs (`AppPrefs`) |
| `health/HealthConnectManager.kt` | Health Connect read/write. HR as one record per clock hour, sleep with stages, resting HR. `deleteOwnSteps` / `deleteOwnHeartRate` (one-time cleanups, flags in `AppPrefs`) |
| `ui/SleepCard.kt` | **The dashboard's hero card**: hypnogram, stage totals, earlier nights (tap to view), app-computed sleep-quality estimate (`qualityOf`, clearly labelled as not a watch metric), heart rate bucketed into 10-minute windows across the night with an expandable per-bucket list, blood pressure readings during that sleep window, and an explicit "no temperature sensor" note |
| `ui/WatchControlCard.kt` | Start/pause/resume/stop a workout, find my watch |
| `ui/*` | Compose screens. `SectionCard`/`MetricTile` (in `DashboardScreen.kt`) take an optional `flashKey`: when it changes, the card briefly tints — the "live data just arrived" cue used across the dashboard. `StatusDot` marks "connected". It stands still: the pulsing one kept the screen drawing all the time. |

---

## The watch protocol ("Fission", as used by OnWear Pro)

GATT service `c2e6ffb0-e966-1000-8000-bef9c223df6a`:

| Char | Role |
|---|---|
| `ffb3` / `ffb4` | AT command write / notify |
| `ffb1` / `ffb2` | Big-data write / notify |
| `ffb6` | Stream notify |

### AT commands

ASCII, NUL-terminated: `AT+X?\0` reads and `AT+X:v\0` sets. Replies look like `AT+GBS:86,0`.

**Handshake (verified):**
1. `AT+MTU?` → `AT+MTU:244`
2. `AT+MTU:244`
3. `AT+SPS:AND`
4. **`AT+BDQ:<key>` (bind; required)**
5. `AT+SUT:<epoch secs>`
6. `AT+GBS?` → battery `%,charging`

Without the bind, big-data requests get no reply and the watch drops the link after about 60 s. The reply is `AT+BDQ:1` on first bind and `AT+BDQ:5` later; both are fine. The bind key is `"r,k"`: r = millis % 10000 and k = (r + sum of the 6 MAC bytes) % 1000000. It's generated once and stored.

**Never send** `AT+RST`, `AT+RES`, `AT+OFF` or BDC (unbind), or any other command whose effect is unknown.

### Workout control and measuring (19 Dec, all verified on this watch)

| Command | Meaning |
|---|---|
| `AT+ESS:<sport>,<state>,0` | Workout control (OnWear `controlGpsStatus`). State **1 start, 2 pause, 3 resume, 0 stop**. State 4 is rejected with `AT+ERR:INVAL PARA`. Sport 11 (outdoor walking) tested; the watch showed the workout screen. |
| `AT+GES?` → `AT+GES:<n>` | Current workout state: 0 idle, 1 running, 2 paused. |
| `AT+ESS:<sport>,<state>,0,<n>` (inbound) | The watch confirms each change, also when the user changes it on the watch. The 4th number (10, 12, 13 seen) is unexplained. A workout also ended on its own once (`ESS:11,0,12`) ~25 s after start. |
| `AT+CHD:1` / `AT+CHD:0` | Accepted (echoed), but **no heart-rate notifications ever arrive**: the watch has no standard Heart Rate service (0x180D) at all. Live HR from the phone is therefore not available. Left unused. |
| `AT+CFD:M,1` | `AT+ERR:INVAL PARA`. (`M,0` is echoed.) |
| `AT+GRH?` | `AT+GRH:0`, no resting HR stored. |
| GATT 0x2A06 write 01 / 00 | Immediate Alert: makes the watch buzz (find my watch). |

Hand measurements, big-data **0x0118** (needs a time range; 0x0119 and a request without range reply "no data"): 8 bytes
per record, `[0:4]` time (LE), `[4]` heart rate, `[5]` SpO2, rest 0. One kind per record, the other byte is 0.
Debug aid: `--es big 0118 --ei days 60` requests any one big-data command and
logs the raw reply as `Raw 8xxx` (read-only, `FissionProtocol.probeBig`).

**Exercise detail 0x0184 (decoded 19 Dec, corrected 25 Dec):** workouts minute by minute (`ble/ExerciseDetail.kt`).
Blocks of 736 bytes (FF padded), up to 60 records of 12 bytes each; header `[0:4]` **end** of the first minute, `[4:8]`
workout start, `[8:10]` interval 60 s, `[10:12]` count, `[12:14]` record size. A longer workout has several blocks with the same start.
Record: `[0:4]` pace in s/km, `[4:6]` kcal, `[6:8]` **steps in this minute**, `[8]` metres, `[9]` **heart rate** (0 = none found).
Verified on every recorded walk: highest, lowest and average of byte 9 are those of the exercise report 0x0115, and the sums of steps, metres and
kcal are its totals (up to about 1 %, a few minutes are missing at the end). Until version 1.6 byte 6 was taken for the heart rate: at a walk both are around 100 to 120.

**Measuring from the app:** nothing in OnWear's SDK starts an on-demand HR, SpO2 or BP reading (the only "hand measure"
call reads what was taken on the watch). The watch measures HR itself during a workout (average/max/min are in the
0x0115 record) and on its own schedule. Not on this watch at all: stress, air pressure, blood glucose, body
temperature, HRV, ECG.

### Big-data requests

A 20-byte request:

`FF FF 42 47 01 00 | cmd (2, BE) | 00 00 | begin (u32 BE) | end (u32 BE) | checksum (2)`

The checksum is computed over the frame with the checksum bytes at 0: sum = sum of the bytes, then the checksum = [~(sum>>8), ~sum].

The reply starts with a 20-byte header: cmd | 0x8000 at [6..8] and the content length at [8..10] (BE). Then come packets of `[2-byte running byte count][data]`; strip the 2 bytes. Values inside the content are little-endian. The watch clock is UTC epoch.

| Cmd | Content |
|---|---|
| 0x0101 hardware info | 148 bytes, see below |
| 0x0102 today | On fw 4150 (400 bytes): time [0:4], steps [4:8], **kcal** [8:12], metres [12:16]. The other fields are unreliable and not used. |
| 0x0180 HR | 76-byte blocks: t0 [0:4], interval minutes [8:10], 60 × 1-byte samples at 16+i. 0 = the watch found no pulse (not worn), 255 = that time is still to come. The block that starts at 20:10 ends with an extra 0 for 00:10, which the next block has as well. |
| 0x0181 steps | 256-byte blocks: t0, interval, count [10:12]. Samples are u32 at 16+4i and hold the **running total since local midnight**. The 00:00 sample still holds the previous day's total, so the app assigns it with day(t-1) and converts totals to per-interval deltas. |
| 0x0182 SpO2 | 136-byte blocks, 1 byte at 16+2i. Start time [0:4], minutes between samples [8:10] (10 on this watch), number of samples [10:12] |
| 0x0183 BP | 136-byte blocks: systolic at 16+2i, diastolic at 17+2i. Header as in 0x0182, also every 10 minutes |
| 0x0113 sleep history | Records of 224 bytes (byte[4]==0) or 824. Little-endian: record time [0:4], version [4], has-nap [5], nap segment index [6], start [8:12], end [12:16], deep min [16:18], light min [18:20], REM min [20:22], resting HR [22] (0 on this watch), segment count [23], then segments at 24+4i: **stage** [0] (0 awake, 1 light, 2 deep, 3 REM), minutes [2:4]. Segments run back to back from start. From OnWear `BigDataParseManage.parseSleepRecords`; stage map from OnWear `HealthDataWriter.mapSleepTypeToHealthConnect`. |
| 0x0117 current sleep | No time range (like 0x0102). One record in the same layout: the latest night, which may not be in 0x0113 yet. |

The app requests these one at a time (8 s timeout) on connect and every 5 min. It also syncs when asked, at most once per 20 s. A full sync (once a day) reaches back to the last complete one (1 to 7 days) and asks for 7 days of sleep, 30 days of workouts and 60 days of measurements by hand; the others are quick syncs (see Status, 23 Dec). The watch always answers with whole blocks around the time asked for.

### Hardware info 0x0101 (verified on this watch)

The live reply was:

`000000003230323231<the watch's Bluetooth address as ASCII>0000422D56312E30300056302E3035...58494E4A492D4331...F0001801A000BB00...F4F4...`

| Bytes | Meaning |
|---|---|
| [0] | Layout version (0 here: no extended fields) |
| [1] | **Chip type: 0** (1 = HiSilicon, 2 = Realtek) |
| [108:110] | Width, LE = 240 |
| [110:112] | Height = 280 |
| [112:114] | Preview width = 160 |
| [114:116] | Preview height = 187 |
| [134] | Feature bits = 0xF4: bit1 (compressed faces) = 0, so **no compressed faces** |

Strings: [24:32] hardware version "B-V1.00", [32:40] firmware "V0.05", [48:72] name "XINJI-C1", ui [138:146] "4150-01".

### Workouts 0x0115 and days report 0x0110 (decoded 18 Dec, verified on this watch)

Workouts are requested in every sync (`requestSync`), the days report only in the daily full one.

**Exercise report 0x0115**: 256 bytes per workout, little-endian. `[8:12]` begin, `[12:16]` end (also at `[0:4]`), `[16:20]` seconds (= end − begin, verified),
`[20:24]` steps, `[24:28]` kcal, `[28:32]` metres, `[36]` sport code, `[37]` max HR, `[38]` min HR, `[39]` average HR.
`[40]` is the highest and `[41]` the average number of steps a minute, the float at `[208]` the average speed in m/s and the one at `[212]` the average pace in s/km (not used by the app).
20 more `(time, value)` pairs at `[44 + 8i]` are not decoded. Workouts become `ReadingType.EXERCISE` readings
(id `ex-<begin>`, `Reading.workout`), shown in the **Workouts** card (`ui/WorkoutsCard.kt`) and written to Health Connect as
`ExerciseSessionRecord` (**new permission `WRITE_EXERCISE`: the user has to tap "Review access" once**). Steps, distance and
kcal are not written again: they already go in as day data, and Health Connect links the heart-rate samples inside a session by itself.
Sport codes are OnWear's `FissionEnum.SPORT_*` (`data/Sports.kt`, mapped to Health Connect types in `HealthConnectManager.exerciseType`).
This watch records type 11 = outdoor walking, probably auto-detected. A session of exactly 300.0 min is
most likely a workout left running that the watch capped.

**Days report 0x0110**: 60 bytes per day: `[0:4]` stamp, `[8:12]` steps, `[12:16]` kcal, `[16:20]` metres, `[20]` avg HR, `[21]` max HR, `[22]` min HR,
`[23]` avg SpO2 (always 0 here), `[24:26]` sport min, `[26:28]` intense min, `[28:30]` deep sleep min, `[30:32]` light sleep min, `[32]` systolic,
`[33]` diastolic, `[34:36]` eye time, `[36]` max stress, `[37]` stress level. **The stamp is just after midnight and the record is the day that
just ended**, so the day is the date 12 h before the stamp. Today's row doesn't exist until midnight. Checked against the record commands:
steps equal the 0x0181 day totals on all 5 days, and deep/light sleep equals the 0x0113 night on 4 of 5 nights (the fifth
was lower in the report; sleep stays sourced from 0x0113). Since 23 Dec its kcal and metres are stored as the totals of finished days (`ble/DaysReport.kt`).

### Extra record probe (18 Dec, verified on this watch)

Debug broadcast `adb shell am broadcast -a com.corewatch.DEBUG_WRITE --ez probe true` (needs the watch connected and
bound) sends 13 read-only requests (`FissionProtocol.probe()`) and logs each reply as hex in logcat tag `CoreWatchBle`
(takes about 5 s). Findings on fw 4150:

| Cmd | Result |
|---|---|
| 0187 stress, 0188 air pressure, 0189 blood components, 018A blood glucose, 0252 system function switch, 0104 sport list | **Not supported.** The reply header is `0x6xxx` (e.g. `6187`) with length 0, not `0x8xxx`. (This reading of `0x6xxx` is an inference, but it was the same for every command the SDK lists that this firmware lacks.) |
| 0110 days report, 0115 exercise report | **Decoded**, see the section above. 0114 exercise list (20-byte records: end, begin, begin, end, sport code) only repeats 0115. |
| 0111 hours report (8736 B) | **Decoded 25 Dec**, not used: 52 bytes per hour, `[0:4]` time, `[8:12]` steps, `[12:16]` metres, `[16:20]` kcal, all as the **running total of the day up to that hour** (the 00:00 record holds the total of the day before). The rest is 0. |
| 0207 HR check para (`0000A0050A000100`) | **Decoded 23 Dec** (OnWear `HrDetectPara`), little-endian: start [0:2] and end [2:4] in minutes of the day, **interval in minutes [4:6]**, on [6]. Command 0307 sets it: a header with length 8, then `00 08` and the 8 bytes (`FissionSdkBleManage.setHrDetectPara`). Writing the same 10 minutes back is confirmed with a header `8307` that repeats the length, with nothing after it. **An interval of 5 is refused** (`D307`) and the watch stays at 10. OnWear itself only ever sends 10. |
| 0204 HRlev algo, 020B HR warn para (`000000000001071C1A0C120006000000`) | Reply with settings data (alert thresholds), not decoded. The commands that set them are unverified. |
| 0112 sleep report | Reply header `8112`, no data. |

So this watch has no stress, barometer or glucose records, and the SDK has no body temperature, HRV or ECG record at
all. Done since: exercise sessions, their minutes (0184) and the daily report. Still open: GPS 02xx, and the alert settings (0204, 020B, set commands unverified).
The probe now covers only 0119, 0207, 020B and 0204; the other commands in the table above were checked once and are gone from it. 0118 is now decoded in the normal sync.

### Bathroom scale (25 Dec, verified on one scale)

Scales for OKOK (Chipsea chips) are never connected. While somebody stands on them they send a Bluetooth advertisement several times a second. Its manufacturer data, **the two bytes of company id included** (15 bytes, big endian):

| Byte | Meaning |
|---|---|
| 0 | `C0` = this version of the protocol |
| 1 | A counter that changes with every message. Not the number of the weighing |
| 2-3 | Weight. Unit and decimals: see byte 8 |
| 4-5 | Resistance, ohm x 10. Top bit set = weight and resistance are encrypted (the app says so and gives up) |
| 6-7 | Product number |
| 8 | Bit 0: settled (final). Bits 1-2, decimals: 0 = one, 1 = none, 2 = two. Bits 3-4, unit: 0 kg, 1 jin, 2 lb, 3 st:lb. Bit 5: also meant for body fat |
| 9-14 | The scale's own address. Has to be the sender's, so other devices with `C0` are never mistaken for a scale |

Order of a weighing: bit 0 off with the moving weight, then on with the weight on the display, repeated for some seconds. After stepping off, 0 kg with bit 0 off; the old resistance stays in the messages until the next one. After about 20 s it is quiet.

**Listening** (`ScaleReader`): Android refuses a sixth scan within 30 seconds, so going from page to page keeps the scan that runs. In the background a low-power scan filters by the scale's address; tried on this phone with nearby devices of both address
types (public and random): about one message a second came through, none from others. In `dumpsys bluetooth_manager`, "0 results (3)" means no results; the 3 is the scanner's number.

Other scales of the family, read from the OKOK app and **not built or tested**: `CA` (byte 1 = 10, 11 or 20: other layouts, for 20 the weight is in 10-11 and ohm x 10 in 12-13), `C4`/`C5`/`C8`/`CB` (newer, partly with several frequencies), `FFF0` (has to be
connected; service FFF0/FFF1) and the Bluetooth standard's own weight scale service (181D/181B).

### Face upload: how OnWear chooses the format

OnWear's `FissionSdk.startCreateDial` decides:
- chip 1 → HiSilicon format (not implemented)
- chip 2 → `RtkDialUtil` + QuickLZ, sent with `startDial(…, 3)`
- else, if compressed faces are supported → v2 `FissionDialUtil` + QuickLZ (type 3)
- **else → the old `com.szfission.wear.sdk.util.FissionDialUtil.getDiaInfoBinData`, sent with `startDial(…, 1)`**

The last case is this watch's path, implemented in `FissionDial.kt`.

**Transfer** (`FissionSdkBleManage.startDial`):
1. Send `AT+SUM:20`. The watch answers `AT+SUM:20` (n in {1, 6, 10, 11, 20, 21} means go). About 2.5 s later it sends **`AT+FSS:25,1`** (entered transfer mode). **Wait for that before the first block**; data sent earlier is lost. `AT+FSS:25,0` means it left transfer mode (also sent ~20 s after giving up on a block). During the transfer it reports `AT+FSS:23,<percent>`.
2. Split the file into 2048-byte blocks. Each block is sent as `payload = block + checksum`. The checksum is the ones'-complement 16-bit sum of the bytes, inverted, written BE.
3. Header: `frameHeader(cmd, payload.size, [offset BE4][block count BE2][block no.+1 BE2])`. cmd is **03F0** for the classic face, 03F3 for Realtek.
4. Write the 20-byte header **as its own write** on `ffb1`, then the payload as packets of `[running byte count BE2][up to MTU-2 bytes]`, **one packet per write** (MTU = the `AT+MTU` reply, 244). Gluing the header onto the first packet misaligns every packet and the watch silently ignores the block (OnWear: `BleComService.g` splits off the header and calls `b(cmd, header, body)`).
5. The watch acks each block with a header whose cmd is 83F0 (or 83F3). Bytes [14:16] are the total and [16:18] the progress. The next block is sent only after the ack (~0.6 s per block). 10 s timeout per block, 2 retries.

**Face upload: what went wrong (fixed 16 Dec)**
1. `DialBuilder` crashed on Android before sending anything (regex with an unescaped `}`).
2. Blocks were sent before the watch entered transfer mode (now waits for `AT+FSS:25,1`).
3. The header was glued to the first data packet (now a separate write).
Also: Oppo/Realme phones freeze the app when the screen goes off. `WatchLinkService` (foreground service, "connectedDevice" type, partial wake lock) now runs while linked so uploads and syncs survive a locked screen.

**Classic Fission face file** (`FissionDial.kt`), with no compression and no CRC:
- **1024-byte fixed header:** OnWear's `getHeaderByte(1024)`, copied byte for byte.
- **1024-byte element table** (numbers LE):
  - [0:4] create time BE, [8:10]/[10:12] preview w/h
  - Entries at 12 + 48·i: x +0, y +2, w +8, h +10, image offset +12 (u32, counted from the start of the preview image), icon type +16, colour RGB565 +42
  - Per-entry "shows / drawn as" bytes at 780+2i / 781+2i
  - Entries in order:
    0. background (ICON_BACKGROUND 0, SP_NOTHING 0xFF, EM_PNG_STATIC 1)
    1. hour (ICON_NUM 4, SP_HOUR 3, EM_DIGIT_STRING 2)
    2. colon (ICON_WIDGET 1, SP_NOTHING, PNG_STATIC)
    3. minute (ICON_NUM, SP_MINUTE 4, DIGIT_STRING)
    4. weekday (ICON_WIDGET, SP_WEEK_TEXT 7, EM_PNG_OFFSET 4: 14 images)
    5. day of month (ICON_NUM, SP_DAY 2, DIGIT_STRING)
  - [844]=0xC8, [845]=0, [846:848] = LE checksum of table[0:10], [848:1024] = 0xFF
- Then the preview image, the background, and the image strips (hour digits 0-9, colon, minute digits 0-9, 14 weekday images, day digits 0-9). All images are **RGB565 big-endian, no alpha**.
  - Glyphs are drawn on black. OnWear's glyphs are on black too, so the firmware probably treats black as transparent. **Unconfirmed.**
- Other constants from OnWear (other SP_ fields exist: SP_HEARTBEAT 11, SP_STEPS 127, SP_SPO2 10, battery 27-29…). OnWear doesn't use them in custom faces, so live HR or steps on a face is possible in principle but untested.

### Market-style faces: UI_v2.1 over Realtek silent DFU (this watch, 18 Dec)

**How OnWear installs a market face** (`FissionSdk.readyStartDfu` → `FissionSdkBleManage.startDfu`, seen in
OnWear's log of 16 Dec 20:41, which includes the Realtek SDK's own trace, tag `clx`):
1. `AT+CCS:1` (fast connection), then `AT+SUM:1`. The watch echoes `AT+SUM:1`.
2. Two seconds later, Realtek DFU (`com.realsil.sdk:rtk-dfu:3.10.5`, `GattDfuAdapter`) on the same link.
   DfuConfig: OTA work mode 0x10 (silent), protocol type from the watch, buffer check on, breakpoint resume off,
   secret key (64 hex chars, kept out of the repo: `dfu.key=` in the git-ignored `local.properties`; read from
   OnWear's `FissionSdkBleManage.b`).
3. The watch restarts into the new face ~1 s after the activate command (it was back 13 s later).

**What the watch reports** (read with the `--ez read true` probe below):
- OTA service `0000d0ff-3c17-d293-8e48-14fe2e4da212`: `fff3` protocol type = `12 00` (0x0012), `fff1` device
  info = `09 01 00 07 00 08 00 00 F0 0F 00 00` (IC 9, spec 1, flags 0x07 = buffer check + AES on + AES mode 1
  (all 16-byte blocks), max buffer check 0x0800), `ffd2` MAC, `ffd3`/`ffd4` patch/app version, `ffe0` image versions.
- DFU service `00006287-…`: data `6387` (write without response), control point `6487` (write + notify).

**DFU protocol 0x0012, silent mode** (SDK classes `n.e`/`n.g`; implemented in `ble/RealtekDfu.kt`). Control point
answers are notifications `[10][opcode][status 1=ok][data]`:

| Step | Write to 6487 | Answer |
|---|---|---|
| Enable buffer check | `09` | `10 09 01` + max buffer u16 (2048) + MTU u16 (247) |
| Target image info | `06 FE FF` | `10 06 01` + version + offset (0) |
| Start | `01` + AES(12-byte control header + 4 zero bytes) | `10 01 01` |
| Receive from offset 12 | `02 FE FF 0C 00 00 00` | **none**: the SDK only waits for the write to succeed, then streams |
| Data | 2048-byte buffers to 6387 in 240-byte packets, then `0A` + size u16 + check (2 bytes) | `10 0A 01` + offset u32 (12 + bytes so far) |
| Validate | `03 FE FF` | `10 03 01` |
| Activate and reset | `04` | none, the watch reboots |

- Data = the file after its 512-byte MP header and 12-byte control header (243 844 bytes for the market face).
- AES-256-ECB with the key above, no byte swapping (`libRtkAesJni.so` is a plain table AES). Every whole
  16-byte block of every packet is encrypted. A trailing part under 16 bytes is sent as it is.
- Check value: XOR of the encrypted buffer's little-endian 16-bit words, written high byte first.
- Packet size = (MTU − 3) rounded down to 16 = 240.
- `tools/face/verify_dfu.py <ota.bin>` reproduces OnWear's logged start packet `58A4D11E…286A` and the first 10
  buffer checks exactly.

**UI_v2.1 face file** (`face/UiDial.kt`; reverse-engineered from the market face `ota.bin`, 244 368 bytes):
- [0:512] MP header items `id u16, len u8, value`: 0x01 bin id 0x0903, 0x02 version 0x08000000, 0x03 part number
  (00 + 31×FF), 0x04 data length (= file − 512), 0x11 OTA version 1, 0x12 image id 0xFFFE, 0x14 image size,
  0x15 secure version 0, 0x16 image version, 0x22 = 2; zeros after.
- [512:1536] image header: `09 00 70 19 FE FF 00 00` + payload length (file − 1536), UUID
  `1d6a69f12f38ea1182a767370a3ca32e` at 524, version at 608, FF elsewhere. [884:916] holds 32 bytes in the
  market file; no SHA-256 of any region matched (also tried byte-reversed). OnWear's own header writes zeros there, so we do too.
- [1536:2560] element table: [0:4] time, [8:12] preview 160×187, 16 entries at 12 + 48·i (x, y, **one glyph's**
  w/h, **index of its first image**, icon (4 digits, 1 weekday, 0 background), +18 = 1 in every entry, +19 = 1 if
  compressed), shows/count bytes at 780 + 2i (FF/1 background, 3/2 hour, 4/2 minute, 7/4 weekday, 2/2 day, 1/2 month),
  checksum at 846 = inverted sum of table[0:10]. Everything else is 0.
- [2560:] `UI_v2.1\0`, u32 0, u32 image count, zeros, at +52 header size (64 + 4·count), +56 total image bytes,
  +60 time, +64 image offsets (from 2560). Images: preview, background (raw RGB565 BE), then each element's glyphs
  (digits 0-9; weekdays: 7 Chinese then 7 in the second language, Sunday first). Footer 18 bytes:
  `UI_v2.1\0` + u32 0 + time + `FF FF`.
- Compressed images: H × u32 row offsets (from the image start), then per row ops `[L][R][L colours BE]`
  ("these L colours, R times"). We write runs as `01 n c` and literals as `n 01 c…`. Glyphs are **opaque**,
  so `DialBuilder` paints each glyph on the average colour of the background under it.
- `tools/face/check_ui.py <file> <out.png> [HH MM weekday day month]` checks every field like the watch would and
  renders the face (verified on the market face).

**Realtek album face** (`RtkDial.kt`, for chip type 2 watches, not this one):
- Layout: "HGWF" 64-byte header, ARGB8565/RGB565 resources with 8-byte headers, a JSON element list (func 43 background, 47 time, 8 week, 2 day), and a CRC-32 (table 0xEDB88320, init 0, no final xor).
- The whole file is wrapped in "PCBL" 32-byte block headers with QuickLZ *stored* (uncompressed) blocks.
- OnWear RLE-compresses the background with a native library; we send it uncompressed (untested).

---

## Making new faces (21 Dec)

`python -X utf8 designs.py <out dir>` (run from `tools/face`) builds every face in `FACES` as `<name>.bin` + a full-size
render `<name>.png` + `sheet.png`, and warns when a live field's glyph background differs from the face behind it
(battery icons always warn: their border is the outline; ignore). Copy the `.bin` files to `app/src/main/assets/faces/`,
add the names to `face/FaceStyles.kt`, raise `MarketFaces.BUNDLE_VERSION`, set `NEW_SINCE` to it and list them in `NEW_FACES`. Single file to the watch: adb push it into the
app's external files folder and `--es face_file <name>`.

`facelib.py` copies the market layout: header [0:1536] from `template_header.bin` (a market face's, lengths patched at
50, 66 and 520), then the element table, the UI block, and the hash. Element table entry (48 bytes at 12 + 48·i):
x +0, y +2, glyph w +8, h +10, first image +12, icon +16, 1 at +18, compressed +19, **alignment of x at +40**
(0 left, 1 centre, 2 right). Hands: +20 centre x (120), +22 centre y (140), +24 width, +26 height, +28 pivot y
inside the image. Byte 780 + 2i = what it shows, 781 + 2i = draw mode:

| Shows | Code | Icon / mode | Images |
|---|---|---|---|
| background | 0xFF | 0 / 1 | raw RGB565 240×280 |
| fixed image | 0xFF | 1 / 1 | 1 |
| month, day, hour, minute, second | 1, 2, 3, 4, 5 | 4 / 2 | digits 0-9 |
| heart rate, steps, kcal, distance, battery % | 11, 127, 128, 129, 17 | 4 / 2 | 0-9 `.` `/` `-` `:` (14) |
| weekday | 7 | 1 / 4 | 14: 周日…周六, SUN…SAT |
| battery level | 19 | 1 / 4 | 11 (0 … 100 %) |
| AM/PM, Bluetooth link | 6, 9 | 1 / 4 | 2 each |
| hour / minute / second hand | 3, 4, 5 | 3 / 6 | 1 raw image pointing up; **0x0000 is see-through** |

Glyphs are opaque (they carry their own background colour), so live fields go on flat colour. Distance's decimal
point and the Bluetooth image order are untested.

## Next steps

**Health features: follow `docs/HEALTH_PLAN.md`.** Phases 0 and 1, walking and calories, and weight with the scale are built. Next is phase 2 (day dial, last coffee, energy forecast), when the user asks for it.

0. **Look at "Ocean Sport" on the watch** and install a few of the other new faces; fix any layout issue in
   `designs.py` and rebuild.
1. ~~Find how the 32-byte integrity field at [884:916] is made.~~ **Solved 21 Dec: SHA-256, see Status.** (The 19 Dec
   conclusion below, "cannot be done offline", was wrong: it only tested contiguous hash ranges.)
   New test (`AppViewModel.mutateAndSendMarketFace`, debug broadcast `--es face_mutate "<name>" --ei offset <n> [--ei xor 1]`,
   flips one byte of a real stored market face and tries to install the result — read-only to everything except the
   one DFU attempt, the watch just refuses a bad image): a byte at offset 500 (MP-header padding, well before the
   known field) **is accepted** (`10 03 01`, installed). Bytes at 1596 (inside the element table, nowhere near
   [884:916] or any image), 2560 (the `UI_v2.1` block marker) and 244367 (the very last byte of the file) are **all
   rejected** (`10 03 05`), each tested on an otherwise-untouched copy of a real market face. So the check covers at
   least from somewhere before the element table to the end of the file — in effect the whole face, not just the
   32-byte field. Combined with every hash/HMAC/AES guess already failing (next paragraph) and market faces coming
   "ready-made from its server" with no public builder, this is almost certainly a real signature made with a private
   key the maker's server holds, not a checksum we can reproduce. **There is no remaining lead to build a custom face
   this watch will accept; don't spend more time on it.** What *is* possible, and done: Studio's "Put a face on the
   watch" section installs the maker's own signed faces.
   **Recolour test (19 Dec, `MarketFaces.recolorBackground`, debug broadcast `--es face_recolor "<name>"`):** makes a
   *new, separate copy* of a real market face (the original is never opened for writing) with its background pixels
   bitwise-inverted — a real, visible colour change, not a stray byte, and the file stays exactly the same size since
   the background is stored raw. Tried on "Big Digits Grey": same result, `10 03 05`, rejected. So recolouring (and
   by the same reasoning, changing any glyph's colour or any text/digit image) a real market face is blocked for the
   same reason as above; it isn't specific to the earlier single-byte tests.
   Already ruled out before this (scripts `tools/face/hash2.py`…`hash7.py <ota.bin>`): SHA-256/SHA3/BLAKE2s over any
   4-byte-aligned range from starts 0/512/520-528/…/2560 to every end, field raw/zero/FF/skipped, 32-bit word
   swaps, AES-encrypted stream, HMAC-SHA256 with the DFU key (and halves), ctrl-flag variants, FF/00 flash padding.
2. Done 18 Dec: **"Faces for your watch" picker** at the top of the Watch face tab (`face/MarketFaces.kt`,
   `MarketFacesSection` in `ui/WatchFaceScreen.kt`, `AppViewModel.installMarketFace` etc.). Import (system file picker,
   several at once) checks the file is a UI_v2.1 image for IC type 9, copies it to `files/market_faces/`, shows the
   face's own preview (image 0, decoded from the file), and installs it by DFU on tap. `.bin` market faces dropped
   into the app's external files folder (adb push) are imported automatically on the next refresh. Verified on the watch.
   OnWear saves every download as `Android/data/com.linwear.top/files/Download/ota.bin` (overwritten each time); the
   user has to copy it out (file manager or computer) because other apps can't read that folder.
   **18 Dec: faces collected from OnWear.** OnWear's face market only opens while OnWear is paired to the watch
   (stop CoreWatch, OnWear → Connect Device → XINJI-C1, confirm on the watch). My → Change your Watch face → My →
   "My Watch Faces" lists the faces on the user's account (free). Each face's page has "Sync Watch Faces", which
   downloads it to `ota.bin` and installs it. The files were pulled with adb after each sync and pushed into
   CoreWatch's external files folder, where the picker imports them. Scripts: `tools/face/grab.ps1`, `grab_all.ps1`.
   Paid faces (US$0.99) were not touched. Collected: 13 from "My Watch Faces" + 4 more from "Favorite" (OnWear ids
   4599 4606 4677 4678 4681 4682 4702 4703 4708 4719 4726 4736 4738 4749 4761 4770 4773; 4756 = Big Digits Grey,
   already in). All 18 are in the app's picker on the user's phone under readable names; "Activity Dashboard" (4677)
   was installed from the picker and validated (`10 03 01`). After using OnWear, force-stop it: CoreWatch then
   reconnects with its stored bind key (no re-pairing was needed).
   Newer market faces use more element types than our builder knows: compressed background (+19 = 1 on the
   background entry), AM/PM (shows 6 and 9), heart rate (0x0B), steps (0x7F), fixed images (FF with icon 1).
   `check_ui.py` renders them (non-digit fields show their first image).
3. (old) A Bluetooth HCI snoop capture of OnWear is no longer needed for faces.
2. **Google Health sleep:** check later whether it picks up the staged sessions from Health Connect. If it never does, compare with what OnWear writes (title "Nighttime sleep", same stage types).
3. **If digits show as black boxes on a photo background**, the firmware doesn't treat black as transparent. Bake a background crop into each glyph, or advise solid backgrounds.
4. **Check the weekday order:** Sunday-first was assumed. The watch shows the wrong weekday if not; fix `DialBuilder.weekNames()`.
5. Optional:
   - live HR / steps / battery fields via extra table entries (SP_HEARTBEAT 11, SP_STEPS 127, SP_BATTERYLEVEL100 27). Unverified.
   - an alarm instead of the wake lock for the regular sync (see Status, 23 Dec)
   - check the new thumbnail gallery on the phone

---

## Reverse-engineering material

- **OnWear APKs and dex text dumps:** `D:\Android\onwear\`
  - `base.apk` and splits, pulled from the user's phone
  - `dex\classes*.txt`, `fissionv2.txt`, `szfission7.txt`
  - Key classes:
    - `com.lw.commonsdk.sdk.FissionSdk` (classes6): startCreateDial, connectDevice
    - `com.fission.wear.sdk.v2.FissionSdkBleManage` (+ `$u`, `$y`), `…v2.service.BleComService`, `…v2.parse.BigDataParseManage` (parseHardwareInfo, parseFirmwareProtocols), `…v2.utils.RtkDialUtil`, `QuickLZUtils`, `CRC32Checksum` (classes3 / fissionv2)
    - `com.szfission.wear.sdk.util.FissionDialUtil`, `NumberUtil`, `…parse.CMDHelper` (classes7)
- **Helper scripts:** `tools\dex\`. Run them with `python -I -X utf8`:
  - `showmethod.py <dump> <pkg.Class.method>` prints a method's bytecode.
  - `extract_class.py <dump> <out> <Lpkg/Class>` copies one class out of a big dump.
  - `whichclass.py <dump> <line>` tells which method a line of a dump belongs to.
  - `strmeth.py <dump> <regex>` lists the methods whose code matches (e.g. a log string).
  - `dm.py <dump> <method prefix>...` prints methods compactly, without logging noise.
  - `sodis.py <lib.so> [symbol]` lists or disassembles functions in an arm64 library (needs `pip install capstone pyelftools`; run without `-I`).
- **Realtek DFU SDK** (inside OnWear, classes7): `D:\Android\onwear\realsil.txt` (all `com.realsil.sdk`),
  `rtk_n.txt` (protocol 0x12 tasks `n.*`, `m.e`, `BaseDfuTask`, `DeviceInfo`, `k.*`), `rtk_m.txt` (`m.*`, image streams).
  Native libs from `split_config.arm64_v8a.apk`: `libRtkAesJni.so`, `libRtkGraphicsCompress.so`.
- **OnWear's own logs** (with the Realtek SDK trace) were pulled to the session scratchpad from
  `/sdcard/Android/data/com.linwear.top/files/log/`, along with the market face `files/Download/ota.bin`
  (also on the phone as `/sdcard/Android/data/com.corewatch.companion/files/market_4150.bin`).
- `tools\btsnoop_parse.py` parses an Android Bluetooth HCI snoop log, if a capture of OnWear is ever needed.
