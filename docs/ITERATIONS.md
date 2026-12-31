# DriveWelcome premium iterations (v1.1.0)

User bar: compare vs Ignis, premium or trash, iterate until premium, car must
look like 3D render not cartoon, Nissan Micra model required, music player
beautiful with equalizer + song selection + plays on home, home widget with
CarPlay/Android Auto. Play Store submission HELD by user (2026-12-31).

## Loop 0 — audit (v1.0.0 screenshots)
Critique: flat cartoon car, AA/CP letter tiles, unicode glyph icons, flat
grey cards no depth, "Nothing playing / OBD not connected" resting home,
no equalizer, no shuffle/repeat/search, half-empty music screen, no motion.
Research: docs/DESIGN-RESEARCH.md. Comparison: docs/IGNIS-COMPARISON.md.

## Loop 1 — design system + home widgets
- Icons.kt: hand-drawn vector icon set (apps/nav/gauge/music/settings/play/
  pause/next/prev/eq/map/car/androidauto/carplay/bluetooth/phone/heart/
  search/shuffle/repeat/queue/clock/camera). No emoji/AA/CP letters.
- Ui.glass: gradient glass + hairline highlight; glassAccent hero variant;
  elevate() soft shadow; pressable() scale feedback; enterStagger() motion.
- Home: premium music widget (art, NOW PLAYING + animated EQ bars, progress
  bar, big accent play button, prev/next — controls local player or external
  session, tap opens full player); Phone Projection widget (Android Auto +
  CarPlay tiles both visible with Ready/Set-up status, tap launches);
  dock now vector icons + Equalizer entry; greeting staggered animation.

## Loop 2 — music player (ported OpenCluster engine, premium UI)
Library tabs songs/albums/artists/folders/favourites/recent, search, sort,
play-all/shuffle-all, now-playing (big art+glow+reflection, seek, shuffle,
repeat, queue, favourite, sleep timer), equalizer screen (audiofx bands +
10 presets, persisted), background service + notification + media session,
audio focus, resume, gapless preload. MusicEngine home-widget API.

## Loop 3 — car art v2 + Micra (first pass)
7 styles, shared 3D shading pipeline (metallic gradient, specular, env
bands, AO, detailed wheels, floor reflection), Micra added first in library,
default body style = micra, Micra preset in setup selects Micra model.
Critique of prototype: Micra roof dome + glasshouse too tall, hood too
long/low — still cartoonish, not K13 proportions. Sent back.

## Loop 4 — Micra proportions fix
Done (4 prototype rounds): root cause glass height = door height + cars 20%
too long. Micra L:H 2.50 (real K13 2.48), glass 35% of sill-to-roof, short
high hood, flat roof, steep hatch, thick C-pillar, wheels fill arches.
All 7 styles shortened + beltlines raised. Parent inspected micra-silver.png:
reads as tall stubby Micra hatch now; still stylized render-illustration,
not photoreal; headlight slightly eye-like, taillight blobby.

## Pending verification
Build/test/screenshot loops + signed v1.1.0 APK/AAB. NOTE: an execution-risk
check flagged project build content; building/testing awaits user approval
to proceed. Real-car only: Bluetooth OBD, wake greeting, projection launch.

## Loop 5 — build/test + visual critique (2026-12-31, user approved build/test)
Fixed Icons.kt trailing-lambda compile error; CoreTest 6->7 styles (Micra).
Smoke walk expanded to 38 screenshots: setup x5, home x3 themes, greeting,
settings top/middle/bottom, gauges, drawer (12 seeded apps), music library
songs/albums/drill/artists/folders/favourites/recent/now-playing/queue/EQ
(12 seeded songs), map, QR upload, OBD setup, projection picker, car photo,
scale 80/130, all 7 body styles. Critique fixes: car headlight eye-look ->
smoked swept housing, taillight flush wedge, metallic paint/outlines/wheels/
glass/ground shading; offline map finer/subtler; settings gear icon (was
sun-like); QR screen retry + Wi-Fi settings buttons; album-art placeholder
vivid deterministic gradients; drawer icon fallback initial tile.
Tests 29/29 pass. Signed v1.1.0 APK+AAB built (R8+lint vital). Play HELD.
Screenshots: play-store/screenshots-all/ + contact-sheet-all.png.
Remaining honest gaps: car is rich render-illustration not photoreal (QR photo
is photoreal path); drawer icons blank under Robolectric fake packages (real
device shows real icons); QR shot shows no-Wi-Fi state (no LAN in sandbox);
real-car only: OBD Bluetooth, wake greeting, projection launch, EQ audibility.

