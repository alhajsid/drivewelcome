# Play Store listing — DriveWelcome

Package: com.alhajsid.drivewelcome
Version: 1.4.2 (versionCode 15)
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

## Release notes (v1.4.2, first Play release)
Welcome greeting by name with brand startup, photoreal car library +
QR photo upload + make-your-own-render prompt, three home layouts,
live map, full music player with equalizer, Android Auto/CarPlay
shortcuts (inner-screen picker), OBD2 live telemetry with
wake-from-sleep auto-reconnect. Free, no ads, no account.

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

## Console fill-in values
- App name: DriveWelcome: Car Launcher | Free | Category: Auto & Vehicles
- Contact email: dev.alhaj@gmail.com
- Privacy: https://github.com/alhajsid/drivewelcome/blob/main/PRIVACY.md (verified live 2027-01-01)
- Icon: play-store/icon-512.png (512x512) | Feature: feature-graphic-1024x500.png
- Screenshots: play-store/screenshots/ 8x 1280x720 (v1.4.2)
- Demo videos: play-store/demo-videos/query-all-packages-demo.mp4, notification-listener-demo.mp4 (slideshow of real app screens; host on a non-expiring link if console requires URL)
- Data safety: No data collected, no data shared. No ads, no analytics, no account.
- Target audience: 18+ / general, not directed at children. No UGC, no in-app purchases.
- Foreground service: mediaPlayback (music player). Location foreground only.
- QUERY_ALL_PACKAGES justification: DriveWelcome is a HOME launcher; app drawer must list all installed apps including system apps without launcher icons, and Android Auto/CarPlay receiver detection (e.g. com.imotor.phoneconnect) requires seeing system projection apps. Core functionality, data never leaves device.
- Notification listener justification: now-playing title/artist/artwork + playback controls for other music apps on home screen only; contents not read/stored/transmitted.
