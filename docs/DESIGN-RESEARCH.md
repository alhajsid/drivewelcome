# DriveWelcome — Premium Design Research

Date: 2026-12-31. Scope: design rules for v1.1.0+, researched from Tesla,
BMW iDrive, Mercedes MBUX, Apple CarPlay/HIG, Material Design 3 (Material You),
automotive glassmorphism/HMI writing, premium-UI practice, dashboard-widget
design, and Spotify/Apple-Music-style player + equalizer UI.

**The one-sentence verdict:** premium in a car is not more decoration, glow or
cards — it is radical subtraction, one hero, huge glanceable type/targets,
restrained neutrals with one accent, near-opaque surfaces over anything that
moves, and motion that is short, physical and never blocks the driver.

> Source quality note: official Google/Apple/Mercedes/BMW-reporting sources are
> preferred. A few token values (M3 scales, Spotify layout) come from secondary
> design-system summaries of the official specs; they are labelled as such and
> the numbers cross-check across sources.

---

## 1. What the reference systems actually do

### Tesla — subtraction, product as hero
- Full-viewport car imagery, near-zero UI chrome: no decorative borders,
  gradients, patterns or shadows; whitespace/restraint carries the premium feel.
- One accent colour only (electric blue `#3E6AE1`) reserved for primary actions;
  three greys carry text hierarchy.
- Typography restraint: two weights (400/500), no bold/light drama, most UI text
  one size, hero titles break away. Depth via layering + opacity, not shadows.
- Source: https://www.designkit.sh/getdesign/tesla
- Ergonomics caveat: minimalism works when frequent actions stay anchored in
  fixed positions with large targets and consistent iconography; buried or
  moving controls increase glance time. Fixed dock positions must never change
  between themes/updates.
  Source: https://e-car.day/post/buttonless-cabin-teslas-ux-and-ergonomics-minimalism-vs-habit

**DriveWelcome rule:** the car (or the map in nav mode) is the hero and gets
≥55% of home-screen visual weight. Everything else is quiet. One accent at a
time; accent is for the primary action + live state only, never decoration on
every card edge, label and icon simultaneously.

### BMW iDrive 8/8.5 — layouts + live widgets + "zero layer"
- Three information-density layouts (Drive / Focus / Gallery, plus Calm showing
  almost only speed): the driver chooses how much information exists.
  Source: https://techcrunch.com/2021/03/15/bmw-debuts-the-next-generation-of-its-idrive-operating-system/
- "Zero layer": all relevant functions/information on a single layer; no diving
  into submenus while driving. Vertically arranged, individually configurable
  **live widgets** on the driver's side; QuickSelect for direct access.
  Source: https://www.eenewseurope.com/en/bmw-modernises-its-user-interface/
