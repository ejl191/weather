# Deco Weather

An art deco weather app for Android with live satellite and radar maps and a customizable home screen widget. No account, API key or tracking.

## What it shows

| Tab | Contents |
| --- | --- |
| Today | Current conditions, active alerts, next 24 hours, ten days |
| Sky | Animated satellite and radar map |
| Almanac | Air quality, nearest station, forecaster's text, waves, space weather, earthquakes |
| Places | Search, saved places, units |

## Sources

| Data | Source | Coverage |
| --- | --- | --- |
| Forecast, search, air quality, marine | Open-Meteo | Global |
| Alerts, local forecast text, station readings | US National Weather Service | US and territories |
| Satellite: GOES East and West, Himawari, VIIRS, MODIS | NASA GIBS | Global daily; live over the Americas, Pacific and East Asia |
| Radar | NEXRAD via Iowa Environmental Mesonet | Contiguous US |
| Radar | RainViewer | Elsewhere |
| Geomagnetic activity | NOAA Space Weather Prediction Center | Global |
| Earthquakes | USGS | Within 300 km |

Open-Meteo and RainViewer are free for personal, non-commercial use. Check their terms before distributing the app.

If a source fails, the rest of the report still loads and the app says what is missing.

## Widget

Long-press the home screen, choose Widgets, then Deco Weather. You can set the place, details, hourly or daily outlook, metal, background opacity, sunburst, frame and alerts. It resizes from one row upward and refreshes about every 30 minutes, as Android allows. A widget set to "Where I am" uses the last location found while the app was open.

## Build

Needs JDK 17 or later and the Android SDK (platform 36).

    ./gradlew :app:assembleRelease                      # app/build/outputs/apk/release
    ./gradlew :core:test :app:testDebugUnitTest         # screenshots in app/build/shots

Set `LIVE_SHOTS=1` to also run the tests that call the real services.

`core` is plain Kotlin: sources, parsing, tile addresses, units. `app` is the Android UI and widget.

Typefaces are Limelight, Poiret One and Josefin Sans, under the SIL Open Font License (see `licenses/`).
