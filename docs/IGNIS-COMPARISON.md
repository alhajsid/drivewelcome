# Ignis vs DriveWelcome — Honest Comparison

Date: 2026-12-31. Sources: Ignis reel analysis
(`~/workspace/ignis-analysis/ANALYSIS.md`, @getignis reel, ₹3,499 one-time,
3-day trial claim, Android 6.0+ claim) + alhaj's additions (beautiful music
player with equalizer + song selection + plays on home; home widget showing
CarPlay/Android Auto; premium home; welcome with car name).
DriveWelcome v1.0.0 judged from code in `~/workspace/drivewelcome/app/src`
and screenshots in `play-store/screenshots/` + `play-store/screenshots-raw/`
(contact sheet reviewed). Design rules referenced are in
`docs/DESIGN-RESEARCH.md`.

## Verdict up front

**Feature checklist: roughly at parity, ahead in places** (OBD depth, themes,
free/open-source, Play Store distribution). **Premium feel: not at parity.**
Ignis sells one thing — the moment your car greets you and the home screen
looks expensive. DriveWelcome v1.0.0's home reads as a competent flat-UI
launcher: cartoon-flat side-profile car, letter tiles (`AA`/`CP`), unicode
glyph icons, flat grey cards with bright borders and no shadow, placeholder
map face, and a music screen that is half empty space with no equalizer.
Alhaj's "trash" risk is real on looks, not on feature count. v1.1.0 must be a
design + music release, not a feature-count release.

Severity: **P0** = user will notice/call it cheap or missing immediately ·
**P1** = noticeable gap vs Ignis · **P2** = polish.

## Feature-by-feature

| # | Feature | Ignis (reel + alhaj) | DriveWelcome v1.0.0 (actual) | Gap | v1.1.0 fix |
|---|---|---|---|---|---|
| 1 | Price / distribution | ₹3,499 one-time, 3-day trial, sideloaded APK (Play Protect bypass complaints) | Free, open source, Play Store listing prepared, no ads/account | **DW ahead** — this is the whole pitch | Keep. Say it on home/greeting subtly? No — keep UI clean; store listing carries it |
| 2 | Android support | Android 6.0+ claimed | minSdk 26 = **Android 8.0+** | P1 — many cheap/old head units are Android 6–10; 6/7 excluded | Evaluate minSdk 23–24 cost (API guards); if infeasible, state 8.0+ honestly in listing (already does) |
| 3 | Setup wizard | Owner name, car make/model/variant | Wizard exists: name, car presets (16 names) + free text, body style, colour, logo, greeting, permissions | Parity in flow; **look** is form-like vs Ignis showroom feel (P1) | Restyle wizard to design tokens: hero car preview always visible, one question per screen, 76dp targets, progress dots |
| 4 | Car library | Built-in library by make/model, colour change | 16 name presets + **6 generic drawn body styles** (sedan/hatch/SUV/coupe/pickup/wagon), 12 colours. Screenshot shows a long sedan silhouette labelled "NISSAN MICRA XV" (a hatchback) | **P0** — name/silhouette mismatch + generic flat art = cartoonish, the exact trash trigger | Correct proportions per body style (hatch must look like hatch); studio paint gradient + contact shadow/reflection (DESIGN-RESEARCH §10); default body style matched to chosen preset; promote own-photo path |
| 5 | Own car photo | QR upload phone→head unit, "AI-processed render" claimed | QR local-Wi-Fi upload + file picker, no cloud. Photo shown with gradient treatment, **no background removal/AI** | P1 — functional parity, visual gap if photo looks pasted; DW must not fake AI claim | Photo treatment: bottom fade mask, vignette, grade, contact shadow (§10.7). Market as "your real car", not AI |
| 6 | Startup logo | Logo selection | Built-in emblems (ring/wing/bolt/shield/initials) + upload own | Parity | Restyle emblems to one stroke family (§7); greeting choreography (§9) |
| 7 | Welcome greeting | Personalised greeting + custom welcome sound; **comments say voice often doesn't work / not every start** | Logo + "Good morning, <name>" + car name + TTS or custom sound; boot + wake receivers; greeting screenshot is clean but static/flat | DW potentially ahead on reliability — **unproven in a real car** (emulator/screenshots only). P0 until alhaj's car test passes | Greeting motion sequence ≤2.5s, tap-to-skip; verify wake-from-sleep on alhaj's Nippon unit; welcome must include **car name** prominently (alhaj addition — present as small caps line, make it a designed element) |
| 8 | Premium home | Large car render, "Welcome back, <name>", clock/date, live map, media widgets | Aurora/Sport/Studio layouts exist with all elements, **but**: flat car, flat grey dock tiles, `AA`/`CP` letter tiles, unicode icons (`⚙` etc.), 11–16sp labels, bright card borders, no shadows, map card resting face is a placeholder-style tile ("Map loads when online") | **P0 — the core gap.** Elements present, premium execution absent | Full token pass (§3–§8): spacing/radii/type scale, tonal surfaces + two-part shadows, real vector icon set, one accent, unequal widget sizes, designed empty states |
| 9 | Music player (alhaj: beautiful + EQ + song selection + plays on home) | Beautiful music player with equalizer, song selection, plays on home | Home media card: art thumb, title, prev/play/next — controls work on home. Music screen: now-playing card + local song list + seek (local only). **No equalizer at all** (no `audiofx` code), no shuffle/repeat, no search/folders, small art, no art-colour background, empty state = permission banners + half blank screen, control buttons 64dp (<76dp car minimum) | **P0** — alhaj named this explicitly; EQ missing entirely | §11 spec: art-colour gradient player, 88dp play, shuffle/repeat, song selection (list/search/queue from home widget), **5-band device EQ + presets + bass/virtualizer** for local playback with honest scope label, designed empty state |
| 10 | CarPlay / Android Auto home widget (alhaj) | Shortcut if installed; alhaj wants a home **widget showing** CarPlay/Android Auto | Dock tiles `AA Auto` / `CP CarPlay` (letters), auto-detect + manual picker incl. system apps. No status (connected/ready/not found), no widget | **P0/P1** — function exists, presentation is placeholder-grade and shows no state | Proper projection widget: original glyph + "Android Auto"/"CarPlay" + live state (Ready / Connected / Not installed — tap to set up); ≥76dp; never brand logos |
| 11 | Live map / navigation | Live map on home, full-screen navigation | OSM tile card on home + full-screen pan/zoom map + GPS + hand-off to nav app. Offline/resting face looks like placeholder art | P1 — parity when online; placeholder face hurts premium feel and screenshots | Dark-styled tiles, cached last-known area as resting face, real position dot; no "loads when online" text as the face |
| 12 | OBD2 gauges | RPM, speed, coolant, battery, sport gauges (optional) | Speed/RPM/coolant/battery + gear estimate + avg fuel + fault codes + demo mode + wake auto-reconnect. Gauge screen: 4 gauges in 4 colours (cyan/red/orange/green) | **DW ahead on depth**; P2 look — rainbow gauges read toy-like | Accent + red-zone only, tabular numerals, spring needle motion (§5, §9) |
| 13 | Themes / customisation | Colour theme customisation | 3 whole-layout themes + 10 accents + display scale | **DW ahead** if themes become density choices (Calm/Drive/Sport per BMW) | Reframe themes as density; fix Studio Light night polarity (auto-dim/switch) |
| 14 | App drawer / launcher | Becomes home/launcher, permissions step | HOME launcher, drawer with search incl. system apps | Parity | Drawer icon grid to §7 icon rules; 76dp rows/targets |
| 15 | Motion / feel | (Reel sells smoothness/premium transitions) | Almost no animation in code: greeting fade-out only; `stateListAnimator = null` on buttons = no press feedback | **P0 for "premium"** — static UI feels cheap even if pixels improve | §9 motion table: press feedback, widget transitions, greeting sequence, art crossfade |
| 16 | Typography | Premium automotive type (implied) | System sans, sizes scattered 11–44sp, light weight at display, proportional numerals | P1 | §4 type scale, tabular numerals, eyebrow labels, consider bundled font |

