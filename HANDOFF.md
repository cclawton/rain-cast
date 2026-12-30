# Rain Cast handoff

For a reviewer (person or model) who has not seen the project. Written 26 December 2026,
on branch `nowcast-rewrite`.

## Goal

An Android app that graphs when rain will reach the user and how hard, like Rain Parrot
on iPhone: latest BoM radar animation, current or searched location, rain traced along
its inferred direction of travel. Australia only, sideloaded, GrapheneOS friendly.

## What was wrong with 1.x

| Problem | Effect |
|---|---|
| Hand-typed radar list with wrong BoM IDs (Brisbane used 64, which is Adelaide; Newcastle, Townsville and others also wrong) | Wrong or missing radar for many places |
| Cached frames of any age were forecast from as if current | Confident forecasts from old rain |
| Direction of travel labelled "from" when computed as "towards" | Reported direction reversed |
| Block matching on raw pixels, ties going to the first candidate, averaged per pair | Unreliable motion |
| One pixel traced, with no uncertainty | All-or-nothing answers |
| Past the image edge counted as dry | "No rain" when nothing was known |
| Palette stopped at 13 levels and treated white as extreme | Wrong intensity for the heaviest rain |
| Depended on Google Play services for location | Poor fit for GrapheneOS |

## How it works now

1. **Radar choice** (`radarsNear`, `rangeFor`): nearest of three with a frame under 25 minutes
   old. 128 km image within 60 km of the radar, 256 km within 190 km, else 512 km.
   Coordinates and IDs are generated from BoM's `IDR00007.dbf`.
2. **Frames** (`BomRadarClient`): anonymous FTP, up to 14 frames at 5 minute spacing. FTP
   holds about 22; the website holds 7 and is the fallback.
3. **Decode** (`RainGrid`): exact legend colours to levels 1-15; caption bars are masked.
4. **Motion** (`MotionEstimator`): 4x downsampled log-rain fields; pairs 10-20 minutes apart
   within the last 45 minutes; cosine similarity for every candidate velocity, surfaces
   averaged with recency weights, then the peak taken. Run within 60 km of the user and over
   the whole image, blended by squared match quality.
5. **Forecast** (`Forecaster`): look upstream by velocity x (lead + radar age). Sample a disc
   of radius 2 km + (0.22 + 0.45 x (1 - quality)) km per minute, capped at 25 km.
   Chance = wet fraction of the disc; intensity = mean rate of its wet pixels.
6. **Display**: bar height is intensity (log scale), opacity is chance. "Developing" is flagged
   when nearby wet area changes by more than 1.6x (or halves) over 20 minutes.

**Loading** (`MainViewModel.refresh`): first forecast from frames saved on the device and the
last known location, then ask BoM for newer ones. Frames are cached on disk and decoded ones
kept in memory; missing files download over up to 4 FTP connections. Refresh happens on
resume, every 5 minutes, and on pull-down. On the emulator (Sydney 128 km), a forecast
appeared about 3 s after an empty-cache start before these changes and 1.4 s after; with
saved frames, about 0.35 s. Not timed on a phone.

Forecast logic is pure Kotlin in `nowcast/`, so it runs and tests on a desktop JVM.

## Measured accuracy

`./gradlew :nowcast:backtest` forecasts random points near existing rain and compares with
the frames that followed. Brier: error of the chance of rain, lower is better. CSI: skill at
calling rain where it fell, higher is better.

128 km images, later sample:

| Lead | Assume no movement (Brier / CSI) | Trace one spot | Shipped |
|---|---|---|---|
| 10 min | 0.153 / 0.67 | 0.113 / 0.74 | **0.089 / 0.76** |
| 30 min | 0.235 / 0.51 | 0.200 / 0.56 | **0.134 / 0.57** |
| 60 min | 0.308 / 0.37 | 0.225 / 0.46 | **0.130 / 0.53** |

256 km images:

| Lead | Assume no movement | Trace one spot | Shipped |
|---|---|---|---|
| 10 min | 0.145 / 0.76 | 0.106 / 0.81 | **0.082 / 0.81** |
| 30 min | 0.272 / 0.58 | 0.203 / 0.65 | **0.141 / 0.69** |
| 60 min | 0.351 / 0.45 | 0.249 / 0.53 | **0.174 / 0.54** |

**Do not read too much into these numbers.**

- All frames come from about two hours of one day, 26 December 2026.
- The neighbourhood widths were tuned on an earlier 128 km sample that overlaps the later one.
- Points are chosen near rain, so this says nothing about false alarms on quiet days.
- Chances have not been checked for calibration (when it says 30%, does it rain 30% of the time?).
- There is no comparison with BoM's own forecast or with Rain Parrot.

## Known gaps, roughly by value

1. **No growth or decay.** New storm cells cannot be predicted; they only widen uncertainty
   and set the "developing" flag. This is the stormy-day case the owner raised.
2. **One velocity per location.** No rotation, divergence or separate layers moving differently.
3. **No alerts or widget.** 1.x had both (unreliable); they were removed for this version.
4. **Calibration and more weather.** Save frames on several kinds of day (fronts, sea-breeze
   storms, drizzle) and hold some out before tuning further.
5. **Intensity is rough.** The mm/h per colour are representative values chosen from legend
   boundaries that were not fully confirmed against a BoM table. Totals are indicative.
6. Single radar, no mosaic; 512 km range not backtested; no clutter or interference filter.
7. Search takes suburb and town names, not postcodes.
8. `app/` has no automated tests; the old instrumented tests were removed with the old UI.
9. Tried only on an emulator, not a physical phone or GrapheneOS.
10. Toolchain is old (AGP 8.5, Kotlin 1.9, Compose 2023.10, target SDK 34).

## Working on it

```sh
export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"
./gradlew :nowcast:test :app:assembleDebug
tools/fetch-frames.sh frames/128          # several minutes; add "2" for 256 km
./gradlew :nowcast:backtest -Pframes="$PWD/frames/128"
```

To compare an idea, add a `Tuning` variant in `Backtest.kt`. BoM images are copyright, so
`frames/` is ignored by git.

Installing over 1.x fails if the signing key differs; uninstall the old app first.

## Questions for a second opinion

- Would optical flow (for example Lucas-Kanade, or a semi-Lagrangian field as in pySTEPS)
  beat the single blended vector enough to justify it on a phone?
- How should growth and decay be modelled from about 100 minutes of one radar without adding
  noise? Score it with the backtest.
- Is wet fraction of a widening disc a sound probability, or should it be calibrated from
  stored hindcasts?
- Is the graph readable at a glance? Height for intensity and opacity for chance is a choice
  worth challenging.
