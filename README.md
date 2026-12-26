# Rain Cast

> ⚠️ **Personal hobby project. Provided AS IS, no warranty.** Not a weather
> service — **do not** rely on it for any decision where a wrong forecast
> matters (aviation, marine, agriculture, fire, flood, emergency response,
> outdoor work safety, or any operational/commercial decision making). For
> authoritative Australian weather data, consult the
> [Bureau of Meteorology](http://www.bom.gov.au) and your local emergency
> services. See [DISCLAIMER.md](./DISCLAIMER.md) for the full terms — by using,
> modifying, or installing this software you accept them.

An Android app that answers one question: **when is it going to rain here, and how hard?**

It reads Bureau of Meteorology radar images, works out which way the echoes are moving,
and graphs the next 90 minutes for your current location or a searched suburb or town.

- Bar height is intensity (light, moderate, heavy); how solid a bar is shows how likely.
- Animated radar with your position and where the rain due in 30 and 60 minutes is now.
- No Google Play services needed, so it runs on GrapheneOS.
- Australia only. It is an estimate, not an official forecast.

## Build

Needs JDK 17 or newer (Android Studio's bundled one works) and Android SDK 34.

```sh
./gradlew :app:assembleDebug      # app/build/outputs/apk/debug/app-debug.apk
./gradlew :nowcast:test           # forecast engine tests
```

## Layout

| Path | Contents |
|------|----------|
| `nowcast/` | Pure Kotlin: decoding, motion estimation, forecast, radar list. No Android. |
| `app/` | Compose UI, BoM downloads, location, place search. |
| `tools/fetch-frames.sh` | Saves current radar frames for backtesting. |
| `HANDOFF.md` | Design decisions, measured accuracy, known gaps. |

## Data

Radar images © Commonwealth of Australia, [Bureau of Meteorology](https://www.bom.gov.au/copyright),
fetched from BoM's anonymous FTP service with its website as fallback. This is a personal
project; check BoM's terms before distributing it. Place search uses
[Open-Meteo](https://open-meteo.com/en/docs/geocoding-api), which receives the text you type.
