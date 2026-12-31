# DriveWelcome

**Your car greets you by name. Free, open source, no ads.**

DriveWelcome is a free Android car head-unit launcher. Every time you start
the car, it welcomes you by name — with your car's picture, your startup
logo, and a voice greeting — then becomes a beautiful home screen with a
live map, music controls, and real engine gauges.

Built as a free alternative to paid car-launcher apps that charge thousands
of rupees for a welcome screen. DriveWelcome is free forever, with no
account, no ads, and no tracking. Your name, photo and car data never
leave your device.

## Features

- **Welcome greeting on every start** — logo, your name, your car, spoken
  greeting (text-to-speech) or your own custom welcome sound. Fires on
  boot and on wake-from-sleep, reliably.
- **Setup wizard** — your name, your car (presets or free text), body
  style, colour, startup logo, greeting, permissions.
- **Car library** — six original drawn body styles (sedan, hatchback,
  SUV, coupe, pickup, wagon) with live colour picker.
- **Your real car photo** — scan a QR code with your phone and upload a
  photo straight to the head unit over local Wi-Fi. No cloud, no account.
  File-picker fallback included.
- **Startup logo** — built-in emblems (ring, wing, bolt, shield,
  initials) or upload your own image.
- **Home screen** — big car render/photo, welcome name, clock/date, live
  OpenStreetMap tile, now-playing music card, OBD stats strip.
- **Three whole-layout themes** — Aurora (car hero + bottom dock),
  Midnight Sport (twin gauges + right dock), Studio Light (light showroom,
  left rail + map panel). Accent colours + whole-screen display scale.
- **Full-screen map** — pan/zoom OpenStreetMap, live GPS position,
  hand-off to your navigation app.
- **Android Auto / CarPlay shortcuts** — auto-detects the projection app
  on your head unit (including system apps with no launcher icon), or
  pick it yourself.
- **OBD2 gauges** — Bluetooth ELM327: speed, RPM, coolant temperature,
  battery voltage, gear estimate, average fuel consumption, fault-code
  reading. Auto-reconnects when the head unit wakes from sleep; polling
  pauses when you leave the home screen. Demo mode included.
- **Music** — now-playing + controls for other apps (Spotify, YouTube
  Music…) via media session, plus a built-in player for songs on the
  head unit / USB.
- **App drawer** — every app on the device, including system apps,
  with search.
- **HOME launcher** — set it as the default home screen; designed for
  landscape 7–10" head units, Android 8.0+.

## Privacy

No ads. No analytics. No account. No tracking.
The only network use is OpenStreetMap map tiles (and your phone uploading
a car photo over your own Wi-Fi when you ask it to). Location, Bluetooth
and music data stay on the device. See [PRIVACY.md](PRIVACY.md).

## Build

Requires JDK 17+ and Android SDK (compileSdk 36). Zero runtime
dependencies — platform APIs only, tiny APK, fast on 1–2 GB head units.

```sh
./gradlew :app:assembleDebug
./gradlew :app:testDebugUnitTest
```

Release builds read signing config from `key.properties` (not committed).

## Licence

MIT — see [LICENSE](LICENSE). Map data © OpenStreetMap contributors.