- Widgets are live (media, navigation, range…) and double as shortcuts to the
  function; "Act, Locate and Inform" — clear distribution, no screen redundancy
  (don't show the same info twice in two places).
  Source: https://paultan.org/2021/03/16/bmw-reveals-next-gen-idrive-with-operating-system-8/

**DriveWelcome rule:** keep the 3 whole-layout themes, but make them density
choices (Calm = car + clock + greeting only; Drive = car + music + map;
Sport = gauges). Every home widget must be *live* (real state) and *tappable
into its function*. Never duplicate: if speed is in the gauge, it is not also
in a strip below.

### Mercedes MBUX — zero layer, context cards, ambient float
- Zero-layer: most important apps always available situationally/contextually
  at the top level; no scrolling sub-menus. Navigation stays front-and-centre,
  smaller module cards (media, phone, suggestions) sit above fixed controls.
  Sources: https://media.mbusa.com/download-media/34518 and
  https://paultan.org/2021/01/08/mercedes-benz-reveals-mbux-hyperscreen-new-infotainment-system-set-to-debut-in-upcoming-eqs/
- Usage data drove it: navigation, radio/media and phone dominate — those get
  the permanent real estate; ~20 other functions are offered contextually.
  Source: https://www.autocarindia.com/car-news/new-mercedes-mbux-hyperscreen-revealed-419608
- The display "floats": ambient light strip under the panel + deep-black OLED
  contrast. Premium = black depth + one light source, not rainbow gradients.
  Source: https://paultan.org/2021/01/08/mercedes-benz-reveals-mbux-hyperscreen-new-infotainment-system-set-to-debut-in-upcoming-eqs/

**DriveWelcome rule:** home real estate ranking is fixed — (1) car/greeting,
(2) music, (3) map/projection, (4) vehicle stats. Settings, drawer, EQ,
OBD setup are parked-car functions and stay visually subordinate. Use a single
soft "ambient" glow under/behind the car as the only light effect.

### Apple CarPlay + HIG — glance, templates, materials with discipline
- CarPlay: tasks must finish with a glance + one tap or voice; short lists,
  most-likely choice first, clear short titles, hide/disable what can't be
  done while driving (a dead button is worse than an absent one).
  Source: https://pockethow.org/design/carplay/
- Widgets in CarPlay are small, glanceable, interactive-on-touchscreen, and
  user-chosen; they sit beside the dashboard, not on top of it.
  Source: https://developer.apple.com/download/files/CarPlay-Developer-Guide.pdf
- HIG materials: content layer uses standard materials; the floating functional
  layer (controls/navigation) may use glass. Glass in the content layer creates
  confusing hierarchy. "Regular" glass for text-heavy surfaces; "clear" glass
  only over rich media, with a ~35% dark dimming layer over bright backgrounds.
  Contrast floor 4.5:1, strive 7:1 for small custom text.
  Source: https://imasters.com/design-ux/liquid-glass-forces-redesign-of-ios-apps-according-to-updated-hig
- Layout: 8pt spacing rhythm (4pt half-steps), ≥44pt targets on phone-class UI
  (car needs far more, §2), concentric continuous corner radii — inner radius =
  outer radius − padding; don't mix unrelated radii.
  Source: https://github.com/elevatormusic/apple-hig/blob/HEAD/skills/apple-hig/guidelines/foundations/layout.md

**DriveWelcome rule:** glass is for the dock and floating controls only.
Content cards (music, map, stats) are near-opaque tonal surfaces (§6).

### Material Design 3 / Material You — tokens, tonal elevation
- Shape scale (dp): 0 / 4 / 8 / 12 / 16 / 28 / full-pill. Cards 12–16, dialogs
  28, buttons pill. Elevation levels 0/1/3/6/8/12dp expressed mainly as
  **surface tint** (tonal containers), shadows reserved for truly floating
  elements and kept soft.
- Motion: standard easing `cubic-bezier(0.2, 0, 0, 1)`; emphasised decelerate
  `cubic-bezier(0.05, 0.7, 0.1, 1)` for entrances; durations short 50–200ms,
  medium 250–400ms, long 450–600ms, scaled by distance/size.
- Type: 15 roles (Display/Headline/Title/Body/Label × L/M/S); display is
  regular weight, not bold. Dynamic colour: a full tonal palette generated
  from one seed colour; components consume semantic roles, not raw hex.
  Sources: https://agenticskills.vector-ai-lab.com/skills/material-design-3-compliance-reviewer/m3-type-shape-motion/
  and https://claude-design-skills.convoke.software/styles/material-design-3
  and https://m3.material.io/foundations/usability
- Icons: Material Symbols, outlined/rounded/sharp; weight/fill/grade/optical
  size axes; optical sizes 20/24/40/48dp; match icon optical weight to adjacent
  text; label icons below 20dp.
  Source: https://m3.material.io/styles/icons/applying-icons

**DriveWelcome rule:** adopt M3 tokens (below) even though the app is custom
Canvas/Views with zero dependencies — tokens are just constants. Generate each
theme's surfaces from one seed (accent) tonally instead of hand-picking
unrelated hex values per card.

### Glassmorphism in automotive HMI — the 93% rule
- Real-time background blur over a moving map/3D scene is a performance and
  legibility trap: lane lines sliding under text keep changing local contrast;
  blur must recompute every frame; low-end automotive GPUs can't afford it;
  delicate glass texture turns grainy on production head-unit displays viewed
  from 70–80cm at an angle.
- Field-tested compromise: **~93–94% opaque solid fill, no blur** — a hint of
  the scene shows through, text stays readable, zero GPU cost. Exact value
  must be tuned on the real interface/hardware.
  Sources: https://peixinyao.com/writing/93-percent-solid-instead-of-glass/
  and https://peixinyao.com/work/vehicle-controls/
- General glassmorphism still needs a vivid backdrop (glass over flat grey
  collapses into flat grey boxes), high-contrast solid text (never translucent
  text), generous radii, 24–32px panel padding.
  Source: https://skillmd.com/skills/x77jh8gvrn-alt/glassmorphism

**DriveWelcome rule:** no live blur anywhere. Fake depth with opacity +
hairline top highlight + soft shadow. Opacity by what's behind (§6).

### Premium UI craft (Refactoring UI school)
- Design in greyscale first; add colour last. Start with too much whitespace,
  then remove — generous spacing is what reads as premium.
- Hierarchy via three levers only: size, weight, colour (dark/medium/light).
  Labels are secondary — de-emphasise them, emphasise the value.
- Constrained scales for spacing/type/colour/shadow; arbitrary values are the
  #1 amateur tell. Spacing defines relationships: related = close, unrelated
  = 2–3× farther. Same spacing everywhere = no grouping.
- Shadows are two-part: a tight dark shadow (ambient occlusion) + a larger
  soft shadow (direct light from above). On coloured backgrounds, shadow =
  darker shade of the background hue, not pure black.
  Sources: https://skills-rank.com/skill/wondelai/skills/refactoring-ui
  and https://skillmd.com/skills/tanveer-rajpurohit/ui-design

### Dashboard widgets
- 3–5 hero metrics max; the most important thing is largest and top-left;
  a grid of equal tiles says nothing is important. Unequal card sizes are a
  feature. Consistent 16–24px gutters, aligned tops/heights per row.
- KPI anatomy: label (small, muted, above) → value (largest, tabular numerals,
  with unit) → context line (vs what / state). Colour by meaning, paired with
  sign/arrow so it survives colour-blindness. Every widget owns its
  loading/empty/error state at final size (no layout jump).
  Sources: https://noirbook.org/topics/dashboard-design
  and https://skillmd.com/skills/nomarj/dashboard-patterns

### Music player (Spotify / Apple Music pattern)
- Dark near-black canvas (`#121212`-class); **album art is the only colour
  source** — the now-playing background is a vertical gradient from the art's
  extracted dominant colour (darkened) to canvas black over ~60% of height.
- One accent reserved for the primary action; large circular play button
  (56–72pt on phone → ≥76dp in car); track title is the biggest type on the
  screen (22–28pt phone → 28–34sp car); persistent mini-player bar expands to
  full player.
  Source: https://github.com/lintendo/axhub-make/blob/HEAD/client/src/themes/spotify-mobile/DESIGN.md
- Colour extraction: cluster art colours, pick dominant + vibrant accent,
  darken dominant (≈×0.3) for background, verify WCAG contrast before putting
  white text on it; cache per track.
  Source: https://theproductguy.in/blogs/image-dominant-color-design/

### Equalizer UI
- Android's built-in `audiofx.Equalizer` is typically **5 bands** (bass →
  treble) with device presets (Rock/Jazz/Pop/Classical…), plus `BassBoost`
  and `Virtualizer`; exact bands/presets vary by device — drive the UI from
  the device's reported band count, frequencies (milliHz) and level range
  (millibels), never hard-code. It attaches to a player's audio session.
  Sources: https://www.codingbihar.com/2025/09/androids-inbuilt-equalizer-in-jetpack.html
  and https://audiobrowser.dev/guide/equalizer
