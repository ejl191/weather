# Roadmap

Ideas for future versions, in suggested order. Nothing here is started.

## Before new features

- [ ] Try the app on a real phone. Location, map gestures and playback, the precipitation chart, and background widget updates have only been tested without a device.

## Most useful

1. [ ] **Severe weather notifications.** Notify about new National Weather Service alerts for saved places, with a choice of how serious they must be.
   - Android can delay background checks by 30 minutes or more, so this adds to the phone's built-in emergency alerts and does not replace them. Say so in the app.
   - `RefreshWorker` currently does nothing unless a widget is placed.
2. [ ] **Rain starting soon.** A line on Today such as "Rain starting around 4:15, ending by 6."
   - Open-Meteo has 15-minute data, most precise in North America and Central Europe.
3. [ ] **Rain on the widget.** The hourly precipitation chart as a widget option.

These three fit together as one version: they all help you notice weather without looking for it.

## Good additions

4. [ ] **Forecast confidence.** Compare several weather models and show a range, such as "between 0.2 and 1.1 in", especially for later days.
5. [ ] **Hurricanes and wildfires on the map.** Storm tracks from the National Hurricane Center and fire detections from NASA satellites.
   - Check first that both are available without a key.
6. [ ] **Compared with normal.** How today differs from the usual for the date, such as "12° warmer than average".

## Fun, and suits the style

7. [ ] **Moon and sun dial.** An art deco dial with moon phase, moonrise and golden hour, calculated on the phone.
8. [ ] **Palettes that follow the sky.** Ivory by day, copper at sunset, midnight and brass at night.
