# CoreWatch: companion app for the XINJI-C1 / CORE C1 watch

An Android app (Kotlin, Jetpack Compose) that connects to the watch over Bluetooth, reads all of its
health data, writes it to **Health Connect** (the store Google's health apps read from), and has a
**watch face editor** that can install faces on the watch.

This file is the hand-over document: it records everything learned so far, so work can continue in a
new chat. Start a new chat with: *"Read README.md in D:\All App\watch and continue"*.

- Watch: XINJI-C1 / CORE C1 · firmware V0.05 4150 · UI 4150-01
- The maker's app: OnWear Pro (`com.linwear.top`) 1.5.1.35. Its protocol was decoded from its own
  code, pulled from the user's phone (see "Reverse-engineering material").
- Package: `com.corewatch.companion` · project folder `D:\All App\watch`
- GitHub (public): https://github.com/monourhosan/CoreWatch, branch `main`. Build output, APKs and
  `local.properties` are left out by `.gitignore`.

---

## Status (16 Dec 2026)

| Feature | State |
|---|---|
| Connect and bind to the watch | ✅ Works and is verified on the watch. The link stays up. |
| Battery | ✅ Works (`AT+GBS?`) |
| Heart rate, SpO2, blood pressure, steps | ✅ Works and is verified. Step totals match the watch's own day totals. |
| **Sleep with stages** (deep / light / REM / awake, minute by minute) | ✅ Verified 16 Dec: every night's segments add up exactly to the watch's own deep/light/REM totals. History (0x0113, last 7 days) plus last night (0x0117). Shown in the app's Sleep card (hypnogram, stage totals, earlier nights). |
| Today's steps, kcal and distance | ✅ Works (command 0x0102) |
| Write to Health Connect | ✅ Works: HR (one record per hour), BP, SpO2, steps, **sleep sessions with stages**, calories, distance, resting HR (new permission, the user must allow it). **Automatic:** 20 s after each batch from the watch, at app start, and every 15 min. Verified in Health Connect's own data screen. |
| Shown in Google Health (com.fitbit.FitbitMobile) | Heart rate shows on its Heart page. Sleep page still said "No data" right after the first staged write; Google Health reads Health Connect on its own schedule. Check again later. |
| **Face actually shown on the watch** | ❌ Never yet. Every transfer completes (366 KB "Stacked Bold" on 16 Dec 19:45: 180/180 blocks, `FSS:23,100`), but the watch keeps its stock face, also after switching faces on the watch. Size is not the cause. The transfer steps match OnWear's code exactly (`startDial` type 1 → `AT+SUM:20`, 03F0, 2048-byte blocks, nothing after), so the watch must be rejecting the file contents. OnWear's own build `ref_1.bin` (233 KB, made by running OnWear's builder) dropped the link at block 50/114, twice. `AT+FSS:17,x` is music control, not a face result. |
| Watch-face editor (text, font, colour, size, position, background) | ✅ Works |
| 10 ready-made black faces + 2 originals | ✅ Added. Not yet checked on screen, because the phone was locked. |
| Read screen size and chip type (command 0x0101) | ✅ Verified: 240×280, preview 160×187, chip type 0 |
| **Install a face on the watch ("Send to watch")** | ✅ **Transfer works (16 Dec):** all blocks acknowledged, watch reports `AT+FSS:23,100`. Takes about 3.5 minutes. Whether the face *looks* right on the watch still needs the user's eyes (see Next steps). Three bugs were fixed to get here; see "Face upload: what went wrong". |

---

## Screens

| Tab | What it does |
|---|---|
| **Health** | Watch status and battery, live heart rate, tiles for steps, SpO2, blood pressure, sleep, calories and distance ("From the watch, x min ago"), and the Health Connect card: grant access, Sync now, and auto-sync. |
| **Watch face** | The live preview: tap or drag text. A strip of **Ready-made faces**: tap one to load it. The open menu holds templates and saved faces. Each text layer has text with placeholders, font (10 families plus bold and italic), size, letter spacing, colour, alignment and X/Y. There's also shape, background colour and photo, Save, Export PNG and **Send to watch** (shows %). |
| **Device** | MAC address, connect, device info, Bluetooth services, a packet log, and a raw-bytes sender. |

### Placeholders and what stays live on the watch

The watch's custom-face format only redraws these itself: **`{time}` `{time12}` `{hour}` `{min}` `{day}` (weekday) `{date}` (day of month, "16")**.

Everything else is drawn into the background image when the face is sent and then never changes on the watch. That covers labels, symbols, `{hr}`, `{steps}`, `{battery}`, `{kcal}`, `{spo2}`, `{month}`, `{year}`, `{sec}` and `{ampm}`. The app says so when sending. The 10 ready-made faces use only live fields plus decoration.

Ready-made black faces: Neon Pulse, Stacked Bold, Minimal Mono, Gold Classic, Terminal, Split Accent,
Sport, Ocean, Rose, Calendar. They're defined in `face/WatchFace.kt` → `DefaultFaces.blackFaces`, drawn for 240×280.

---

## Building, installing and testing

```powershell
$env:JAVA_HOME="C:\Program Files\Android\openjdk\jdk-21.0.8"; .\gradlew.bat assembleDebug -q --console=plain
```

```powershell
& 'D:\Android\Sdk\platform-tools\adb.exe' install -r app\build\outputs\apk\debug\app-debug.apk
```

- A copy of the latest debug APK is at `CoreWatch-debug.apk`.
- Phone: connected over USB with USB debugging on. Its id is shown by `adb devices`.
- Read the app log, i.e. everything the watch and the app send (`-v raw` gives full hex lines):

```powershell
& 'D:\Android\Sdk\platform-tools\adb.exe' logcat -d -v raw -s CoreWatchBle:I
```

- App files: `adb shell run-as com.corewatch.companion cat files/readings.json` (UTF-8 with BOM) and
  `shared_prefs/corewatch.xml` (holds `bind_key`).

**Debug broadcasts** (debug builds only), so tests can run without touching the phone:

```powershell
& 'D:\Android\Sdk\platform-tools\adb.exe' shell am broadcast -a com.corewatch.DEBUG_WRITE -p com.corewatch.companion --ez face_upload true
```

- `--ez face_upload true` does the same as tapping Send to watch.
- `--ez health_sync true` runs a Health Connect sync.
- `--es char <uuid> --es hex <hex>` (or `--es text <ascii>`) writes raw bytes to a characteristic.

**Important quirk:** after every app restart, reinstall or Bluetooth disconnect, the watch stops advertising until
someone **taps the watch to wake it**. Plan code changes so that one wake covers a whole test
(build → install → ask the user to wake the watch → test without restarting the app).

Before using this app, unbind the watch in OnWear Pro. A watch only talks to one app at a time.

---

**Android gotcha:** Android's regex engine (ICU) is stricter than desktop Java. Always escape `{` and
`}` in `Regex(...)`, e.g. with `Regex.escape`. Also check `adb logcat -d | Select-String Exception`
when a button "does nothing", because crashes inside `runCatching` only show up as a toast.

**The app only connects while it is open on screen.** If the phone is locked after an install, nothing
connects: unlock the phone, open the app, then tap the watch.

---

## Code map (`app/src/main/java/com/corewatch/companion/`)

| File | Purpose |
|---|---|
| `MainActivity.kt` | Permissions, tabs, the debug broadcast receiver |
| `AppViewModel.kt` | App state, watch events, Health Connect sync, the face editor, `sendFaceToWatch()`, upload progress, adopting the watch's screen size |
| `ble/WatchBleClient.kt` | Scan, connect, MTU 247, GATT operation queue, notifications, log. `WatchEvent` (HeartRate, Battery, Readings, Info, Summary, FaceUpload) |
| `ble/WatchProtocol.kt` | `WatchLink` and `WatchProtocol` interfaces, `ScreenInfo` |
| `ble/FissionProtocol.kt` | **The watch protocol:** handshake and bind, sync queue, all decoders, hardware info, face upload |
| `face/WatchFace.kt` | Face model, placeholders, `DefaultFaces` (templates), storage |
| `face/WatchFaceRenderer.kt` | Draws a face, shared by the preview and PNG export |
| `face/DialBuilder.kt` | Turns an editor face into a watch file. It splits live fields from static text and renders glyphs in the element's font and colour. |
| `face/FissionDial.kt` | Classic Fission face file (the format **this watch** uses) |
| `face/RtkDial.kt` | Realtek "album" face file plus QuickLZ block framing (other Fission watches, chip type 2) |
| `data/*` | Readings store (`ReadingRepository`, merge by id), prefs (`AppPrefs`) |
| `health/HealthConnectManager.kt` | Health Connect read/write. HR as one record per clock hour, sleep with stages, resting HR. `deleteOwnSteps` / `deleteOwnHeartRate` (one-time cleanups, flags in `AppPrefs`) |
| `ui/SleepCard.kt` | Sleep card on the Health tab: hypnogram, stage totals, earlier nights (tap to view) |
| `ui/*` | Compose screens |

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

### Big-data requests

A 20-byte request:

`FF FF 42 47 01 00 | cmd (2, BE) | 00 00 | begin (u32 BE) | end (u32 BE) | checksum (2)`

The checksum is computed over the frame with the checksum bytes at 0: sum = sum of the bytes, then the checksum = [~(sum>>8), ~sum].

The reply starts with a 20-byte header: cmd | 0x8000 at [6..8] and the content length at [8..10] (BE). Then come packets of `[2-byte running byte count][data]`; strip the 2 bytes. Values inside the content are little-endian. The watch clock is UTC epoch.

| Cmd | Content |
|---|---|
| 0x0101 hardware info | 148 bytes, see below |
| 0x0102 today | On fw 4150 (400 bytes): time [0:4], steps [4:8], **kcal** [8:12], metres [12:16]. The other fields are unreliable and not used. |
| 0x0180 HR | 76-byte blocks: t0 [0:4], interval minutes [8:10], 60 × 1-byte samples at 16+i (0 and 255 are invalid) |
| 0x0181 steps | 256-byte blocks: t0, interval, count [10:12]. Samples are u32 at 16+4i and hold the **running total since local midnight**. The 00:00 sample still holds the previous day's total, so the app assigns it with day(t-1) and converts totals to per-interval deltas. |
| 0x0182 SpO2 | 136-byte blocks, 1 byte at 16+2i |
| 0x0183 BP | 136-byte blocks: systolic at 16+2i, diastolic at 17+2i |
| 0x0113 sleep history | Records of 224 bytes (byte[4]==0) or 824. Little-endian: record time [0:4], version [4], has-nap [5], nap segment index [6], start [8:12], end [12:16], deep min [16:18], light min [18:20], REM min [20:22], resting HR [22] (0 on this watch), segment count [23], then segments at 24+4i: **stage** [0] (0 awake, 1 light, 2 deep, 3 REM), minutes [2:4]. Segments run back to back from start. From OnWear `BigDataParseManage.parseSleepRecords`; stage map from OnWear `HealthDataWriter.mapSleepTypeToHealthConnect`. |
| 0x0117 current sleep | No time range (like 0x0102). One record in the same layout: the latest night, which may not be in 0x0113 yet. |

The app requests these one at a time (8 s timeout) on connect and every 5 min. It also syncs when asked, at most once per 20 s. The first sync reaches back 7 days, later ones 1 day; sleep always asks for the last 7 days.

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

**Realtek album face** (`RtkDial.kt`, for chip type 2 watches, not this one):
- Layout: "HGWF" 64-byte header, ARGB8565/RGB565 resources with 8-byte headers, a JSON element list (func 43 background, 47 time, 8 week, 2 day), and a CRC-32 (table 0xEDB88320, init 0, no final xor).
- The whole file is wrapped in "PCBL" 32-byte block headers with QuickLZ *stored* (uncompressed) blocks.
- OnWear RLE-compresses the background with a native library; we send it uncompressed (untested).

---

## Next steps

1. **Capture a real OnWear Pro face upload** (Android "Bluetooth HCI snoop log", then `adb bugreport`) on a face that OnWear itself gets to show, and compare its file byte for byte with ours. First confirm that OnWear's own custom face shows on this watch at all.
2. **Google Health sleep:** check later whether it picks up the staged sessions from Health Connect. If it never does, compare with what OnWear writes (title "Nighttime sleep", same stage types).
3. **If digits show as black boxes on a photo background**, the firmware doesn't treat black as transparent. Bake a background crop into each glyph, or advise solid backgrounds.
4. **Check the weekday order:** Sunday-first was assumed. The watch shows the wrong weekday if not; fix `DialBuilder.weekNames()`.
5. Optional:
   - live HR / steps / battery fields via extra table entries (SP_HEARTBEAT 11, SP_STEPS 127, SP_BATTERYLEVEL100 27). Unverified.
   - better reconnect when the watch goes quiet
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
- `tools\btsnoop_parse.py` parses an Android Bluetooth HCI snoop log, if a capture of OnWear is ever needed.