- Premium EQ pattern (10-band players): vertical sliders with Hz + dB readouts,
  a smooth curve drawn through band points, preset chips that apply instantly,
  any manual move switches state to "Custom", master/preamp gain to avoid
  clipping, ±12dB range, real-time response.
  Source: https://sonicsyncsail.com/featuresdoc/equalizerdoc/

**Honesty constraint:** EQ can only affect DriveWelcome's own local player
session reliably. It cannot EQ Spotify/YouTube Music/other apps' audio
(global-session effects are unreliable/deprecated on modern Android). The UI
must say so plainly instead of implying system-wide EQ.

### Car render presentation (configurator grammar)
- Studio grammar: large diffuse overhead "softbox" light revealing body line
  and panel curvature, no hard shadows obscuring geometry; HDRI-style
  all-direction illumination.
- Credibility materials: metallic paint = angle-dependent flake response, not
  flat tint; chrome resolves reflections; glass balances reflection vs
  transmission. Ground-plane **contact shadow + reflection with physical
  falloff** grounds the car; restrained bloom only on lights.
  Sources: https://videocue.io/looks/automotive-keyshot
  and https://dubralex.com/projects/mercedes-amg-sls-configurator

---

## 2. Non-negotiable car constraints (Google Design for Driving)

These override phone-app habits. Source for all:
https://developers.google.com/cars/design/design-foundations/visual-principles
and https://developers.google.com/cars/design/android-auto/design-system/sizing

