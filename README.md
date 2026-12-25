# Deco Weather

An art deco weather app for Android with live satellite and radar maps and a customizable home screen widget. No account, API key or tracking.

## What it shows

| Tab | Contents |
| --- | --- |
| Today | Current conditions, when rain or snow starts and stops, active alerts, next 24 hours, hourly precipitation amounts, 16 days with how well weather models agree. Tap a day for its hours and what each model says |
| Sky | Animated satellite and radar map, continuing into forecast radar in the contiguous US |
| Almanac | Air quality, nearest station, forecaster's text, waves, space weather, earthquakes |
| Places | Search, saved places, severe weather notices, units |

## Sources

| Data | Source | Coverage |
| --- | --- | --- |
| Forecast, search, air quality, marine | Open-Meteo | Global |
| Alerts, local forecast text, station readings | US National Weather Service | US and territories |
| Satellite: GOES East and West, Himawari, VIIRS, MODIS | NASA GIBS | Global daily; live over the Americas, Pacific and East Asia |
| Radar | NEXRAD via Iowa Environmental Mesonet | Contiguous US |
| Forecast radar, about 16 hours ahead | NOAA HRRR model via Iowa Environmental Mesonet | Contiguous US |
| Radar | RainViewer | Elsewhere |
| Geomagnetic activity | NOAA Space Weather Prediction Center | Global |
| Earthquakes | USGS | Within 300 km |

Open-Meteo and RainViewer are free for personal, non-commercial use. Check their terms before distributing the app.

The model comparison covers seven global models: GFS (US), ECMWF (Europe), ICON (Germany), GEM (Canada), UK Met Office, Météo-France and JMA (Japan), all through Open-Meteo. They reach different distances: all seven for about four days, two after day 10, and one or none at day 16, where the app has nothing to compare. Agreement is judged on the middle half of the models, so one stray model cannot decide it.

If a source fails, the rest of the report still loads and the app says what is missing.

## Severe weather notices

Off until you turn them on, on Today or under Places. The app then checks US National Weather Service alerts for every saved US place about every 15 minutes and notifies you when one is issued, gets more severe or reaches another of your places. Routine updates are silent. Android can delay checks by 30 minutes or more, so this adds to the phone's emergency alerts and does not replace them. "Where I am" means the last location found while the app was open.

## Widget

Long-press the home screen, choose Widgets, then Deco Weather. You can set the place, details, hourly or daily outlook or hourly rain chart, metal, background opacity, sunburst, frame and alerts. It resizes from one row upward and refreshes about every 30 minutes, as Android allows. A widget set to "Where I am" uses the last location found while the app was open.

## Build

Needs JDK 17 or later and the Android SDK (platform 36).

    ./gradlew :app:assembleRelease                      # app/build/outputs/apk/release
    ./gradlew :core:test :app:testDebugUnitTest         # screenshots in app/build/shots

Set `LIVE_SHOTS=1` to also run the tests that call the real services.

`core` is plain Kotlin: sources, parsing, tile addresses, units. `app` is the Android UI and widget.

### Automatic versions

Each code change pushed to the default branch is tested, signed and published under [Releases](https://github.com/ejl191/weather/releases/latest) with a higher version number, so it installs over the last one. Other branches and pull requests are only tested. This needs a repository secret named `SIGNING_KEY`: the base64 text of a zip of the `signing/` folder.

### Signing

Release builds are signed with the permanent key in `signing/` (`deco-weather.p12` and `signing.properties`). Git ignores that folder. Android only installs an update signed with the same key, so keep a private backup and copy the folder into the project root before building a release. Without it, the build produces `app-release-unsigned.apk`, which will not install. For testing, use `assembleDebug`.

Typefaces are Limelight, Poiret One and Josefin Sans, under the SIL Open Font License (see `licenses/`).