## Loop 6 — RADICAL redesign after user verdict "Trash" (v1.2.0, 2026-12-31)
Honest diagnosis of why v1.1 read as trash: (1) code-drawn car was a
cartoon illustration, not a Micra, not a render — the centrepiece failed;
(2) home was boxes competing for attention: projection card + map card on
top, music card + OBD strip + 5 dock boxes below, flat teal glass fills
everywhere, cartoon map placeholder; (3) greeting used the same cartoon;
(4) generic music player, chip-heavy library, EQ as a settings page
instead of a background visualizer; (5) gauges dumped as 4 equal dials;
(6) inconsistent icon/text sizes and spacing, cards where nothing needed
containing. Polish on a wrong structure could never read premium.
Fix: photoreal studio assets (Micra/sedan/SUV/coupe, 1280x720) as hero
everywhere via CarView — edge-fade DST_IN masks melt the photo into the
near-black background (no rectangle), dark rounded panel on Studio Light,
luminance-preserving colour tint for paint choices, QR photo still wins.
Home rebuilt clean: car full-bleed backdrop, small welcome/car top-left,
clock/date/tiny-OBD top-right, ONE slim bottom bar (music cluster,
Android Auto/CarPlay pills, icon actions), hairlines, negative space.
Greeting: full-bleed Micra, cinematic scrims, bottom-left typography.

## Loop 7 — user's detailed voice feedback applied (same v1.2.0)
- Equalizer = BACKGROUND design: animated spectrum visualizer behind
  now-playing (hero) and behind the home music bar; dances while playing,
  quiet skyline when paused. EQ sliders remain, secondary.
- Songs screen: chips gone — flat text tabs with accent underline, quiet
  Play all/Shuffle/Sort text actions, flat rows with hairlines and real
  spacing, bare icon buttons, modern rounded play/pause/prev/next icons.
- Gauges: designed instrument cluster — hero speed dial centre, RPM
  right, coolant/battery stacked left, dial faces with bezel ring/ticks,
  flat labelled readout strip (gear/fuel/load/throttle/intake).
- Cards removed: drawer grid open, picker rows flat, settings/setup
  groups flat, toggle rows flat, EQ panel flat, dock flat. Primary
  buttons white (not cyan bars); selected chips white.
- Tokens: light large titles, letter-spaced caps labels, consistent
  25dp icons / 44-52dp targets, hairline dividers, near-black palette
  matched to the car assets.
Self-critique passes: clock missing (wrap-width bug) found+fixed via
hierarchy dump; tab labels truncated fixed; setup preview roof-crop
fixed via crop cap; visualizer paused state raised from dots to skyline.
Tests 29/29. Signed v1.2.0 (code 3) APK+AAB, cert verified. Play HELD —
APK not final until alhaj approves screenshots.
Remaining honest gaps: visualizer is pseudo-spectrum (no mic/audio
permission), wagon/pickup reuse sedan/SUV assets, drawer icons blank
under Robolectric (real device shows real icons), QR shot no-Wi-Fi state,
real-car only: OBD Bluetooth, wake greeting, projection launch.

## Loop 8 — 16-critic jury fixes (v1.3.0, versionCode 3, 2026-12-31)
Full verdicts + response in docs/JURY.md. Alhaj direction applied exactly:
blob/aurora visualizer (no bars/lines anywhere), premium music, cluster
layout changed completely to direct numerals with small cute side readouts,
no gauges. Car Micra asset untouched, no new car models. Play HELD, no
push/submit.
- Home: telemetry rails flank shrunken car (left speed/RPM/gear, right
  coolant/battery/fuel cute pills), tabular numerals, `--` disconnected,
  warning colour only; glass dock cut to essentials (Apps/Navigate/Music/
  Settings, 30dp icons, 12.5sp labels), music + AA/CarPlay, no
  tap-to-set-up narration, cyan restraint; Studio full-bleed (inset card
  gone), Sport integrated telemetry not gauges.