| Rule | Value |
|---|---|
| Minimum touch target | **76 × 76 dp**, non-overlapping |
| Gap between targets | **≥ 23 dp** where possible |
| Primary text (decision info: song title, name) | **32 dp class** |
| Secondary text (artist, supporting) | **24 dp class** |
| Contrast, text/icons vs background | **≥ 4.5 : 1** (aim 7:1 small text) |
| Night polarity | light-on-dark mandatory at night |
| Text length | ≤ 120 chars, short titles |
| Icon sizes | primary 44dp, secondary 36dp, tertiary 24dp |
| Active vs inactive | clearly distinguished; hide driving-unsafe actions |

Practical reading for DriveWelcome (7–10" landscape, viewed 70–80cm, often
low-DPI): the 32/24dp figures are for decision text, not every label — but
they prove current 11–16sp home labels are far too small. Floors adopted in §4:
nothing on home below 14sp, secondary ≥18sp, primary ≥24sp. Parked-only
screens (settings, EQ, setup) may use 14–16sp body. Every tappable thing on
home/music ≥76dp in at least one dimension with ≥16dp gaps (23dp target).

---

## 3. Spacing, grid, radii (tokens)

Spacing scale — **only these values** (4dp base):
`4, 8, 12, 16, 24, 32, 48, 64` dp.
Sources: https://claude-design-skills.convoke.software/styles/material-design-3
and https://skills-rank.com/skill/wondelai/skills/refactoring-ui

- Screen margin: **24dp** (32dp on ≥1280dp-wide layouts). Never <16dp.
- Card internal padding: **20–24dp**; hero/music card 24–32dp.
- Gap inside a group: 8–12dp. Gap between groups/cards: **16–24dp**.
  Section separation: 32–48dp. If two gaps look equal, grouping is broken.
- Dock: fixed position per theme, identical order in every theme
  (Apps · Navigate · Music · Auto · CarPlay · Gauges · Settings-corner).
  Muscle memory beats novelty (Tesla caveat, §1).

Corner radii — M3 shape scale, concentric:
`4 (chips/small) · 8 · 12 (small cards) · 16 (cards) · 20–24 (hero widgets,
music/map) · 28 (sheets/dialogs) · pill (buttons, dock if floating)`.
Inner radius = outer radius − padding (e.g. 24dp card + 12dp padding → 12dp
album art). One radius family per screen; album art, map and car-photo masks
must match their container's family.
Source: https://agenticskills.vector-ai-lab.com/skills/material-design-3-compliance-reviewer/m3-type-shape-motion/

---

## 4. Typography (tokens)