## What v1.0.0 screenshots actually show (evidence)

- `02-home-aurora.png`: clean layout, but car is flat side-profile clipart
  with visible panel-outline style; dock = six identical flat grey tiles;
  `AA`/`CP` letters; map card is a dark placeholder tile with
  "Map loads when online"; "Nothing playing" + "OBD not connected" strips
  make the resting home screen advertise what's *not* working.
- Contact sheet: Sport theme gauges + diagonal slash is the strongest look;
  Studio Light is bright/washed with the same flat car; body-style variants
  (coupe/pickup/wagon/SUV) differ but share cartoon execution; greeting
  screen is minimal and closest to premium.
- `11-music.png`: now-playing card + two permission banners + ~50% empty
  gradient. This screen alone would lose the Ignis comparison.

## v1.1.0 plan (design + music release, priority order)

**P0 — must ship or don't call it premium**
1. Design-token pass on home/greeting/music: spacing, radii, type, tonal
   surfaces, two-part shadows, one accent (DESIGN-RESEARCH §3–§6).
2. Real vector icon set; delete all unicode glyphs and `AA`/`CP` letters (§7).
3. Car art v2: correct body proportions, studio paint/light, contact shadow
   + reflection, no cartoon outlines; photo treatment (§10).
4. Music: art-colour full player, song selection + queue + shuffle/repeat,
   home widget per §11, designed empty state.
5. Equalizer: device 5-band + presets + bass/virtualizer, persisted,
   honest "local playback" scope (§11).
6. Projection widget with live state replacing letter tiles (§8).
7. Motion: press feedback, transitions, greeting sequence (§9).
8. Resting-state redesign: home must look alive with nothing connected
   (no placeholder map face, no "not connected" strips as hero elements —
   demote to small status chips).

**P1**
9. Setup wizard restyle; map dark tiles + cached resting face; type scale +
   tabular numerals everywhere; Studio Light night handling.
10. Real-car verification on alhaj's head unit: wake greeting, OBD reconnect,
    projection detection, EQ audibility — screenshots don't prove these.

**P2**
11. Gauge colour restraint, drawer polish, minSdk evaluation, bundled font
    decision, display-scale re-check at 80%/130% (raw screenshots exist).

## Acceptance gate before showing alhaj

DESIGN-RESEARCH §13 checklist on fresh screenshots of: greeting, each home
theme (connected + nothing-connected), music playing + empty, EQ, projection
widget states, setup wizard. Plus: no screen where a placeholder, permission
banner or "not connected" message is the largest element. If the car still
looks like clipart in the screenshot, it is not done — regardless of features.
