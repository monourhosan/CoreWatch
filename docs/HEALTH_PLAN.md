# Core Health: the big health plan

Written 25 Dec 2026 for app version 1.5. **Built: phases 0 and 1 (version 1.6) walking and calories (version 1.7), and weight and body (version 1.8), all 25 Dec 2026.** The rest is a plan. When a part is built, mark it here and update `README.md`.

**The idea in one line:** the app already shows many numbers. The next step is to say what changed, how sure it is, and what to do about it.

**What was built first:** phase 0 and phase 1. They needed no new permission, work with data that is already on the phone, and give something new every morning. Then **outdoor walking** was put first, with the calories burned through the day. **Next:** phase 2, and from phase 3 what serves walking: 3.4, 3.3, 3.1.

Contents: [1 What the watch can tell](#1-what-this-watch-can-tell-worn-day-and-night) · [2 What other apps do](#2-what-the-best-apps-do-and-what-to-take) ·
[3 The new look](#3-how-it-should-look) · [4 The phases](#4-the-phases) · [5 Data and code](#5-data-storage-and-code) · [6 What was tested](#6-what-was-tested-for-this-plan) ·
[7 Left out](#7-left-out-and-why) · [8 Sources](#8-sources)

---

## 1. What this watch can tell, worn day and night

| What the watch gives | How often | What can be learned from it |
|---|---|---|
| Heart rate | every 10 min, day and night; every minute in a workout | Resting and night heart rate, early signs of illness, recovery, training load, fitness, daily rhythm |
| Steps | per 10 min | Movement, time sitting still, how hard the heart works for each step |
| Sleep | start, end, naps, awake/light/deep/REM to the minute | Length, regularity, body clock, sleep debt. Stages only roughly: this watch reports too much deep and too little REM |
| Blood oxygen | every 10 min, day and night; quite a few samples are empty | A person's usual level and nights that are clearly lower |
| Blood pressure | every 10 min, day and night; quite a few samples are empty | Only a rough direction. The watch has no cuff and is never calibrated |
| Workouts | when recorded | Zones, load, heart-rate recovery, fitness tests |
| "No pulse found" | every 10 min | When the watch was not worn, so how far a result can be trusted |

**Not possible with this watch:** ECG, irregular heartbeat, HRV, skin temperature, breathing rate, body composition, GPS, a live heart rate, or starting a
measurement from the phone. HRV, GPS and a camera or microphone can come from the **phone** (phase 5).

---

## 2. What the best apps do, and what to take

| App | What is new or good there | What we take |
|---|---|---|
| [Apple Health](https://www.apple.com/newsroom/2026/09/apple-advances-health-and-fitness-capabilities-using-apple-intelligence/) (Sept 2026) | A page of short headlines that changes through the day; readiness in four plain words with its reasons; a long-term page | Headlines (1.3), plain words (1.4), long view (3.6) |
| [Google Health](https://support.google.com/googlehealth/answer/17068213?hl=en) (took over from the Fitbit app in May 2026) | Four tabs; a **weekly** heart target that adapts, not a daily one | Weekly target (3.1) |
| [Oura](https://support.ouraring.com/hc/en-us/articles/35593651188115-Symptom-Radar) | Symptom Radar: no, minor or major signs in the morning, plus a Rest Mode. [Body clock](https://support.ouraring.com/hc/en-us/articles/14594974129555) as a 24-hour dial | Body signs and rest mode (1.1, 1.2), day dial (2.1) |
| [Ultrahuman](https://www.ultrahuman.com/science/explainers/circadian-alignment/) and [RISE](https://risescience.com/insights/second-law-of-sleep-circadian-rhythm) | When to get light, stop coffee and wind down; the day's peaks and dips ahead of time | Day windows and energy forecast (2.2, 2.3) |
| [WHOOP](https://www.whoop.com/us/en/thelocker/healthspan/) | A "body age" from nine habits, and its pace over 30 days | The habits and their direction (3.6), **not** the age |
| [Garmin](https://www.dcrainmaker.com/2025/09/lifestyle-logging-journaling-health-status-vs-whoop-everything.html) | Logs habits and reports after about 4 weeks what they did | Real experiments (4.1), which are stronger than comparing |
| [Samsung](https://news.samsung.com/global/new-features-on-one-ui-8-watch-help-users-build-healthier-habits) | Bedtime advice from body clock and sleep pressure; a 12-minute running test | Bedtime from the body clock (2.2), fitness tests (3.3, 3.4) |

Two things to do more of than they do:

1. **It says how sure it is.** Every new result shows how many nights it rests on, and stays hidden until that is enough.
2. **It tests, it doesn't guess.** "Does late coffee hurt *my* sleep?" gets a fair experiment with an honest answer, also when the answer is "can't tell".

---

## 3. How it should look

The look of version 1.5 stays: white cards, one colour for each kind of data, big number with a small unit. What changes is the order and the amount.

**The Today tab, from top to bottom**

1. **One sentence and one word.** "Easy day. Your heart beat 5 faster than usual two nights in a row." The three dials move under it.
2. **Up to three headlines.** What changed, not what is normal. Each opens its page.
3. **The day dial.** 24 hours in a circle: sleep, now, last coffee, energy dip and peak, wind-down.
4. **Quick log** (as today).
5. **Steps and energy** (as today, energy with a dotted line until bedtime).
6. **The lists**, shorter: only pages used in the last 30 days, the others behind "All tools" (`ToolsPage` already knows how to hide rows).

**Rules for every new page**

- One main number or word per card. Tap for the reasons.
- "Learning: 9 of 14 nights" with a bar instead of an empty page or a weak number.
- Every estimate shows its range or how many nights it is based on.
- Red only for something worth acting on. "Lower than usual" alone is grey or amber, never red.
- Words for the user, not for scientists: "Night heart rate", not "nocturnal RHR".
- No diagnosis. The sentence `NotMedical()` in `BodyPages.kt` goes on all pages of phases 1 to 5.
- At most **one** health notice a day, in the morning. Never at night.
- Colour never carries the meaning alone; text goes through `ink()`; pages checked in light and dark.

---

## 4. The phases

Size: **S** = one calculation or page, **M** = a calculation, a page and a setting, **L** = several of those or a new permission.
"Waits for" is how much worn time is needed before the feature may speak. Up to 120 days of readings are already on the phone, so most features can start at once.

| Phase | Theme | Size | Waits for |
|---|---|---|---|
| 0 | A firm base: check the data, fix weak spots. **Built** | S | nothing |
| 1 | A useful morning: body signs, regular sleep, headlines. **Built** | M | 7 to 14 nights |
| 2 | Your day: body clock, coffee and light times, energy forecast | L | 3 nights (dial), 14 to 28 days (heart rhythm) |
| 3 | A fitter heart: weekly target, tests, long view | L | 14 days |
| 4 | What works for me: experiments, unexplained moments | M | 4 weeks each |
| 5 | The phone's sensors and other devices: HRV by camera, cuff, Health Connect | L | 7 mornings |
| 6 | Lab: things that may not work | open | open |

### Phase 0. A firm base (built, version 1.6)

**0.1 Find out how often blood oxygen and pressure are measured.** Neither README nor code says it. The interval is in bytes [8:10] of each 0x0182 and 0x0183 block.
Log it in `FissionProtocol`, connect the phone, read the log, write the answer in `README.md`. Everything about nights with low oxygen waits for this.
**Answer (25 Dec 2026): every 10 minutes for both.** So a usual level of oxygen for each night is possible. The app also shows the pace on the Vitals page.

**0.2 Worn time.** New `insights/Wear.kt`: share of the day with a heart rate, from gaps longer than 15 minutes between samples. Stored per day. All scores of a day or night with less than
60 % are left out of baselines. Shown as "Worn 22 h" on the day page. Tip in the evening when the battery won't last the night: "Charge now for 30 minutes".

**0.3 A better "usual".** New `insights/Baseline.kt`: the median of the last 28 nights, and the spread as 1.4826 × the median distance from it. Nights marked ill, nights not worn and the nights under
test are left out. Today `Scores.vitals` uses the average ± 2 standard deviations, so a week of flu becomes "usual". Used by vitals, readiness, body signs and headlines.
A person's own resting rate is steady over time, which makes this fair ([Quer 2020](https://doi.org/10.1371/journal.pone.0227709)); after seven nights a median is already close to the
three-month one for over 80 % of people ([Alavi 2022](https://doi.org/10.1038/s41591-021-01593-2)).

**0.4 Correct what the research no longer supports.**

| Where | Now | Change |
|---|---|---|
| `Scores.training` | More than 1.5 × the usual week "goes together with more injuries" | Drop the injury claim: there is no good evidence for that ratio ([Impellizzeri 2020](https://doi.org/10.1123/ijspp.2019-0864)). Say "much more than you are used to" |
| `Scores.habits`, steps | "grows quickly up to about 8,000" | About 5,000 to 7,000 is where the curve flattens; 7,000 instead of 2,000 steps went with 47 % lower risk of death ([Lancet Public Health 2025](https://doi.org/10.1016/S2468-2667%2825%2900164-1)) |
| `Scores.habits`, "Even nights" | Judges the *length* of nights | Judge the *times*, with the regularity index (1.5) |
| `Journal.effects` | Speaks after 4 days with and without | At least 10 each, and corrected for looking at many habits. With 4 days, 4 to 5 of 40 comparisons look real by pure chance (section 6) |
| Blood pressure in `habits` and `vitals` | Counts like the other values | Take it out of `habits`. Leave it in `vitals` with "not calibrated" until a cuff was used (5.2) |
| `WorkoutDetail.recovery` | Looks for a sample 1 to 3 min after the end | Outside a workout there is one sample in 10 minutes, so it is mostly empty. Replace with the test in 3.3 |

*Done when:* all present tests pass with the new "usual", the texts are changed, 0.1 is answered in the README. **Done.**
Also corrected: low values within a few minutes in a workout counted as the resting heart rate. Three samples now have to span at least 15 minutes. (Those values were steps a minute, stored as heart rate by mistake. Corrected in 1.7, see README.)

### Phase 1. A useful morning (built, version 1.6)

*Different from the text below:* `REST` has an entry on the first day (1) and on the day it is over (0), not one a day. The day dial of section 3 belongs to phase 2 and is not on the front page yet.
"Heart rate per step" is not a headline yet, it comes with 3.2. A day counts for the regularity index only when 60 % of it is known by day *and* night: with the watch worn only in bed everybody would look perfectly regular.

**1.1 Body signs** — *is my body fighting something?*

- **What you see:** every morning "No signs", "Minor signs" or "Major signs", with the reasons: "Night heart rate 66, usual 60, second night". Under it a 14-night chart with the usual range.
- **How it works** (`insights/BodySigns.kt`, plain Kotlin):
  - night heart rate = average of all samples in the sleep; usual = `Baseline`
  - **Minor:** two nights in a row at least 4 beats above usual. This is the published rule of NightSignal.
  - **Major:** two nights in a row above usual by 4 beats or twice the person's own spread, whichever is more, **and** a third night like that or a second sign (blood oxygen clearly lower,
    sleep 90 minutes longer or shorter than usual, less than half the usual steps).
  - Known causes are named, not hidden: hard training the day before, "Alcohol", "Late meal" or "Slept somewhere else" in the journal, second half of the cycle.
  - One missing night is filled with the mean of its neighbours, as in the study. More than one: "Not enough nights".
- **Evidence:** in 2020, 63 % of COVID-19 cases showed a changed heart rate before the first symptom ([Mishra 2020](https://doi.org/10.1038/s41551-020-00640-6)). In a study with live alerts 80 % of infected
  people got one, at the median 3 days before symptoms ([Alavi 2022](https://doi.org/10.1038/s41591-021-01593-2)). Stress, alcohol and travel set it off too.
- **Limits, to be shown on the page:** most alerts are not an illness. After surgery only 28 % of such alerts were a real problem ([2024 pilot](https://doi.org/10.1097/SLA.0000000000006263)). No signs doesn't mean healthy.
- **Setting:** in the morning notice, on for "Major", off for "Minor".

**1.2 Rest mode.** One tap when ill, or offered with major signs. Step goal, move reminders, challenges and training plans pause; streaks are kept; the days are left out of "usual".
After the second normal night the app asks whether to end it. New `LogKind.REST` (one entry a day). Marked days also teach whether the body signs were right: "3 of 4 times you marked yourself ill, signs came first".

**1.3 Headlines** (`insights/Headlines.kt`). Many small rules each offer a sentence with a weight = how unusual × how sure × how new. The best three are shown; the same one not again for 3 days. Examples:
"Your resting heart rate is the lowest in 60 days", "Four nights within 25 minutes of each other", "You walk 12 % less on Fridays", "Heart rate per step has fallen for 3 months". Good news counts as much as bad.
`Coach.focus` keeps the advice, headlines take over the facts, so the front page doesn't grow.

**1.4 Readiness in four words.** Rest, Easy, Steady, Push. The number stays on the page behind it. New: what pulled it up or down most, "based on 12 nights", and rest when there are major signs.
It uses `Baseline` instead of the 14-day average.

**1.5 Sleep regularity index** (`sleep/SleepRegularity.kt`). For every minute: was the state (asleep or awake) the same 24 hours later? Index = 200 × share − 100, over 14 days (at least 7), naps included, unworn time left out.
100 = the same every day, 0 = random ([Phillips 2017](https://doi.org/10.1038/s41598-017-03171-4)).

- In 60,977 people it predicted the risk of death better than sleep length; the middle half lay between 74 and 86 ([Windred 2024](https://doi.org/10.1093/sleep/zsad253)). So: 86 and up "very regular", 74 to 86 "like most people", below "irregular".
- Replaces the SD of bed and wake times in `SleepAnalysis` (same weight, 15). Shown as a picture of 14 nights under each other, because the eye sees it at once.
- Next to it "weekend shift": the middle of sleep on free days minus workdays. The user picks the free days, because weekends differ by country.

**1.6 The shape of the night.** On the sleep report: heart rate through the night, when it was lowest, and the first 3 hours against the rest. A late low point is typical after a late meal, late exercise or alcohol.
Alcohol lowers recovery in the first 3 hours of sleep, more with each drink ([Pietilä 2018](https://doi.org/10.2196/mental.9519)). At one sample in 10 minutes the lowest point is only right to about 30 minutes, so say "in the second half of the night", not "4:10".

*Done when:* a made-up flu (six beats more for three nights) gives signs on the second night, a hard workout alone gives none, 60 days of the user's own data give no more than two episodes that they can't explain. **Done, except the last one:** there are only about three weeks of readings so far. Look again in February 2027.

### Walking and calories (built, version 1.7)

Not in the first plan. It takes over the idea of the walking cost (3.2) in a form that works with this watch, and the workout data of phase 6.

**Walking** (`insights/Walks.kt`). The watch gives steps, metres and heart rate for every minute of a recorded walk; unrecorded walks are found in the 10-minute steps (at least 60 steps a minute for 10 minutes).

- **How fast:** 100 steps a minute is brisk for adults, about 130 is vigorous at 21 to 40 years ([Tudor-Locke 2019](https://doi.org/10.1186/s12966-019-0769-6)); from 40 on a little less ([2021](https://doi.org/10.1186/s12966-021-01096-w), [2023](https://doi.org/10.1186/s12966-023-01543-w)).
- **Heart rate at the same pace:** the average of the minutes near the usual steps a minute, after the first 10. Compared with the median of the walks before; 6 beats or more is worth a sentence. A trend compares the last two weeks with one to three months ago.
  An index of heart rate and speed is no measure of energy use, and only large changes count ([Graham 2005](https://doi.org/10.1016/j.apmr.2005.04.022)), so the app shows beats and no made-up score.
- **Advice in this order:** 150 brisk minutes a week, spread over more days, then speed. Fast and easy minutes in turn raised fitness and leg strength in people around 63 more than steady walking ([Nemoto 2007](https://doi.org/10.4065/82.7.803)). In 33,560 people with up to 8,000 steps a day, those who took them in walks of 10 minutes or more had less heart disease and lived longer ([2025](https://doi.org/10.7326/ANNALS-25-01547)); that study only observed, so it is no proof.

**Calories through the day** (`insights/Burn.kt`), for every minute:

```
asleep   resting burn          awake   1.4 × resting burn (light leisure, FAO/WHO/UNU 2004)
walking  watts per kg = 1.44 + 1.94·S^0.43 + 0.24·S^4      S = speed in m/s = steps a minute × step length ÷ 60
other sport   from the heart-rate reserve
```

The walking formula is [Looney 2019](https://doi.org/10.1249/MSS.0000000000001779), checked in [a second study](https://doi.org/10.1249/MSS.0000000000002002). The step length comes from the watch's own metres and steps.
The rest of the day is expected to be like the last two weeks. **Limits:** no hills, wind or load; calories from any watch are far less exact than heart rate ([review](https://doi.org/10.1136/bjsports-2018-099643)). Shown as an estimate with 10 to 20 %.

*Still open:* the trend needs more than a month of readings. The step length is only as good as the watch's distance; walking a measured distance once would settle it (goes well with 3.4).

### Weight and body (built, version 1.8)

Not in the first plan either: Bluetooth scales, and the features of their app. Protocol and files: `README.md`.

**Body fat, best source first.** Typed in; from resistance: fat-free kg = -10.68 + 0.65·cm²/ohm + 0.26·kg + 0.02·ohm (men), -9.53 + 0.69·cm²/ohm + 0.17·kg + 0.02·ohm (women), [Sun 2003](https://doi.org/10.1093/ajcn/77.2.331); from a tape around neck and belly (US Navy, Hodgdon and Beckett 1984);
from size: 1.20·BMI + 0.23·age - 10.8 for men - 5.4, ± 4 points, [Deurenberg 1991](https://doi.org/10.1079/bjn19910073). No equation was ever made for scales that measure from foot to foot ([review 2024](https://doi.org/10.1186/s12967-024-05272-x)), so even a real resistance gives a rough value.
**Muscle:** [Lee 2000](https://doi.org/10.1093/ajcn/72.3.796), or with resistance [Janssen 2000](https://doi.org/10.1152/jappl.2000.89.2.465). **Healthy fat:** [Gallagher 2000](https://doi.org/10.1093/ajcn/72.3.694). **Water, protein, minerals:** 73, 20 and 7 % of what isn't fat.

**A resistance that never changes is made up.** The same value on two days, or a multiple of 50 ohm, is left out, with an explanation on the page.
**Belly fat:** waist divided by height, healthy up to 0.5, tells more than BMI ([Ashwell 2012](https://doi.org/10.1111/j.1467-789X.2011.00952.x)). It replaces the "visceral fat level" of scale apps.
**Fasting** is a clock, not advice: in a year with 139 people, eating from 8 to 16 o'clock while counting calories took off no more weight than counting alone ([Liu 2022](https://doi.org/10.1056/NEJMoa2114833)). Warnings for diabetes medicine, pregnancy, eating disorders, low weight and under 18.

*Still open:* weight and calories together (does the weight follow what was eaten and burned?), and a usual range for the weight like the other body values have.

### Phase 2. Your day

**2.1 The day dial.** 24 hours in a circle, on Today and as a page. Based on the **middle of sleep** (median of 14 days), so it works after three nights.

**2.2 Windows on the dial** (`insights/DayWindows.kt`)

| Window | Rule | Why |
|---|---|---|
| Daylight | first 2 hours after the usual waking time | Morning light holds the clock in place, evening light moves it later |
| Last coffee | planned sleep minus 8.8 h | A cup (107 mg) needs that long to stop costing sleep; a strong pre-workout drink (217 mg) 13.2 h ([Gardiner 2023](https://doi.org/10.1016/j.smrv.2023.101764)) |
| Wind down | the hour before planned sleep | Same as the bedtime reminder |
| Sleep | from `Scores.sleepPlan`, moved towards the usual middle of sleep | A regular time is worth more than one long night (1.5) |

One optional reminder: "Last coffee" (off by default), through `NudgeRules` like water. It also buzzes the watch.

**2.3 Energy with a forecast.** `Energy.curve` starts every day at 50 and falls in a straight line. New: the two-process model of sleep ([Borbély 2016](https://doi.org/10.1111/jsr.12371)): sleep pressure
rises while awake and falls in sleep, a daily rhythm lies on top. The start comes from the last 7 days instead of 50. Slow start in the first hour or so after waking, dip in the afternoon, second peak in the evening.
Effort still costs energy. The line continues dotted until bedtime: "Dip around 3 PM, second wind around 7 PM". The page asks "How do you feel now?" (1 to 5) now and then, and shows after 20 answers whether the
forecast fits. If it doesn't, it says so.

**2.4 Your heart's own rhythm** (`insights/HeartClock.kt`). *The most interesting part, and the least certain.* Your heart rate has a daily rhythm of its own, apart from movement. From [Bowman 2021](https://doi.org/10.1016/j.crmeth.2021.100058), awake samples only:

```
heart rate = a − b·cos(2π/24·(t − c)) + d·(steps per minute) + noise that fades within about an hour
a  usual level      b  size of the daily swing (1 to 6 beats)      c  time of the daily low      d  extra beats for each step per minute
```

- Fit: least squares with correlated noise (four numbers and one for the noise), last 28 days, once a day in the background. No library needed. Python reference: `tools/research/bodyclock_sim.py`.
- **Shown only when** there are 14 worn days and the time of the low is known to within an hour. Otherwise "Learning". The simulation in section 6 is the reason for these limits.
- **What you see:** "Your heart's daily low is around 4:20, 40 minutes after the middle of your sleep", and how that distance moves over weeks. After travel or a run of late nights the two drift apart and come back together.
- **What it is not:** the melatonin clock. The study found the two to differ, also in healthy people, so advice in 2.2 rests on sleep times and not on this.
- **It gives two more things for free:** *d* is a fitness number (3.2), and "heart rate that steps and time of day can't explain" finds unusual moments (4.2).
- **First step before any page:** run the fit on the real readings and look at whether it is steady. If not, 2.4 and 4.2 stop here, and 2.1 to 2.3 go on without them.

**2.5 Travel.** When the phone changes time zone by 3 hours or more: a card for the next days with light and sleep times, and how far the middle of sleep has moved. No body signs from sleep length in those days.

### Phase 3. A fitter heart

**3.1 Weekly heart target.** Active minutes for the week (vigorous counts double, as now), Monday to Sunday or the last 7 days. Starts at the user's own median of 4 weeks plus 5 to 10 %, until 150 is reached; then keeps 150 to 300.
Lower in rest mode and after low readiness. Replaces the daily pressure. A personal weekly score of this kind went with 17 % (men) and 23 % (women) lower risk of death from heart disease ([PAI, 2017](https://doi.org/10.1016/j.amjmed.2016.09.031)).

**3.2 Heart rate per step.** Average heart rate of the day ÷ steps, as a 30-day line and a yearly one. It goes with heart disease and fitness more closely than steps or heart rate alone
([2025, JAHA](https://doi.org/10.1161/JAHA.124.036801)), and long windows are steadier ([11 million days of data](https://doi.org/10.1038/s41467-026-78529-2)). With 2.4 also "walking cost": extra beats at 100 steps a minute. (Heart rate at the usual walking pace is built, see above.)
New `Metric` entries, so trends, report and calendar get them without extra work.

**3.3 Heart-rate recovery test.** Guided: walk or run briskly for 3 minutes, then stand still for 3. The app keeps the workout running so that the watch goes on measuring every minute, then ends it with `AT+ESS`.
Shows the drop after 1 and 2 minutes and the trend. A faster drop is better; in clinics 12 beats or less in the first minute counts as low ([Cole 1999](https://doi.org/10.1056/NEJM199910283411804)), but that was a treadmill
test to the limit, so the app shows only the user's own trend. Same place, same pace, once a week.

**3.4 One-mile walk test.** Walk 1.609 km as fast as you can on a measured path (four laps of a 400 m track plus 9 m), tap at the end. The time, the heart rate of the last quarter, age, sex and weight give VO₂max:

```
litres per minute = 6.9652 + 0.0091·pounds − 0.0257·age + 0.5955·(1 if male) − 0.2240·minutes − 0.0115·heart rate        then ×1000 ÷ kg
```

From 343 people of 30 to 69 years, r = 0.93 (Kline 1987, [PubMed 3600239](https://pubmed.ncbi.nlm.nih.gov/3600239/)). Outside those ages the page says so. A measured value replaces the estimate in `Scores.fitness` for 3 months.
Later, the phone's GPS can measure the distance (needs the location permission, asked only on this page).

**3.5 Stand up.** The longest time without steps while awake, and how many breaks, from the 10-minute steps. The "time to move" reminder exists; this shows whether it helps.

**3.6 The long view.** One page for years, not days: sleep length, sleep regularity, steps, active minutes, vigorous minutes, resting heart rate, heart rate per step, fitness, strength days. For each: where you are, where the studies see
the benefit, and an arrow (last 30 days against the last 180). **No "body age" from this:** the formulas of other makers are secret, and a sum of our own would only look exact. Builds on `Scores.habits`.

### Phase 4. What works for me

**4.1 Experiments.** A fair test on oneself says more than comparing days that were different anyway.

- **What you see:** pick a question ("Coffee only before 2 PM", "Dinner 3 hours before bed", "No phone in bed", "10 minutes of slow breathing", "Morning walk") and what to measure (night heart rate, time asleep, time awake, how rested I feel).
  The app draws by lot which nights are "on" and which "off", in pairs, reminds in the afternoon, and asks in the morning whether it was done.
- **How it decides** (`insights/Experiment.kt`): a permutation test, on against off. Nothing is shown before the end, because looking early finds effects that aren't there.
  Answers: "Clear: 4 beats lower", "No clear difference", or "Too few nights to tell".
- **How long:** 4 weeks. That is enough for a big effect only (section 6). The page says before the start what it can and can't find.
- **Never as an experiment:** medicines, alcohol "on" nights, sleeping less, fasting. Alcohol is offered only as "without".
- Needs `LogKind.EXPERIMENT`, one page, one entry in the Track list. `Journal.effects` stays for everyday habits, with the stricter rule of 0.4, and gets a button "Test this".

**4.2 Moments.** At least 30 minutes in which the heart beat clearly faster than steps and time of day explain (2.4), outside workouts. In the evening one card: "3:10 to 3:50 PM, 18 beats above usual while sitting. What was it?"
Coffee, meal, stress, excitement, heat, unwell, don't know. At most one a day. After a month: "Your fast moments are mostly after coffee". Gives the stress page something it can't have now: a cause.
Works without 2.4 too, with the simpler rule from `stressSeries`.

### Phase 5. The phone's sensors and other devices

**5.1 Morning check with the camera: real HRV.** The watch can't measure HRV, the phone can. Finger on camera and flash, sitting still for 60 to 120 seconds, straight after waking.

- The brightness of the picture gives the time of each beat; RMSSD comes from the distances between them. Camera2, 30 or 60 pictures a second, beat times refined between pictures, bad beats thrown out; more than 10 % bad means "Try again".
- Against an ECG at rest a phone app was nearly perfect (error 6 %, 29 people; [Plews 2017](https://doi.org/10.1123/ijspp.2016-0668)). It fails with movement. Our own code must first prove itself: two measurements in a row on 10 mornings, and the pulse
  against the watch's hand measurement.
- Shown as a 7-day average against the usual range, never as a single good or bad value. Joins readiness as an extra part when there are 7 mornings.
- Needs the camera permission, asked on this page only. No picture is stored.

**5.2 Blood pressure with a cuff.** Enter readings from an upper-arm cuff; when the watch has one within 30 minutes, the app shows the difference and how much it varies. If the watch is off by more than 5 on average or
jumps by more than 8 (the limits used for testing cuffs), its numbers are greyed out. Morning and evening for 7 days gives a page for the doctor. Watches without a cuff are not advised for medical decisions
([2026 review](https://doi.org/10.1093/eurjpc/zwag058)) and get worse the further they are from the calibration point ([2026](https://doi.org/10.1177/20552076261415923)).

**5.3 Health Connect in both directions.** Write water, food and cuff readings (weight and body fat: built in 1.8) (still open in the README). Read, only if the user allows it: weight from a scale, blood pressure from a cuff, HRV, workouts with GPS from other apps.
The source stands next to every value, own records are never read back, one source per kind.

**5.4 Report for the doctor.** Two pages PDF: usual values with ranges, 30-day charts of resting heart rate, sleep and cuff pressure, medicines, episodes with body signs. Extends `report/Report.kt`.

### Phase 6. Lab

Each starts with a short trial and ends there if it fails.

| Idea | The question to answer first |
|---|---|
| **Smart wake:** buzz in light sleep in the last 30 minutes | How old is the sleep stage when it arrives? The watch reports a night while it is still going on (0x0117), but only a test night shows how fresh that is. More than 10 minutes old: drop it |
| **Undecoded workout data:** 20 pairs of time and value in 0x0115. (0x0184 and the speeds are decoded since 1.7) | Do they say anything the minutes don't? |
| **High heart rate alert on the watch itself** (0x020B) | Does the watch accept the setting? It would work without the phone |
| **Cycle from heart rate** | Resting rate is lowest around day 5 and highest around day 26 ([2024](https://doi.org/10.1038/s41746-024-01394-0)), but only by about 3 beats. Only to support dates that were entered, never for contraception |
| **Rhythm strength** | The difference between the most active 10 hours and the quietest 5 goes with mood in 91,105 people ([Lyall 2018](https://doi.org/10.1016/S2215-0366%2818%2930139-1)). Does it add anything to regularity? |
| **Snoring with the phone's microphone** | Battery, privacy and a phone by the bed every night. Tests that listen to breathing found about 90 % of people with sleep apnoea ([2025](https://doi.org/10.1016/j.chest.2025.04.006)), but that is work for a tested medical product, not this app |

---

## 5. Data, storage and code

**New fields in `DayFacts`**, all with a default, so old stored days still load (`ignoreUnknownKeys`): `night: Double?` (unrounded; `nightHr` is a whole number and too coarse for a limit of 4), `nightFirst3h`, `nightLowPart`, `awakeMin`, `worn`, `sri`, `signs` (0 to 2), also `bedMin` and `wakeMin` (minutes after 18:00 of the evening before), `nightWorn` and `ill`, `burn`, `walkMin`, `briskMin`, `walkHr`,
and later `stillMax`, `walkCost`. The last 120 days are filled in from the readings the first time.

**New `LogKind`s:** `REST`, `EXPERIMENT`, `CUFF`, `HRV`, `FEELING`, `TEST` (walk and recovery test), `MOMENT`. Names are stored in the database: never rename.

**New files:** built: `insights/` `Baseline`, `Wear`, `Stats`, `BodySigns`, `Headlines`, `Walks`, `Burn`; `ble/ExerciseDetail`; `sleep/` `SleepRegularity`, `NightShape`; `ui/` `SignsPages`, `WalkPages`. To come: `insights/` `DayWindows`, `HeartClock`, `Experiment`; `ui/` `DayDialPage`, `ExperimentPage`, `LongViewPage`; later `phone/CameraPulse`.
All calculations are plain Kotlin without Android, tested on the PC like the rest of `insights/`.

**Where it plugs in:** `InsightsBuilder.build` (new results), `Tool` and `when (page)` in `TodayScreen.kt` (new pages), `Front` (new order), `Metric` (new trends), `ReminderRules.nightToShow` and `NudgeRules` (notices), `Kit.kt` (`DayDial`, `NightsPicture`, `Learning`).

**Speed:** `HeartClock` handles about 2,700 samples once a day and only in the background; everything else is a few thousand additions. Check that the cold start stays at 0.7 to 0.8 s in the release build.

**Privacy:** everything stays on the phone. No account, no server. The project on GitHub is public, so no real readings in tests, screenshots or this file.

**Must not change:** `applicationId`, `MainActivity`, `island.IslandService`.

---

## 6. What was tested for this plan

Simulations with made-up data in the rhythm of this watch (one sample in 10 minutes). Scripts: `tools/research/`. **They are kinder than real life**, so each feature is checked on real readings before it gets a page.
The phone was not connected while this was written, so nothing here was tried on real readings yet.

**Heart rhythm (2.4): how far off is the time of the daily low?** Swing of 4 beats.

| Days of data | Little noise (7 beats) | More noise (10 beats) | Much noise (19 beats) |
|---|---|---|---|
| 2 | 1.5 h | 2.0 h | 3.4 h |
| 7 | 0.8 h | 1.0 h | 2.3 h |
| 14 | 0.6 h | 0.8 h | 1.4 h |
| 28 | 0.4 h | 0.6 h | 1.2 h |

Two days, as in the paper with a sample every 5 minutes, are not enough here; 14 to 28 are. If it only speaks when it knows the time to within an hour, it is right to within 2 hours in 9 of 10 cases or more, also with much noise
(from 14 days, swing of 4). The walking cost comes out to within 1 to 3 %.

**Body signs (1.1): false alarms against real ones.** Three nights of raised heart rate.

| Night-to-night spread | False episodes a year, minor / major limit | +6 beats found, minor / major | +10 beats found, minor / major |
|---|---|---|---|
| 1.5 beats | 0 / 0 | 90 % / 89 % | 100 % / 100 % |
| 2.5 beats | 2 to 4 / 1 to 2 | 75 % / 58 % | 99 % / 97 % |
| 3.5 beats | 8 to 11 / 2 to 3 | 67 % / 36 % | 95 % / 78 % |
| 4.5 beats | 14 to 16 / 2 to 3 | 62 % / 22 % | 88 % / 54 % |

So the published limit alone would annoy people whose nights vary a lot. That is why there are two levels, and why only "Major" sends a notice. (The table tests only the heart-rate limit of "Major", not its second condition.)

**Experiments (4.1): how often is a real effect found?**

| Size of the effect (in day-to-day spreads) | 7 + 7 nights | 14 + 14 | 28 + 28 |
|---|---|---|---|
| Big (1.2) | 56 % | 89 % | 99 % |
| Clear (0.8) | 28 % | 51 % | 84 % |
| Medium (0.5) | 14 % | 21 % | 48 % |
| None | 5 % | 6 % | 5 % |

**Testing after building:** unit tests for each rule (including missing nights, summer time, naps, a night over midnight, fewer nights than needed), the user's own history on the phone (does each sign in the past have a reason?), pages in light and dark.
Never `connectedAndroidTest` on the user's phone.

---

## 7. Left out, and why

| Not planned | Reason |
|---|---|
| Irregular heartbeat, ECG, "AFib" | The watch gives no single beats |
| Finding sleep apnoea, high blood pressure or any illness | Needs a tested medical device |
| Blood sugar from the wrist | No sensor. Readings from a meter can be entered already |
| Body age | Would look exact and isn't (3.6) |
| Exact sleep stages | Watches tell them only roughly ([2024](https://doi.org/10.2196/52192)), this one reports too much deep sleep |
| Fall detection, SOS | No motion data from the watch; a false sense of safety |
| Friends, rankings, an AI coach on a server | Needs an account and sends health data away |

---

## 8. Sources

Papers were found and read through PubMed; most as abstracts, Bowman 2021, Phillips 2017 and parts of Alavi 2022 in full.

- **Illness:** [Mishra 2020](https://doi.org/10.1038/s41551-020-00640-6) · [Alavi 2022](https://doi.org/10.1038/s41591-021-01593-2) · [Surgery pilot](https://doi.org/10.1097/SLA.0000000000006263) · [Quer 2020](https://doi.org/10.1371/journal.pone.0227709)
- **Sleep and body clock:** [Phillips 2017](https://doi.org/10.1038/s41598-017-03171-4) · [Windred 2024](https://doi.org/10.1093/sleep/zsad253) · [Bowman 2021](https://doi.org/10.1016/j.crmeth.2021.100058) · [follow-up](https://doi.org/10.3389/fdgth.2021.727504) ·
  [Borbély 2016](https://doi.org/10.1111/jsr.12371) · [Gardiner 2023](https://doi.org/10.1016/j.smrv.2023.101764) · [Pietilä 2018](https://doi.org/10.2196/mental.9519) · [Lyall 2018](https://doi.org/10.1016/S2215-0366%2818%2930139-1) ·
  [Roenneberg 2012, weekend shift](https://doi.org/10.1016/j.cub.2012.03.038) · [sleep stages of wearables](https://doi.org/10.2196/52192)
- **Heart and fitness:** [heart rate per step](https://doi.org/10.1161/JAHA.124.036801) · [11 million days](https://doi.org/10.1038/s41467-026-78529-2) · [PAI](https://doi.org/10.1016/j.amjmed.2016.09.031) ·
  [steps 2025](https://doi.org/10.1016/S2468-2667%2825%2900164-1) · [Cole 1999](https://doi.org/10.1056/NEJM199910283411804) · [Kline 1987](https://pubmed.ncbi.nlm.nih.gov/3600239/) · [Impellizzeri 2020](https://doi.org/10.1123/ijspp.2019-0864)
- **Walking and calories:** [Tudor-Locke 2019](https://doi.org/10.1186/s12966-019-0769-6), [2021](https://doi.org/10.1186/s12966-021-01096-w), [2023](https://doi.org/10.1186/s12966-023-01543-w) · [Looney 2019](https://doi.org/10.1249/MSS.0000000000001779) · [Nemoto 2007](https://doi.org/10.4065/82.7.803) ·
  [brisk pace](https://doi.org/10.1016/j.pcad.2023.09.003) · [longer walks 2025](https://doi.org/10.7326/ANNALS-25-01547) · [FAO/WHO/UNU 2004, chapter 5](https://www.fao.org/4/y5686e/y5686e07.htm)
- **Phone and cuff:** [Plews 2017](https://doi.org/10.1123/ijspp.2016-0668) · [camera pulse 2026](https://doi.org/10.1088/2057-1976/aed230) · [cuffless review 2026](https://doi.org/10.1093/eurjpc/zwag058) ·
  [calibration 2026](https://doi.org/10.1177/20552076261415923) · [breathing sounds 2025](https://doi.org/10.1016/j.chest.2025.04.006)
- **Cycle:** [2024](https://doi.org/10.1038/s41746-024-01394-0) · [size of the change](https://doi.org/10.1177/17455057261503611)
- **Apps:** links in section 2, also [Oura's new features](https://www.healthcaredive.com/news/Oura-launches-new-health-features-with-new-ring-release/885869/) and [Google Health's change from Fitbit](https://www.androidauthority.com/google-health-app-coach-rebrand-3664205/).
  The WHOOP page could not be opened; what is said about it comes from search results.

**To check while building:** the time constants of the two-process model (2.3) are not in this file, take them from the paper; the accuracy limits for cuffs (5.2) are from memory, not looked up.