One family. System sans is acceptable only if weights are used with discipline;
a bundled geometric/humanist sans (e.g. Inter/Outfit-class, OFL) is the single
cheapest premium upgrade — but weigh APK size + old-head-unit rendering.
Until then: `sans-serif` 400, `sans-serif-medium` 500, light **only** ≥36sp
(thin strokes vanish at 70–80cm and in sunlight).

| Role | Size | Weight | Tracking | Use |
|---|---|---|---|---|
| Display | 56–72sp | 300–400 | −0.01em | greeting name, clock (hero) |
| Headline | 34–40sp | 400–500 | 0 | welcome name on home, track title full player |
| Title | 24–28sp | 500 | 0 | widget values, song title on home card |
| Body | 18–20sp | 400 | 0 | secondary info, artist, date |
| Label | 14–16sp | 500 | +0.08–0.16em, uppercase | eyebrow labels ("WELCOME BACK", "NAVIGATE") |
| Caption | 13–14sp | 400 | 0 | parked screens only; never home-critical |

Rules:
- Max **3 sizes + 2 weights per screen**. Hierarchy jumps must be obvious
  (≥1.25×), never 15/16/17sp neighbours.
- **Tabular numerals** for clock, speed, RPM, timers, dB readouts — digits must
  not jitter as values change. (Roboto/system sans: enable tabular figures
  where available; otherwise fixed-width digit rendering in Canvas.)
- Line height: display 1.05–1.15, title 1.2, body 1.4–1.5.
- Eyebrow labels: uppercase + wide tracking + accent or muted colour, small —
  this is the "automotive" typographic signature (already partly present).
- Never translucent text; never pure-white `#FFFFFF` large areas at night;
  primary text `#F4F7FB`-class, secondary ≈60–70% luminance of primary,
  tertiary ≈45% — and verify ≥4.5:1 against the *actual* card fill.
Sources: https://agenticskills.vector-ai-lab.com/skills/material-design-3-compliance-reviewer/m3-type-shape-motion/
, https://skills-rank.com/skill/wondelai/skills/refactoring-ui
, https://developers.google.com/cars/design/design-foundations/visual-principles

---

## 5. Colour (tokens)

60-30-10: ~60% deep neutral background, ~30% tonal surfaces, ~10% accent +
content colour (car paint, album art, map). One accent at a time.

Dark themes (default; night polarity is mandatory):
- Background: near-black blue/graphite, **not** saturated navy everywhere —
  e.g. `#070B12 → #0B1220` vertical, saturation kept low so the car/art pop.
- Surface levels (tonal, M3-style): L0 bg, L1 card = white 6–8% over bg,
  L2 raised/dock = white 10–12%, L3 pressed/selected = accent 18–24% wash.
  Each level must be visibly distinct in a greyscale screenshot.
- Text: primary `#F4F7FB`, secondary `#A7B4C6`-class, tertiary `#6E7E94`-class
  (check 4.5:1 per surface).
- Accent: user-chosen seed; derive container/on-container/pressed tones from
  it. Accent appears on: primary button, live indicators, selected state,
  progress fill, DRL/ambient glow — **not** on every label and border.
- Semantic only: red = warning/redline, amber = caution, green = OK/connected.
  Gauges: one accent arc + semantic red zone; four differently-coloured
  gauges (cyan/red/orange/green) reads as a toy — restrict to accent + red.

Light theme (Studio): warm/cool off-white `#EEF2F7`-class, cards white,
shadows do the separation (§7), text `#101828`-class. Must auto-dim/switch
at night or warn — a full-white home at night fails the polarity rule.

Album-art colour (music): dominant colour extracted, darkened ×0.25–0.4,
gradient to background over top 60%; accent for progress/play derived from
vibrant cluster, contrast-checked. Crossfade 400ms on track change.
Sources: https://github.com/lintendo/axhub-make/blob/HEAD/client/src/themes/spotify-mobile/DESIGN.md
, https://theproductguy.in/blogs/image-dominant-color-design/
, https://claude-design-skills.convoke.software/styles/material-design-3