- Now Playing: 3-4 artwork-coloured radial blobs drifting/pulsing, settle
  paused; 46sp title, one EQ icon, thicker seek, mesh artwork fallback
  with small initials. EQ: blobs dominant, frequency curve + glass nodes,
  preset dock, now-playing context strip.
- Cluster: typographic EV layout, giant speed, coolant/voltage pills,
  direct RPM + gear, bottom strip, small DEMO pill; GaugeView deleted.
- Library: queue side sheet pushes/clips (P0 overlap fixed), albums grid,
  artists grid, restrained tiles + correct initials, pluralization,
  bigger rows/targets, glass mini-player + progress, Play all pill.
- Settings/Setup: two-column identity, flat glass, uniform-radius
  selection, real switches, named paint/accent swatches, miniature-home
  layout previews, permission icons, accent primaries (white demoted).
- Drawer/Map/QR/OBD/Picker: 64dp icons + distinct-hue fallbacks, no
  package names, Suggested + grid picker, OBD 3-step + switch, QR
  two-column card + typed-URL fallback + no-Wi-Fi placeholder, map
  dark wash + search/speed/compass/Allow-location, fake pin/label gone,
  real OSM tiles seeded in screenshot test, bounded tile executor +
  inline cached-tile decode.
- System: DwTokens (12sp floor enforced, tabular numerals, 36dp margins,
  52dp targets, motion tokens), bolder icons, pressable + crossfades.
Self-critique iterations from screenshots: seek-bar block fixed, gear
oval -> rounded rect, EQ grid/node contrast, artist tiles centred,
QR void placeholder, full-width primary buttons constrained, map paint
alpha leak fixed, tile-thread native crash fixed via bounded executor.
Tests 29/29 (14 core + 14 QR + smoke walk, 38 screenshots).
Signed v1.3.0 APK+AAB. Play HELD.
Remaining honest gaps: map tiles render near-black under Robolectric
native graphics (seeded real tiles decode/draw but come out black in the
harness; dark wash + chrome verified, real-device tile rendering not
re-verified this loop); artist circular clip shows square in Robolectric
(clipToOutline is device-side); drawer/picker real icons blank under
Robolectric fake packages (fallback tiles shown); QR shot is no-Wi-Fi
state; blob visualizer is pseudo-audio (no mic permission); real-car
only: OBD Bluetooth, wake greeting, projection launch, EQ audibility.

## Loop 9 — final approver reject fixes (v1.3.1, versionCode 4, 2026-12-31)
Approver rejected v1.3.0 at 6/10; full reject list + per-item response
in docs/JURY.md. Car Micra asset untouched. Play HELD, no push.
- Map root cause: tiles were looked up but never drawn. Now real OSM
  tiles draw through a night-map colour matrix; offline fallback =
  styled dark streets + route ribbon + pin; puck always; screenshot
  seeds real Pune tiles + GPS fix.
- Drawer/picker: generated premium app-icon tiles (gradient squircle
  + category glyph) replace letter initials; real icons preferred.
- Seeds: demo numeric telemetry on all homes, music playing,
  projection Ready (seeded AA/CarPlay apps picked), GPS fix.
  Empty states: dim "—", "Not connected", elegant music copy.
- Home: one telemetry language both rails (tick+label+numeral+
  hairline, no pills/cards), full-bleed car behind rails, opaque
  dock, blob aurora with top fade (no rectangle band).
- Aurora vibrant: 5 glowing blobs + hot cores, artwork colours
  boosted; generated sleeves = saturated jewel motifs, no initials.
- Music clipping fixed (rows/albums/artists/queue/picker/scale-130).
- Cluster: aurora-filled, bare blocks, 196sp speed, quiet outline
  "Demo data" pill, no dials. EQ: curated 6 presets, flat centred.
