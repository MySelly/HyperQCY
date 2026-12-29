# HyperQCY

**English** · [Türkçe](README.tr.md)

[![CI](https://github.com/MySelly/HyperQCY/actions/workflows/ci.yml/badge.svg)](https://github.com/MySelly/HyperQCY/actions/workflows/ci.yml)

An unofficial, Kotlin-only Android app for controlling QCY headphones. It speaks the
headset's Bluetooth LE protocol directly — no QCY account, no analytics, no ads.

> **Status: feature-complete for the headset protocol, limited on-device validation.**
> Every control the official QCY app 4.0.7 sends over a documented command is implemented
> for A001, and the JieLi RCSP path covers the settings it exposes. A row appears only after
> the connected headset reports the corresponding setting. The JieLi path in particular still
> needs validation on real hardware.

## Scope

HyperQCY contains the headphone controls and what the phone can add to them. There is no account
and no server: everything the app stores stays on the phone.

Controls, each shown only where the headset reports it:

- **Status** — battery of both earbuds / headband and the charging case, firmware version
- **Noise** — ANC / transparency / off, cancellation level and settings, AI noise cancellation
  (state, saved profiles, preview), environmental adaptation (Off/Weak/Medium/Strong),
  wind-noise reduction, focus mode
- **Sound** — parametric equaliser (v1 and v2 data, per-ear bands, custom bands, preset count)
  and, on models whose panel defines no parametric EQ (the T13 ANC among them), the JieLi SDK
  ten-band graphic equaliser with presets and a custom curve, **community EQ sharing**
  (export/import an `HQE1-` code that
  carries only the equaliser, converted to whichever equaliser the receiving headset reports),
  **AutoEQ correction profiles** fitted to whichever equaliser the headset reports,
  music mode (including the T13 ANC's), spatial audio and its panel-defined mode, play mode,
  balance, volume, hearing health
- **Controls** — touch mapping for single/double/triple/long presses on both earbuds, head
  gestures, touch check, touch controls on/off switch, auto play/pause
- **Detection** — wear detection, in-ear detection and sensitivity, earbuds fitting check
- **Modes** — game mode (with tip settings; on the H3S the second option is Game sound effect
  and toggling game mode restarts the headset) / low-latency audio, sleep mode, monitor
- **Connectivity** — LDAC, multipoint, pairing name, paired phones, low-latency codec toggle
- **Hardware** — LED indicator, light effect, case light / find-my-earbuds flash, prompt volume,
  voice prompt language (English/Chinese), auto power off, standby
- **Alarms** — on-headset alarms with time sync
- **Housekeeping** — factory reset, clear pairing, reset to defaults

Intentionally absent, because they are store/account services or proprietary transfers rather
than headset controls: the QCY shop, account and login, community/social features, firmware
update, voice-prompt pack download, local-music upload (proprietary `.bin` over a closed SPP
protocol), and any setting that exists only in QCY's server-side control panel. Panel-defined
selectors that do reach the headset (space-audio mode, play mode) are exposed with raw device
values because no label table exists in the app.

Community: The maintainer's Telegram account <https://t.me/mysellysenpai> and the help chat
<https://t.me/mysellyschat>. Both are linked from **About → Community**.

Target devices: **QCY T13 ANC**, **QCY H3 ANC** and **QCY H3S**. The T13 ANC and H3S are
driven over JieLi RCSP (service `A002`); other QCY models that expose the same A001 GATT
service will likely work as well.

## Design

```
app                 Compose UI and screen state, no protocol or GATT code
ui/designsystem     the design-system facade and translations; the only module that knows the UI kit
core/protocol       pure Kotlin framing, commands and models, with unit tests
core/bluetooth      scanning, GATT connection and a high-level device session
```

A connected headset has four tabs: **Headset**, **Sound**, **Controls** and **Settings**. The
first is built around a drawing of the headset inside a battery gauge, whose light and sound
waves follow the noise mode, with the whole of noise control below it: mode, scene, strength and
monitor. **Sound** shows the presets as small curves; the large curve below follows the finger
while a band is moved, and the headset is written to once, on release. Everything else is a row
with its current value at the end, so most settings can be read without opening a page. A control
the headset does not report is not drawn.

Text is set in [Manrope](https://github.com/googlefonts/manrope), under the SIL Open Font License;
its licence text is in the app's assets.

Screens use a small design-system facade (`ui/designsystem`) rather than a component family
directly. The facade forwards to the [ZeroUI](https://github.com/yukonga/ZeroUI) kit, which
renders either Miuix (HyperOS-style) or Material 3; **Appearance** switches between them at
runtime. That page also carries the rest of the look: system/light/dark and pure black,
dynamic colour, accent colour and palette style, advanced material (frosted glass, liquid glass
and HyperOS glass, with glass intensity), interface scale, list density, title bar and its
blur, squircle corners, elastic scroll, dialog placement, motion and page transitions, haptics
and the display refresh rate, which is applied to the window. Liquid glass also covers sliders,
and the equaliser bands use a side-by-side vertical slider board. Every choice is remembered,
and **Share appearance** / **Apply a code** / **Reset appearance** move the look between
installs. Navigation supports predictive back — the previous page shows under the gesture — and
remembers the scroll position when returning to a page. Conflicting audio combinations
(LDAC/Multipoint, Spatial audio/LDAC) warn before being enabled. Both component families are
published from the same kit, so screens stay free of either component API.

**Demo mode** opens from the Bluetooth picker and walks the whole settings tree with sample
QCY H3S data and no Bluetooth. Toggles, sliders, EQ presets, alarms and pairing actions edit
local-only state, while appearance and language changes apply to the real app. The launcher icon
is a day/night-adaptive monochrome QCY logo.

UI strings are keyed by their English source text and translated at the facade, so an
untranslated literal simply falls back to English. **About → Language** offers System, English
and Türkçe.

There is no search field on the device picker: the list is short and refreshes as
advertisements arrive, so it stays scannable without one.

Minimum Android version is 15 (API 35).

## Protocol

QCY's in-house "A001" stack frames commands as:

```
FF <len> <cmdId> <payloadLen> <payload...> [<cmdId> <payloadLen> <payload...>]...
```

`<len>` counts the bytes after it. There is no checksum and no encryption on this path.
Battery notifications are unframed: three bytes (left, right, case), bit 7 of each byte is
the charging flag.

JieLi-based headsets (including the T13 ANC) expose no A001 service. They are driven over
JieLi RCSP instead: frames are `FE DC BA <flags> <opcode> <len> <body> EF`, carried on
service `A002` (write `00000001`, notify `00000002`). QCY's own settings ride on the
`CUSTOM` opcode (255) as `[cmd][len][data…]`, with reads requested as `FE 01 <cmd>`.
Older firmware instead exposes state through ADV info attributes (`GET/SET_ADV_INFO`):
battery is type 0, the device name type 1, the button map type 2, game mode type 5 (1 off,
2 on), sleep/touch enable type 10 (2 on, 1 off), the current noise mode type 11 (`mode`, then
min/max/current gain) and balance type 12 (`0x32` = centre). Attributes are packed as
`[len = data.size + 1][type][data…]`. Noise values are mapped per model: generic firmware uses
0 off / 1 ANC / 2 transparency / 3 adaptive ANC, while the T13 ANC family uses `0x41` ANC,
3 transparency and 2 off, matching the headset's own numbering (including the off state it
enters automatically when only one earbud is worn).

The identifiers and command semantics were derived from the publicly distributed QCY
Android app (version 4.0.7) and, for the H3S panel, QCY Audio 1.2.3, and are documented in
`core/protocol`. The app uses command 32 and 34 for v1/v2 parametric EQ data, command 43 for
new JieLi touch mappings, command 16 for the touch-controls on/off switch (1 on, 2 off on new
JieLi firmware; ADV type 10 on older firmware), command 25 for voice prompt language (`JL00`
English, `JL01` Chinese; `WQ00`/`WQ01` also accepted on read), command 74 for the game-mode
config blob `[enabled, tipEnabled]`, command 50 for environment adaptation, and ADV-info
type 2 on older JieLi firmware. Game mode on old JieLi firmware goes through ADV type 5; the T13
ANC exposes both music mode (command 46) and game mode. Models without a panel-defined
parametric EQ keep their curve in the JieLi SDK equaliser instead, which the app reads and
writes on `GET_SYS_INFO` / `SET_SYS_INFO` (opcodes 7/8): the read body is `FF 00 00 00 10`,
the write and report body is `FF 0C 04 <mode> <ten signed dB gains>`, `-1` selects the user
curve and a preset index sends `0x7F` for every band. On A001, button functions are
unframed (button id, function id) pairs on characteristic `0000000D`; firmware that lacks it
uses one characteristic per gesture (`00000001`…`0000000A`) holding a single function byte,
both readable and writable. Space-audio mode (command 91) and play mode (command 55) are
single-byte values whose meaning the headset's control panel defines.

**AutoEQ.** Sound → AutoEQ bundles AutoEq's published parametric correction curves for QCY
models (`core/protocol/…/autoeq`). The app evaluates the profile's biquad chain with AutoEq's own
filter formulas and magnitude equation at 48 kHz, then samples the result at the bands the
connected headset reports — the ten SDK graphic-equaliser bands, or the parametric bands from a
command 32/34 report — and writes it as a user curve. Loud corrections are shifted down as a
group so the fit keeps its shape inside the device's ±8 dB (graphic) or ±12.7 dB (parametric)
range. The matching model is preselected from the device name, preferring its ANC-on variant;
any other profile can be picked manually. Applying a profile saves it for that headset, keyed
by its control endpoint, and the app reapplies it shortly after every reconnect; a manual
equaliser change or **Remove saved profile** clears it again. The curve data is AutoEq
(https://github.com/jaakkopasanen/AutoEq, MIT); each profile names its measurement collection.

**Panel-derived equaliser data.** A selected preset is reported by index only — the SDK
equaliser answers filler gains — so Sound also draws each preset's curve from the vendor control
panels' `sys_eq` tables (`EqPanelPresets`, captured 2026-11-24 for the H3 and T13 ANC). Those
tables also seed the band sliders while a preset is selected, so the first manual edit starts
from the preset's shape instead of a flat curve. On the H3, whose panel exposes a ten-band
55 Hz – 22 kHz parametric grid while most presets report seven bands, **Panel layout → Use the
10-band parametric curve** refits the reported curve onto the panel grid (Gauss–Seidel passes
against the target response) so every panel band is editable. Balance uses the vendor's 0–100
percentage scale with 50 centred; the touch picker lists only the functions the model's panel
offers (H3: ids 0–7; T13 ANC: ids 0–7 plus `0A`, shown as "ANC mode").

The H3S panel (captured 2026-12-15) widened that model handling: its ANC scenes are
Adaptive/Outdoor/Commuting/Indoor/Anti-wind with `Indoor` and `Outdoor` on the ids the H3 uses
for `Noisy` and `Indoor`, its parametric presets are Default, Pop, Bass, Rock, Soft and
Classic (1–6), Spatial Sound (10), Soft Dive (15), Original Sound Enhancement (16) and Pure
Vocal (17), plus Custom (8), with per-band filter types (peaking, low/high shelf) and the
panel's master gain (-4 dB). The QCY Audio 1.2.3 panel file carries a different curve set that
the H3S firmware does not match, so the firmware-matching table stays. Its balance lives in
ADV attribute 12 (`0x32` = centre) while
command 22 stays silent. The H3S also adds a **Touch controls** switch, **Game sound effect**
as the second Game mode option (toggling game mode restarts the headset automatically),
**Prompt language** (English/Chinese) and environment adaptation levels
Off/Weak/Medium/Strong. The H3S also names itself only after connecting (ADV attribute 1), so
model-specific tables are keyed off that reported name, not the scan result. Command 31 is
exposed as **Power off after disconnect** (5/10/30/60 minutes or off).

**Community EQ sharing.** Sound → Community exports the current equaliser as an `HQE1-`
URL-safe Base64 code and imports a friend's code. The payload carries only the curve — model
label, kind (parametric or graphic), master gain and bands — never noise, button, game or other
headset settings. On import the curve is fitted to whatever equaliser the connected headset
reports: parametric headsets get the exact bands (a graphic curve is sampled onto their
frequencies), and the SDK graphic equaliser gets ten octave-band gains resampled from the
response, shifted down as a group if it exceeds the headset's gain limit. Importing replaces
the current curve and clears a saved AutoEQ profile.

## Building

Requirements: JDK 21 and an Android SDK with API 37.2 installed.

Dependencies resolve without any local publishing step: Miuix comes from Maven Central
(`top.yukonga.miuix.kmp`, 0.9.5-rc05) and the ZeroUI kit, which is not published, is vendored under
`libs/m2` as a small Maven repository that `settings.gradle.kts` reads. CI builds the same way.

Build the HyperQCY APK:

```sh
./gradlew :app:assembleDebug
```

If Gradle is memory-starved on a low-RAM machine:

```sh
./gradlew :app:assembleDebug --max-workers=2 -Dorg.gradle.jvmargs=-Xmx2g
```

The APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

Release builds use the same code path and keep R8 off, which keeps them easy to inspect.
Create a gitignored `keystore.properties` in the repository root to sign with your own key:

```properties
storeFile=/absolute/path/to/hyperqcy.jks
storePassword=…
keyAlias=hyperqcy
keyPassword=…
```

```sh
./gradlew :app:assembleRelease
```

Without `keystore.properties` the release build is signed with the debug key, which is enough
for sharing test builds. The APK is written to
`app/build/outputs/apk/release/app-release.apk`.

**Staying connected in the background.** A headset session lives in the app process, and Android
caches and then kills a backgrounded process within minutes — taking the GATT link and the
pushed button/ANC reports with it. While a session is open the
app therefore runs a `connectedDevice` foreground service
(`ConnectionKeepAliveService`) with a single low-importance, silent notification naming the
headset. It starts on connect, stays up while a dropped link is being reopened, and stops on
disconnect or once reconnecting has given up, so it is never
a permanent daemon — with no session open there is no notification and no service.

**When the headset does not answer.** Each connection attempt has a time limit, and a silent
headset is tried in three ways, then through its companion endpoint when one is advertised. That
can take about a minute; **Cancel connection** on the device list stops it at any point. A link
that drops during a session is reopened up to three times, after which the saved AutoEQ curve and
the per-device automations below are applied again.

**Phone features.** Four automations run in the app rather than the headset, so they work on
every supported model, including ones whose firmware has no equivalent (the H3 has no sleep
mode command, for instance). They are configured per device under **Phone features**:

- **Sleep timer** — after a chosen number of minutes with no audio playing
  (`AudioManager.isMusicActive`), the app closes the session. The headset then powers itself
  down under its own idle rule, so this is a safe stand-in for firmware sleep mode.
- **Noise schedule** — a daily window (which may cross midnight) during which the app writes
  one noise mode, and another outside it. Modes are re-applied only at the window edges, so the
  headset is never written to on every tick.
- **Low battery alert** — one notification per low-battery episode, with 5 % hysteresis so it
  does not repeat on every battery report. Requires the notification permission, which the app
  asks for when the alert or the sleep timer is turned on.
- **Per-device profile** — saves the current noise mode, ANC strength and equaliser preset and
  rewrites them after every connect and automatic reconnect. Only what the model actually reports is stored; a headset
  with no parametric EQ saves its SDK graphic-equaliser preset instead.

Automation state is keyed by the control endpoint, so a T13 and an H3 keep separate settings.
The engine lives with the session and stops on disconnect; the stored configuration is kept for
the next connection.

**On this phone.** These also run in the app and are shared by all headsets:

- **Notification** — while a session is open it shows the battery and the time left, with buttons
  for noise cancellation, transparency and off.
- **Quick Settings tile and widget** — the tile steps through the three noise modes; the widget
  shows the battery and switches the mode. Both can be added from **On this phone**.
- **Connect by itself** — links one headset as an Android companion device, so the system starts
  HyperQCY when it connects to the phone. HyperOS also needs autostart allowed and the battery
  restriction lifted.
- **Stay connected in the background** — keeps the session after the app is swiped away.
- **App profiles** — a noise mode, game mode and equaliser curve for as long as a chosen app is
  on screen, then back to what was set before unless you changed it yourself. Needs Android's
  usage access, which only you can grant; the app on screen is checked and never recorded.
- **Battery history** — the last 24 hours, the time left at the current drain, and how long a full
  charge lasted each month, which shows the battery wearing. The estimates need some listening
  time first.
- **My curves** — up to 50 equaliser curves saved under your own names. A curve is converted when
  it is applied, so one saved on a parametric headset also works on a graphic one.
- **Remember the last place** — off by default. Saves where the phone was when the connection
  ended, to help find a lost headset. Only the latest place is kept, and turning it off deletes it.
- **Backup** — all settings in one text file: appearance, automations, curves, sound settings, scenes
  and app profiles.
  The battery history and the last place are left out.

**Your sound.** These live under **Sound** and change what the headset plays:

- **Edit bands** — frequency, width (Q) and filter type of each parametric band, up to ten bands.
  Only on headsets with a parametric equaliser (H3 and H3S, not the T13 ANC).
- **Tone** — bass, vocal and treble on top of the current curve, ±6 dB. The overall level comes
  down by as much as the loudest boost, so nothing clips.
- **Fuller sound at low volume** — raises bass and treble a little below about 60 % of the phone's
  volume.
- **Curve for each mode** — a saved curve for noise cancelling, transparency and off, switched with
  the mode while HyperQCY is connected.
- **Compare curves** — one tap between two curves at matched loudness; the louder one is turned down.
- **Hearing test** — plays tones from 125 Hz to 12.5 kHz and makes a curve from the quietest ones
  you hear. It is not a medical test: it shows what you hear less of with this headset. The volume
  and the equaliser are put back afterwards.

On the H3S the app never replaces Spatial Sound by itself, because leaving it restarts the headset.

**Scenes, calls and walks.**

- **Scenes** — noise mode, curve, game mode and touch controls in one tap from the headset's page.
  Sleep, Commute, Gaming and Meeting are there to start with; up to 12 can be kept. Settings the
  connected headset does not have are passed over.
- **During a call** — a noise mode for phone and app calls; the earlier mode returns afterwards.
- **Follow my steps** — one mode while walking, another after a minute without steps. Off by
  default; needs the physical activity permission. Steps are counted only while a headset is
  connected and never leave the phone.

**Firmware probe.** **Device → Firmware probe** is a read-only diagnostic: it sends one state
read per command id (`FE 01 <id>` on JieLi RCSP, the A001 read request otherwise), records the
exact request and response frames, and publishes a timestamped text report to
**Downloads/HyperQCY/** through MediaStore, where any file manager, Windows over USB or the
page's Share button can reach it (older builds stored reports under
`Android/data/dev.hyperqcy/files/`, which remains read for comparisons). It sends no payloads,
so no id — including reset and
calibration ids — can change headset state. The default run covers every documented id; the
thorough sweep covers 1–127 so an undocumented answer is still caught. The report separates
three outcomes per id — *data* (the headset returned a value), *ack* (it answered with an empty
frame and has no value for that read) and *none* (no reply at all) — because H3-class firmware
ACKs every read it does not support. It also records the status frames the headset sends during
a run (status `C1`, ADV info, `GET_SYS_INFO`): on such firmware that is where battery, button
map and ANC state actually arrive, rather than in an answer to the read. Because the headset
only reports while it has a reason to, the probe re-sends the same read-only status handshake
the app sends at connect time before it starts sweeping, and decodes each captured frame
(battery, noise state, button map) next to its raw bytes. A thorough run on JieLi also sweeps
every ADV attribute type (`GET_ADV_INFO` with a mask naming one type, types 0–31) and prints the
raw value of each type it does not decode yet, so the attributes a firmware carries but the
stock panel never exposes are visible in the report. Reports are also diffable: the newest run
is compared with the run before it automatically, and any two saved reports can be compared
from the page. Run the probe, change a single setting on the headset, run it again, and the
changed row names the command id or ADV attribute that setting lives in. Together these
show what a model really supports, which is what makes features such as sleep mode or a button
map detectable on hardware the official app drives from a server-side panel.

**USB probe.** **Device → USB probe** is a read-only diagnostic for a headset plugged in over
USB-C. It lists USB devices and their interfaces/endpoints and can generate a **USB probe
report** saved to Download/HyperQCY as `usb-probe-*.txt` (with Copy and Share buttons). The
report includes the device and configuration descriptors verbatim, every interface and
endpoint, the HID report descriptor and its main-item summary, read-only GET_REPORT attempts
and a 4-second interrupt-IN listen for HID input (using `UsbRequest`) while the user presses
headset buttons. It sends no output reports or SET_REPORT writes. On the H3S the exposed
interfaces are standard UAC1 audio (playback and microphone) and a HID consumer-control
interface whose undefined input/output reports returned no data, so ANC, EQ and other settings
are not reachable over USB and remain on the Bluetooth LE GATT control path.

Some headsets expose two Bluetooth identities: their classic audio name (for example `QCY H3`)
and a vendor control endpoint (`QCY H3 app`). The scan list shows both, labelled **Media audio**
and **App control**. HyperQCY always opens its GATT session on the control endpoint (the classic
one commonly refuses it); audio connections stay under the system's control, which is where
Android expects them to be established.

The H3 button map does not come from command 43 — a firmware probe showed that read is ACKed
empty even at 40 ms spacing. It arrives as ADV-info type 2 inside the `GET_ADV_INFO` reply on
opcode `C1` — the status handshake itself returns only battery and the device name. On the
first H3 capture that reply carried four sides (3, 5, 7 and 9), each with slots 1–5 and
0x81–0x85, where unused slots carried 128 (0x80) and 0x0981 carried 127. Writes go back the same way the vendor app's
`setBtnClickFunction(side, key, function)` does, as a three-byte ADV-info triple, because the
command-43 form is a two-byte pair and cannot carry the side. If the map is still unknown, **Touch controls** stays
visible for H3 (and for any JieLi model): earbuds get "Not reported — tap to set" rows for the
standard gestures, while over-ear models — whose real buttons are named and numbered by the
vendor panel data — show "Button map not reported" and **Read buttons again** instead of a
gesture table that does not describe them. The page re-reads the map when it opens, and **Read
buttons again** asks for it without reconnecting.

Firmware that answers with a slightly different envelope is still read: the button map accepts a
leading pair-count byte, the custom-response length byte may over-count without discarding the
body, short noise-mode attributes still yield the mode (strength unknown), and an EQ curve may omit
the master-gain field. This is what lets older models such as the T13 ANC expose noise and EQ
control even though the official app drives them from a server-side panel. ANC writes always use
the transport the model family implies — command 23 only on new JieLi firmware, the ADV-info noise
attribute on older JieLi — because an unsolicited custom answer says nothing about the write path.
Touch check shows a report counter and restarts its 60-second timer on every report,
including repeated taps of the same gesture.

On JieLi firmware the Noise, Sound and Touch rows stay reachable even when the headset never
answered the matching read: the vendor app writes those features without one. Noise then shows
the mode switch and a strength slider starting at 100, Sound shows the SDK graphic equaliser, and
Touch shows the standard gesture ids so a button can still be assigned — each marked "not
reported" until the headset answers. Every write triggers a re-read, so the page fills in as soon
as the device replies.

The pairing screen lists bonded and nearby headsets with no search field; its gear opens
**Appearance**, which is also reachable from the home screen and About. **About** keeps the app's
language, version, licence, credits and the disclaimer, while **Device info** lists the connected
headset's name, address, per-ear firmware and transport.

## Credits

- **[Miuix](https://github.com/yukonga/miuix)** — HyperOS-style Compose components (Apache-2.0)
- **[ZeroUI](https://github.com/yukonga/ZeroUI)** — Miuix and Material 3 component kit used by
  the design-system facade (Apache-2.0)
- **OpenQCY Desktop** — protocol research (MIT)
- **AutoEq** — correction curve data (MIT)

Unit tests for the protocol:

```sh
./gradlew :core:protocol:testDebugUnitTest
```

## Disclaimer

HyperQCY is not affiliated with, endorsed by, or supported by QCY. "QCY" and product
names are trademarks of their respective owners. Use at your own risk.

## License

GPL-3.0. See [LICENSE](LICENSE).