---

## 6. Glass, surfaces, elevation, shadow

Opacity by backdrop (no live blur — §1, 93% rule):
| Backdrop | Fill opacity | Treatment |
|---|---|---|
| Moving map / photo / video | **92–94%** solid tonal | hairline stroke white 10%, no blur |
| Static gradient + glow | 78–88% | + top inner highlight white 12%, 1dp |
| Floating dock/controls over hero | 82–90% | pill radius, soft shadow, accent only on selected |
| Sheets/dialogs | 96–100% | radius 28, strongest shadow |

Elevation (dark): tonal step first, shadow second. Two-part shadow, light from
above, shadow colour = darkened background hue:
- Card at rest: `0 1dp 2dp rgba(0,0,0,.35)` + `0 8dp 24dp rgba(0,0,0,.28)`
- Floating dock/widget: `0 2dp 4dp rgba(0,0,0,.4)` + `0 16dp 40dp rgba(0,0,0,.35)`
- Sheet/dialog: `0 4dp 8dp rgba(0,0,0,.45)` + `0 24dp 64dp rgba(0,0,0,.45)`
- Pressed: shadow shrinks + surface lightens 4% + scale 0.98 (see §9).
- Hairlines: 1dp, white 8–12% on dark / black 6–8% on light. A visible
  bright border on every card = cheap; border should be *felt*, not seen.
- Android implementation: `View.elevation` + `outlineProvider` for real
  shadows, or pre-rendered shadow drawables for Canvas cards on old GPUs.
  Flat `GradientDrawable` cards with a bright stroke and zero shadow (current
  `Ui.glass`) are the main "flat/cheap" tell — replace.
Sources: https://peixinyao.com/writing/93-percent-solid-instead-of-glass/
, https://skills-rank.com/skill/wondelai/skills/refactoring-ui
, https://agenticskills.vector-ai-lab.com/skills/material-design-3-compliance-reviewer/m3-type-shape-motion/

---

## 7. Iconography

- **No Unicode glyphs as icons** (`⚙ ▶ ⏮ ♪ AA CP` render in whatever font the
  head unit ships — inconsistent weight, baseline and style; letters "AA/CP"
  in tiles look like placeholders). Draw/vectorise one icon set.
- Grid 24×24dp, live area 20×20, **2dp stroke**, 2dp corner radius, square
  terminals (Material) *or* rounded terminals everywhere — pick one family.
  Rendered size: dock 28–32dp, widget primary 36–44dp, inline 24dp.
  Optical correction: play triangle nudged right ~1dp; circle icons Ø20 vs
  square 18×18 for equal optical weight.
- Style: outlined at rest, filled + accent when selected/active (fill axis
  pattern). Stroke weight matches adjacent text weight. Always pair dock
  icons with a 13–14sp label (car = no guessing).
- Android Auto / CarPlay tiles: use generic original glyphs (phone-projection
  / play-in-screen motif) + full text label "Android Auto" / "CarPlay" —
  never the brands' logos (trademark), never bare initials.
Sources: https://iconomatic.alexeyka.com/atlas/material/
, https://m3.material.io/styles/icons/applying-icons
, https://developers.google.com/cars/design/android-auto/design-system/sizing

---

## 8. Widget anatomy (home)

Every home widget, same skeleton (BMW live-widget + KPI anatomy):
```
┌──────────────────────────────┐
│ EYEBROW LABEL        [state] │  14sp tracked uppercase, muted; live dot/badge right
│ Value / Title                │  24–34sp, tabular if numeric, 1 line, ellipsize
│ Context line                 │  16–18sp secondary (artist, ETA, "connected")
│ [progress / mini-viz]        │  optional, 4dp track, accent fill
└──────────────────────────────┘   whole card tappable → its function; ≥76dp targets inside
```
- Max **4 widgets** on home (music, map/projection, vehicle, clock/greeting
  block). Unequal sizes: music and map larger than stats.
