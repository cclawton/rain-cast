# Rain Cast

An Android app that predicts rainfall at your location using Bureau of Meteorology radar data. Built for Australia.

## Features

- **Rain Predictions** - Analyses sequential radar frames using optical flow to predict rain up to 60 minutes ahead
- **Animated Radar** - View BOM radar imagery with configurable zoom (64/128/256/512 km) and overlay options
- **Rain Alerts** - Background notifications when rain is expected within your configured alert window
- **Home Screen Widget** - At-a-glance rain forecast status

## Tech Stack

- Kotlin, Jetpack Compose, Material 3
- Hilt for DI, Room for local storage, DataStore for preferences
- Retrofit + OkHttp for BOM radar fetching
- WorkManager for background rain checks
- Vico for rain intensity charts
- Min SDK 26 / Target SDK 34

## Building

Open in Android Studio and build with Gradle. Requires Java 17.

## Data Source

All radar data is sourced from the [Australian Bureau of Meteorology](http://www.bom.gov.au).
