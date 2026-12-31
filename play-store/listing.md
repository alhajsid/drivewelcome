# Play Store listing — DriveWelcome

Package: com.alhajsid.drivewelcome
Version: 1.0.0 (versionCode 1)
Category: Auto & Vehicles (alternative: Personalization)
Free, no ads, no in-app purchases
Privacy policy URL: https://github.com/alhajsid/drivewelcome/blob/main/PRIVACY.md

## Title (30 chars max)
DriveWelcome: Car Launcher

## Short description (80 chars max)
Your car greets you by name. Free launcher, live map, music & OBD gauges.

## Full description
Your car greets you by name — free.

DriveWelcome turns your Android car screen into a personal welcome
experience. Every time you start the car, it greets you by name with
your car's picture, your startup logo and a voice greeting. Then it
becomes a beautiful home screen built for driving.

FREE FOREVER — no trial, no subscription, no ads, no account.
Other apps charge thousands for a welcome screen. DriveWelcome is free
and open source.

★ WELCOME GREETING ON EVERY START
Your logo, your name, your car — spoken aloud or with your own custom
welcome sound. Works on boot and when the head unit wakes from sleep.

★ YOUR CAR, YOUR LOOK
Six drawn body styles with colour picker, or upload a photo of your
real car by scanning a QR code with your phone — straight over Wi-Fi,
no cloud. Custom startup logo supported.

★ BEAUTIFUL HOME SCREEN
Big car render, clock, live map, now-playing music and engine stats.
Three whole-layout themes: Aurora, Midnight Sport and Studio Light,
with accent colours and display scaling.

★ LIVE MAP & NAVIGATION
Full-screen OpenStreetMap with live GPS position and one-tap hand-off
to your navigation app.

★ ANDROID AUTO / CARPLAY SHORTCUTS
Auto-detects the projection app already on your head unit.

★ OBD2 SPORT GAUGES
Connect a Bluetooth ELM327 adapter for live speed, RPM, coolant
temperature, battery voltage, gear estimate, fuel consumption and
fault-code reading. Auto-reconnects on wake.

★ MUSIC
Control Spotify / YouTube Music from the home screen, plus a built-in
player for songs on the head unit or USB.

★ PRIVATE BY DESIGN
No ads, no analytics, no account, no tracking. Your name, photo and
car data never leave your device.

Works on Android 8.0+ landscape head units (7–10 inch screens).

Map data © OpenStreetMap contributors.

## Release notes (v1.0.0)
First release: welcome greeting by name, car library + QR photo upload,
startup logo, three home layouts, live map, music controls, Android
Auto/CarPlay shortcuts and OBD2 sport gauges. Free, no ads.

## Declarations to prepare in Play Console
- QUERY_ALL_PACKAGES: core launcher functionality — app drawer and
  Android Auto/CarPlay receiver detection (system apps without launcher
  icons). Provide demo video/screenshots of drawer + picker.
- Notification listener: now-playing media controls only.
- Location: map position only, foreground only, never transmitted.
- Bluetooth connect/scan: ELM327 OBD2 adapter (neverForLocation).
- Data safety: no data collected or shared. Map tile requests to
  OpenStreetMap are standard map rendering; declare as no user data
  collected (location not transmitted).
- Target audience: adults / general. No ads. No UGC.