- Each widget defines 4 states at final size: live, empty ("Nothing playing —
  tap to choose music", with a real action), disconnected, loading skeleton.
  Empty state must still look designed — no blank half-screen, no
  "Map loads when online" placeholder art as the resting face.
- Status is shown, not implied: projection widget shows *which* is connected/
  available ("Android Auto ready", phone name if known) — a bare shortcut
  tile is not a widget.
Sources: https://www.eenewseurope.com/en/bmw-modernises-its-user-interface/
, https://noirbook.org/topics/dashboard-design
, https://pockethow.org/design/carplay/

---

## 9. Motion

| Interaction | Duration | Easing | Notes |
|---|---|---|---|
| Press feedback | 100–150ms | standard `cubic-bezier(0.2,0,0,1)` | scale 0.98 + surface lighten; release springs back |
| State change (play/pause, toggle) | 150–250ms | standard | icon morph/crossfade, no layout jump |
| Widget content change (track, stats) | 250–350ms | emphasised decelerate `cubic-bezier(0.05,0.7,0.1,1)` | fade + 8dp rise; art crossfade 400ms |
| Screen transition | 300–450ms | emphasised | shared-axis/fade-through; never lateral slide between dock destinations |
| Greeting sequence | logo 600ms → name 500ms → car light sweep 800ms → settle | decelerate | total ≤2.5s, skippable by tap, never blocks HOME |
| Gauge needle/arc | physics/spring, critically damped | — | no linear jumps; value text tabular |

- Motion conveys hierarchy/place (Apple depth), never decoration. Nothing on
  home loops/animates continuously except: subtle ambient glow breathing
  (very slow, optional), live visualizer while music plays, map position.
  Continuous animation while driving = distraction + GPU/battery cost.
- Respect reduced-motion / low-end hardware: if frame time suffers, cut
  animation before cutting type size or contrast.
Sources: https://agenticskills.vector-ai-lab.com/skills/material-design-3-compliance-reviewer/m3-type-shape-motion/
, https://imasters.com/design-ux/liquid-glass-forces-redesign-of-ios-apps-according-to-updated-hig

---

## 10. Car render presentation (the hero — make or break)

The car image is 55% of the premium judgement. Rules, in priority order:

1. **Angle:** 3/4 front view reads "showroom"; pure side profile reads
   "diagram/clipart". If 2D Canvas art stays, side profile must be executed
   like a studio side shot (below), and the user's own photo (QR upload)
   should be the promoted hero path.
2. **Light:** one large softbox from above — long specular highlight band
   along the shoulder/character line, darker lower body, bright roof edge.
   Paint = 4–5 stop vertical gradient (light top → saturated mid → dark sill)
   + subtle metallic flake noise at low alpha; never flat fill.
3. **Glass:** dark blue-grey gradient + one diagonal reflection streak;
   B/C pillars body-colour or black consistently; no flat navy polygons.
4. **Grounding:** elliptical contact shadow directly under tyres (darkest at
   contact patch, soft falloff), faint mirrored reflection fading by 30% of
   car height, horizon/floor line behind. A car floating on a gradient with
   a thin ellipse under it looks pasted.
5. **Details that sell scale:** wheel design with depth (dark barrel, machined
   spokes, hub), tyre sidewall shading, panel gaps as 1–2px dark lines at
   30–50% alpha (not black outlines), door handles, mirror with glass,
   DRL signature light strip + subtle bloom, tail-light bar. **No thick
   cartoon outlines anywhere.**
6. **Colour accuracy:** colour picker changes paint gradient stops, keeping
   highlight/shadow relationships — a red car must not be a silver car tinted.
7. **Photo mode:** uploaded photo gets a treatment — bottom fade mask into
   background, vignette, slight saturation/contrast grade, contact shadow —
   so a driveway photo still sits in the scene instead of a pasted rectangle.
   Background removal is *not* promised (no AI claim); the fade-mask treatment
   is the honest version.
8. **Silhouette honesty:** body style must match the named car class (a Micra
   is a hatchback; showing a long sedan silhouette labelled "Nissan Micra XV"
   breaks trust instantly). Proportions per body style: wheelbase, roofline,
   overhangs differ visibly between hatch/sedan/SUV/pickup.
Sources: https://videocue.io/looks/automotive-keyshot
, https://dubralex.com/projects/mercedes-amg-sls-configurator
, https://www.designkit.sh/getdesign/tesla

---

## 11. Music + equalizer specification (v1.1 target)

**Home music widget** (plays on home — zero layer):
album art 72–88dp radius 12–16 · title 24sp/1 line · artist 18sp ·
progress hairline with elapsed/remaining · prev/play/next ≥76dp targets,
play = filled accent circle 76–84dp · tap card → full player · long-press or
queue icon → song selection. Empty state: "Choose music" + recent/local
shortcut, designed, not "Nothing playing" grey text.

**Full player (landscape):** left 40% = large art (radius 20–24, soft shadow,
art-colour gradient background §5); right 60% = title 34sp, artist 20sp,
seek bar with times, transport row (shuffle · prev · **play 88dp** · next ·
repeat), source badge (Local / Spotify / …), EQ button. Song list: rows
≥76dp, art thumb 56dp, title 20sp + artist/duration 16sp, playing row =
accent wash + animated bars; search + folders/albums for local library;
shuffle/repeat persist.

**Equalizer screen/panel:** device-reported bands (typically 5) as vertical
sliders ≥76dp wide touch columns, Hz label under, dB readout above (tabular),
smooth curve through band points, preset chips row (Flat + device presets +
Bass/Vocal custom), BassBoost + Virtualizer sliders, preamp/master if DSP
allows, ON/OFF toggle, "Custom" state on manual move, persisted per output.
Scope label in UI: "Applies to DriveWelcome local playback".
Visualizer: real FFT bars/wave only for local playback (needs
`RECORD_AUDIO` for `Visualizer` on some devices — optional, off by default);
never fake-reactive bars presented as real.
Sources: https://github.com/lintendo/axhub-make/blob/HEAD/client/src/themes/spotify-mobile/DESIGN.md
, https://sonicsyncsail.com/featuresdoc/equalizerdoc/
, https://www.codingbihar.com/2025/09/androids-inbuilt-equalizer-in-jetpack.html
, https://audiobrowser.dev/guide/equalizer

---

## 12. Anti-patterns — what makes alhaj call it trash (banned list)

1. Unicode glyphs / letter tiles (`AA`, `CP`, `⚙`) as icons.
2. Flat grey cards, bright 1px borders, zero shadow, same size everywhere.
3. Cartoon car: flat fill, thick outlines, generic sedan for every car name.
4. Rainbow accents: 4 gauge colours, cyan label + cyan border + cyan icon +
   cyan button on one screen.
5. Placeholder faces: "Map loads when online", "Nothing playing", empty
   half-screens, permission banners as the resting UI.
6. Small text (≤14sp) for anything read while moving; light font weights at
   small sizes; proportional numerals jittering.
7. Live blur / heavy transparency over map or photo; translucent text.
8. Equal-weight everything: dock tiles as big as the music widget; settings
   as prominent as navigation.
9. Motion: linear tweens, >600ms transitions, looping decoration, greeting
   that blocks the home screen.
10. Fake features: EQ that doesn't change sound, visualizer not tied to audio,
    "AI render" claims, projection tile that doesn't show connection state.

## 13. Acceptance test for "premium" (screenshot review)

- Greyscale screenshot: hierarchy still obvious (hero → music/map → dock).
- Squint/2-second test at arm's length: greeting, clock, what's playing, and
  how to get to Auto/CarPlay are answerable.
- Every home target ≥76dp, gaps ≥16dp, no text <14sp, contrast ≥4.5:1 sampled.
- One accent visible; semantic colours only where meaningful.
- Car grounded (contact shadow + reflection), paint gradient, no outlines.
- Empty/disconnected states look designed at final size.
- Night: no large white areas; Studio Light auto-dims or switches.