- Swatches curated + named (6 accents, 8 paints; setup named too).
- Studio: full-bleed, charcoal lift + background scrims, no box.
Self-critique iterations: blob rectangle band -> top fade + opaque
dock; Studio rectangle -> full-bleed + scrims (then narrowed so the
car keeps contrast); NP/EQ over-saturation -> toned alpha; dark
sleeve -> pop-to-mid gradient; picker Suggested missed gearhead ->
hint fixed; OBD setup void -> live preview strip + Open cluster.
Tests 29/29 (14 core + 14 QR + smoke walk, 38 screenshots re-rendered
+ contact sheet). Signed v1.3.1 APK+AAB, apksigner verified. Play HELD.
Remaining honest gaps: artist circular clip shows square under
Robolectric (device-side clip); QR shot is no-Wi-Fi state (no LAN in
sandbox); blob visualizer is pseudo-audio (no mic permission);
generated icon tiles only appear when an app has no usable icon;
real-car only: OBD Bluetooth, wake greeting, projection launch,
EQ audibility. Not final — fresh approver + alhaj verdict pending.

## Loop 10 — fresh approver reject fixes (v1.3.2, versionCode 5, 2026-12-31)
Approver rejected v1.3.1 at 7.5/10; full per-item response in
docs/JURY.md. Micra asset untouched. Play HELD, no push.
- Sport identity: racing-red home accent, floor pool + horizon,
  heavier telemetry, MIDNIGHT SPORT tag. Theme diffs measured:
  Aurora↔Sport 14.4%, Aurora↔Studio 98.1%, Sport↔Studio 98.4%
  (was 0.26% Aurora↔Sport).
- Scale root-cause fix: density+fontScale double-scaling removed;
  dock reflows at 130% (secondary labels drop, never dots); car +
  type floor scale proportionally at 80%.
- Blob visualizer rebuilt: morphing multi-hue mini-aurora in
  dock/rows/queue; full-screen blobs orbit Now Playing artwork.
- Real pickup + wagon photoreal renders generated (same studio
  style); per-body car width + rail scrims end telemetry collisions.
- Music: borderless square-art gallery grid, centred short lists
  with larger rows, NP centred/vibrant/consistent discs, queue
  padding+fade, EQ edge-faded curve + aligned labels + text-tab
  presets + no song card.
- Map solid scrims + place name; drawer distributed + recognisable
  brand icons; picker borderless; settings mini-home renders +
  metallic chips + muted swatches; setup centred/greeting-with-car/
  5 chips/no Back on step 1; OBD always-present adapter area, one
  primary action; QR seeded real code + designed offline state.
Self-critique iterations from screenshots: recent-list top clipping
(row tiers), album/artist second-row label clipping (art sizes),
greeting sound-row overflow (preview height + one row), NP bottom
void (larger art/title, centred sleeve), home aurora rainbow
restraint (3 colours).
Tests 29/29 (14 core + 14 QR + smoke walk, 38 screenshots
re-rendered + contact sheets self-inspected). Signed v1.3.2
APK+AAB, apksigner verified. Play HELD.
Remaining honest gaps: artist circular clip square under
Robolectric; blob pseudo-audio; generated icons only when no real
icon; real-car only items as in JURY.md. Not final — fresh
approver + alhaj verdict pending.

## Loop 11 — fresh approver reject fixes (v1.3.3, versionCode 6, 2026-12-31)
Approver rejected v1.3.2 at 7.6/10; full per-item response in
docs/JURY.md. Micra asset + Home Aurora/Greeting unchanged.
Play HELD, no push.
- Queue reflow (no clipping/half controls), QR integer modules +
  stacked status + no card, distinct generated hatchback render,
  coupe/SUV normalised to silver/black, body-name seeds match.
- Whole-layout themes for real: Sport bottom telemetry strip + 96sp
  speed + action-row dock; Studio left rail + telemetry row.
  Diffs: Aurora↔Sport 50.3%, Aurora↔Studio 96.6%, Sport↔Studio 97.5%.
- One visualizer per screen (mini blobs deleted); wide ambient dock
  strip; NP balanced column + labelled secondaries + up-next strip.
- Music hero drill header, top-anchored lists, folder glyph/path,
  two-line album subs, subdued 6-motif generated art, circular
  artists + rounded art clipped in onDraw.
- Hairline rows replace card stacks (permissions/OBD/shortcuts/
  toggles); flat paint chips; real mini-home theme previews;
  scale-130 labels kept; EQ dark backdrop; map/QR/cluster P2s.
Self-critique: dock-strip bounds, magenta home wash, queue pill
overflow, logo-preview overlap — all fixed and re-rendered.
Tests 29/29, 38 screenshots + contact sheet. Signed v1.3.3 APK+AAB.
Not final — fresh approver + alhaj verdict pending.

## Loop 12 — fresh approver reject fixes (v1.3.4, versionCode 7, 2026-12-31)
Approver rejected v1.3.3 at 7.7/10; full per-item response in
docs/JURY.md. Micra asset untouched. Play HELD, no push.
- Studio re-graded full-bleed light (no grey rectangle), telemetry
  in one frosted surface, rail-only projection, pale floor.
- Discrete blob orbs behind the car; NP orbs visible; common body
  grade + shared floor/horizon in code for all seven bodies.
- Music: two grid rows fit above mini-player, queue fade/padding,
  stable EQ chip, one Up-next, 16x12 generated art, folder family,
  drill hero + watermark, mini-player Up-next middle.
- Wing automotive redraw, uniform logo tiles, initials deduped;
  drawer 7-col fill, picker search + consistent selection;
  settings previews real glyphs; swatches one definition; dock
  one icon+label language; scale-130 car cap.
- Setup fits 720p, toggles beside labels, compact Allow, QR soft
  card, OBD action inside state, map labels recede + pill speed.
Self-critique: studio roof overlap + grey pool, hidden home
blobs, drill watermark edge, drawer void — fixed, re-rendered.
Tests 29/29, 38 screenshots + contact sheet. Signed v1.3.4 APK+AAB.
Not final — fresh approver + alhaj verdict pending.

## Loop 13 — approver reject fixes (v1.3.5, versionCode 8, 2026-12-31)
Approver rejected v1.3.4 at 7.4/10; full per-item response in
docs/JURY.md. Micra asset untouched. Play HELD, no push.
- Dock ready-dot + content height, full labels at 80/100/130.
- Backdrop-keyed car in code; saturated teal/violet/amber orbs
  behind silhouette; Sport red accents, no slab; Studio opaque
  photoreal, typographic telemetry, even rail.
- Music watermark removed; monogram-only generated art, solid
  folders; queue whole rows, single UP NEXT; progress in frame.
- Settings WYSIWYG previews, saturated swatches (paint-alpha
  root cause), right-aligned toggles, section-aligned stills.
- Wing badge redraw, uniform logo scale; setup suggestions wrap,
  hero crop cap; drawer denser; picker clean rows; map POI
  receded; cluster RPM segment bar; EQ dB grid.
Self-critique: 4 rounds, all 38 screenshots inspected full-size
for clipping each round — orb tone, mask fringe/floor bands,
hero slicing, alpha-leak translucency fixed and re-rendered.
Tests 29/29, 38 screenshots + contact sheet. Signed v1.3.5
APK+AAB, apksigner verified. Not final — approver + alhaj
verdict pending.

## Loop 14 — approver reject fixes (v1.3.6, versionCode 9, 2026-12-31)
Approver rejected v1.3.5 at 7.2/10, critical keying regression.
- Keying deleted; intact photoreal hero + blurred backdrop extension
  + outer scrims; all 7 bodies zoom-verified intact.
- Aurora ribbons teal/violet, Sport black/red edge, Studio graphite.
- Whole-layout display scale; dock full-width progress; Apex logo.
- Music folders rows, designed monogram, queue/EQ/NP fixes.
- Map declutter, picker/drawer, gauges segments, setup/settings.
Self-critique: 3 screenshot rounds, all 38 inspected each round —
photo rectangle bands -> backdrop extension -> ghosting -> blurred
extension; setup footer fit; sport ribbon strength.
Tests 29/29, 38 screenshots + contact sheet. Signed v1.3.6 APK+AAB,
apksigner verified. Play HELD, no push. Not final — approver +
alhaj verdict pending.

## v1.3.7 (versionCode 10) — 2026-12-31
Approver rejected v1.3.6 at 7.6/10; all 8 groups addressed (see JURY.md):
clipping, feathered/graded car plates, ribbon aurora + Sport red floor +
Studio composition, typographic music art + queue/EQ cleanup, hairline
settings/OBD + matte swatches, map POI suppression + heading puck,
display type/icon/logo coherence, drawer/picker/scale/gauges/greeting/
setup fixes. Two visual rounds (ribbon striping, studio overlap, cover
crop, coupe floor, Sport teal horizon) iterated from screenshots.
Tests 29/29, 38 screenshots + contact sheet zoom-inspected. Signed
DriveWelcome-v1.3.7.apk/.aab in play-store/. Play HELD, no push,
Micra asset intact. Not final — approver + alhaj verdict pending.

## v1.3.8 (versionCode 11) — 2026-12-31
Approver rejected v1.3.7 at 8.0/10; all 7 groups addressed in code (see JURY.md). Build/test/screenshot verification pending explicit go-ahead after build-helper security flag. Play HELD, no push, Micra asset intact.

## v1.3.8 built (2027-01-01)
Compile fix, tests 29/29, 38 screenshots, signed APK/AAB.
Fresh approver REJECT 7.6/10. v1.3.9 fix blocked pending fresh
explicit execution-risk confirmation. Play HELD.

## v1.3.9 (versionCode 12) — 2027-01-01
Approver rejected v1.3.8 at 7.6/10; resumed interrupted builder work,
audited state, completed A–E (see JURY.md): jury P0/P1 fixes, OBD
wake-from-sleep auto-reconnect + tests, home map/projection card
restored with car rebalanced, brand-aware startup (18 makes, Hyundai
Creta greeting shot), make-your-own-render prompt flow, iMotor
projection mapping + 2-step activity picker + long-press app options.
Tests 38/38, 42 screenshots + contact sheet, signed APK/AAB in
play-store/. Play HELD, no push, Micra asset unchanged. Not final.

## v1.4.0 (2027-01-01) — jury 7.7/10 REJECT response
Separable zero-at-edge feather mask + backdrop lift + matched
glow (plate seams), global scroll fading edges/insets + 8
clipping fixes, slate map matrix + low-pass/classification
label crush, crisp geometric album art, preview/picker/drawer/
drill/OBD/copy P1s, .AndroidAuto auto-select proven in 15b.
Tests 38/38, 42 screenshots + contact sheet, signed APK/AAB
vCode13 in play-store/. Play HELD, no push, Micra md5
unchanged. Not final: fresh approver + alhaj + real-car test.

## v1.4.1 (versionCode 14) — 2027-01-01
Approver rejected v1.4.0 at 7.9/10; alhaj approved the loop.
P0 root fixes: plate backdrop field-matched to the glow field
+ de-AA'd mask + aurora over plate (rectangle seams), pill
radius 16dp < chip h/2 (flat-cut chip arcs), settings-bottom/
render-prompt clipping, map palette classifier (labels/POI
gone, roads brightest). P1: drawer 5x3, drill meta column,
folder glyph scrim, artist art variety, settings previews,
scale-80/130, gauges RPM label, NP discs, OBD demo numerals.
Tests 38/38, 42 screenshots + contact sheet, signed APK/AAB
vCode14 in play-store/. Play HELD, no push, Micra md5
unchanged. Not final: fresh approver + alhaj + real-car test.

## v1.4.2 (versionCode 15) — 2027-01-01
Approver rejected v1.4.1 at 8.1/10; alhaj approved the loop.
P0 root fixes: fixed-height chips + non-baseline non-clipping
rows (flat-cut top corners), stitched-mosaic map blur/classify/
despeckle (tile seams/offset/chunky/dots/ghost), view-edge
feather intersected into inset plate mask + feathered shadow/
pool + stronger photo field-match (straight inset edges).
P1: settings-bottom label whole, drill meta deduped into fact
grid, artist art hash-mix + monogram, settings previews,
NP discs, solid folder glyph, scale-80 void, amber muted.
Tests 38/38, 42 screenshots + contact sheet, signed APK/AAB
vCode15 in play-store/. Play HELD, no push, Micra md5
unchanged. Not final: fresh approver + alhaj + real-car test.
