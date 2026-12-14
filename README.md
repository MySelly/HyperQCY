# HyperQCY

**English** · [Türkçe](README.tr.md)

An unofficial, Kotlin-only Android app for controlling QCY headphones. It speaks the
headset's Bluetooth LE protocol directly — no QCY account, no analytics, no ads.

> **Status: feature-complete for the headset protocol, limited on-device validation.**
> Every control the official QCY app 4.0.7 sends over a documented command is implemented
> for A001, and the JieLi RCSP path covers the settings it exposes. A row appears only after
> the connected headset reports the corresponding setting. The JieLi path in particular still
> needs validation on real hardware.

## Scope

One HyperQCY app contains headphone controls and an optional LSPosed system bridge for native
Xiaomi HyperOS connection presentation and Xiaomi Smart Hub / MiLink integration.

Controls, each shown only where the headset reports it:

- **Status** — battery of both earbuds / headband and the charging case, firmware version
- **Noise** — ANC / transparency / off, cancellation level and settings, AI noise cancellation
  (state, saved profiles, preview), environmental adaptation, wind-noise reduction, focus mode
- **Sound** — parametric equaliser (v1 and v2 data, per-ear bands, custom bands, preset count)
  and, on models whose panel defines no parametric EQ (the T13 ANC among them), the JieLi SDK
  ten-band graphic equaliser with presets and a custom curve,
  **AutoEQ correction profiles** fitted to whichever equaliser the headset reports,
  music mode, spatial audio and its panel-defined mode, play mode, balance, volume, hearing health
- **Controls** — touch mapping for single/double/triple/long presses on both earbuds, head
  gestures, touch check, auto play/pause
- **Detection** — wear detection, in-ear detection and sensitivity, earbuds fitting check
- **Modes** — game mode (with tip settings) / low-latency audio, sleep mode, monitor
- **Connectivity** — LDAC, multipoint, pairing name, paired phones, low-latency codec toggle
- **Hardware** — LED indicator, light effect, case light / find-my-earbuds flash, prompt volume,
  auto power off, standby
- **Alarms** — on-headset alarms with time sync
- **Housekeeping** — factory reset, clear pairing, reset to defaults

The system bridge adds the HyperOS connection island animation, a background connection
monitor, and the Smart Hub entry. ROMs that no longer ship `com.xiaomi.bluetooth` have no
native island left; there HyperQCY draws the connection capsule itself (see below).

Intentionally absent, because they are store/account services or proprietary transfers rather
than headset controls: the QCY shop, account and login, community/social features, firmware
update, voice-prompt pack download, local-music upload (proprietary `.bin` over a closed SPP
protocol), and any setting that exists only in QCY's server-side control panel. Panel-defined
selectors that do reach the headset (space-audio mode, play mode) are exposed with raw device
values because no label table exists in the app.

Community: The maintainer's Telegram account <https://t.me/mysellysenpai> and the help chat
<https://t.me/mysellyschat>. Both are linked from **About → Community**.

Target devices: **QCY T13 ANC** and **QCY H3 ANC**. The T13 ANC is driven over JieLi RCSP
(service `A002`); other QCY models that expose the same A001 GATT service will likely work
as well.

## Design

```
app                 Compose UI and screen state, no protocol or GATT code
ui/designsystem     the design-system facade and translations; the only module that knows the UI kit
core/protocol       pure Kotlin framing, commands and models, with unit tests
core/bluetooth      scanning, GATT connection and a high-level device session
hyperos/protocol    protocol codecs used by the system bridge
hyperos/integration shared headset model and MiLink state contracts
hyperos/system-module LSPosed hooks and native HyperOS presentation bridge, packaged into app
```

Screens use a small design-system facade (`ui/designsystem`) rather than a component family
directly. The facade forwards to the [ZeroUI](https://github.com/yukonga/ZeroUI) kit, which
renders either Miuix (HyperOS-style) or Material 3; **About → Interface style** switches between
them at runtime and the choice is remembered. Both families are published from the same kit, so
screens stay free of either component API.

UI strings are keyed by their English source text and translated at the facade, so an
untranslated literal simply falls back to English. **About → Language** offers System, English
and Türkçe.

There is no search field on the device picker: the list is short and refreshes as
advertisements arrive, so it stays scannable without one.

**About → Card settings destination** chooses where the Smart Hub card's settings entry leads.
Xiaomi's own Bluetooth page only reflects what Xiaomi's protocol reports — for a QCY headset
that is the battery and the media volume — so the default opens HyperQCY, where every setting
the headset reports is reachable from the system card.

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
battery is type 0, the current noise mode is type 11 (`mode`, then min/max/current gain),
and attributes are packed as `[len = data.size + 1][type][data…]`.

The identifiers and command semantics were derived from the publicly distributed QCY
Android app (version 4.0.7) and are documented in `core/protocol`. The app uses command 32
and 34 for v1/v2 parametric EQ data, command 43 for new JieLi touch mappings, and ADV-info
type 2 on older JieLi firmware. Models without a panel-defined parametric EQ keep their curve in
the JieLi SDK equaliser instead, which the app reads and writes on `GET_SYS_INFO` /
`SET_SYS_INFO` (opcodes 7/8): the read body is `FF 00 00 00 10`, the write and report body is
`FF 0C 04 <mode> <ten signed dB gains>`, `-1` selects the user curve and a preset index sends
`0x7F` for every band. On A001, button functions are unframed (button id, function
id) pairs on characteristic `0000000D`; firmware that lacks it uses one characteristic per
gesture (`00000001`…`0000000A`) holding a single function byte, both readable and writable.
Space-audio mode (command 91) and play mode (command 55) are single-byte values whose meaning
the headset's control panel defines.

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

## Building

Requirements: JDK 21 and an Android SDK with API 37 installed.

Miuix is consumed from `mavenLocal`. Publish the local checkout once (see
`settings.gradle.kts` for the exact coordinates). The root project has no
`publishToMavenLocal` task, so the Android publications are published per module:

```sh
cd ~/miuix && ./gradlew \
  :miuix-core:publishAndroidPublicationToMavenLocal \
  :miuix-blur:publishAndroidPublicationToMavenLocal \
  :miuix-shader:publishAndroidPublicationToMavenLocal \
  :miuix-squircle:publishAndroidPublicationToMavenLocal \
  :miuix-ui:publishAndroidPublicationToMavenLocal \
  :miuix-preference:publishAndroidPublicationToMavenLocal \
  :miuix-icons:publishAndroidPublicationToMavenLocal
```

ZeroUI provides both component families (`com.zeroui:zeroui-kit`). Publish its kit once as well:

```sh
cd ~/ZeroUI && bash ./gradlew :kit:publishToMavenLocal -Pzeroui.version=0.1.0
```

Build the single HyperQCY APK, including the LSPosed system bridge:

```sh
./gradlew :app:assembleDebug
```

If Gradle is memory-starved on a low-RAM machine:

```sh
./gradlew :app:assembleDebug --max-workers=2 -Dorg.gradle.jvmargs=-Xmx2g
```

The APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

Release builds use the same code path and keep R8 off: the LSPosed hooks resolve host classes
by name, so the bridge must not be renamed. Create a gitignored `keystore.properties` in the
repository root to sign with your own key:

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

Install that APK, enable
**HyperQCY** in LSPosed, and enable its `com.android.bluetooth`,
`com.xiaomi.bluetooth`, and `com.milink.service` scopes. Reboot after enabling the module.

After enabling, updating or disabling the module, the hooked processes can keep running from
before the change and the native island or Smart Hub card may stay empty. **About → Restart
HyperOS services** asks `com.android.bluetooth`, `com.xiaomi.bluetooth` and `com.milink.service`
to recreate themselves; the system restarts those persistent processes and the module is loaded
fresh. Each process acknowledges only when the module is actually running inside it, so an
unanswered request means the module is not active there. No root or shell access is involved.
**About → Module status** runs the same check as a read-only diagnostic and lists every process
with the capabilities it reports, so a partial installation shows exactly which process is
missing the module. **About → Test dynamic island** asks `com.xiaomi.bluetooth` to present the
connected headset on demand and reports the system's answer (no device, ownership, screen state,
a disabled fast-connect prompt, and so on). Newer HyperOS builds render the headset island from
`com.xiaomi.bluetooth`; ROMs that do not ship that app keep the same presentation code inside
`com.android.bluetooth`, where the module hosts it instead, using the native ownership store as
the admission check. **Module status** marks a process as "Not installed on this ROM" when its
package is absent, so a missing scope entry is never confused with a broken module. **About →
Connection presentation** chooses
Smart, battery popup, island only (the default) or off; the app's own copy is the UI mirror and
the hooked processes store the value in their shared module preferences, so the choice survives
a reboot.

**Drawn connection island.** When the Xiaomi headset app is not installed, no process owns the
native capsule, so HyperQCY paints the same card over the status bar with
`TYPE_APPLICATION_OVERLAY`: a rounded black capsule under the status bar with the headset name,
the L/R/case battery readout and three small battery meters, sliding in on connect and fading
out after a few seconds. It needs the one-time **Display over other apps** grant; **About →
Connect animation** shows whether the grant is in place, opens the system page to enable it, and
previews the capsule once it is. Without the grant the app falls back to the Focus notification,
which HyperOS may lift into its own island. On ROMs that do ship `com.xiaomi.bluetooth` the
native island is used instead, so the two never stack. Connections made outside the app are
covered by a manifest `BroadcastReceiver` for `ACTION_ACL_CONNECTED` (that action is exempt from
the implicit-broadcast ban), so the capsule still appears.

**Staying connected in the background.** A headset session lives in the app process, and Android
caches and then kills a backgrounded process within minutes — taking the GATT link, the pushed
button/ANC reports and the connection island's source data with it. While a session is open the
app therefore runs a `connectedDevice` foreground service
(`ConnectionKeepAliveService`) with a single low-importance, silent notification naming the
headset. It starts on connect and stops on disconnect (and with the session's view model), so it
is never a permanent daemon — when no headset is connected there is no notification and no
service.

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
  does not repeat on every battery report. Requires the notification permission.
- **Per-device profile** — saves the current noise mode, ANC strength and equaliser preset and
  rewrites them after every connect. Only what the model actually reports is stored; a headset
  with no parametric EQ saves its SDK graphic-equaliser preset instead.

Automation state is keyed by the control endpoint, so a T13 and an H3 keep separate settings.
The engine lives with the session and stops on disconnect; the stored configuration is kept for
the next connection.

**Firmware probe.** **Device → Firmware probe** is a read-only diagnostic: it sends one state
read per command id (`FE 01 <id>` on JieLi RCSP, the A001 read request otherwise), records the
exact request and response frames, and writes a timestamped text report under the app's
external files directory (`Android/data/dev.hyperqcy/files/`), which can be pulled with
`adb pull` or shared from the page. It sends no payloads, so no id — including reset and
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

Some headsets expose two Bluetooth identities: their classic audio name (for example `QCY H3`)
and a vendor control endpoint (`QCY H3 app`). The scan list shows both, labelled **Media audio**
and **App control**. HyperQCY always opens its GATT session on the control endpoint (the classic
one commonly refuses it) and, when audio lives on the other address, asks the hooked Bluetooth
process to bring up the classic A2DP connection. Android only lets code inside
`com.android.bluetooth` start a profile connection on API 35/36, so this step needs the module
enabled for that process; when it is, the request is acknowledged and the app reports the audio
connection. Without it, the controls still work but media stays under the system's control.

The system bridge uses the HyperOS native connection presentation and MiLink device surfaces;
it cannot make those surfaces appear on ROMs that do not provide the corresponding Xiaomi
services. The H3 adapter is registered only for H3 names and uses the headset's A002/RCSP service.
Battery and noise controls become available after the bridge receives a valid H3 state report.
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

Beyond the native card state, the bridge publishes everything it knows about the active headset
into MiLink's extensible service-properties bundle (schema key
`dev.hyperqcy.hyperos.info.schema`): device and adapter names, model id, form factor, overall and
per-component battery with a charging flag, current and supported noise modes, transport kinds,
capabilities and connection flags. The stock card ignores keys it does not know; a host that
reads the bundle — or a future model card adapter — gets the full snapshot without any further
headset-API hooks.

The pairing screen lists bonded and nearby headsets with no search field. **About** is the app's own page —
appearance (interface style and language), version, licence, module status, island preview,
card destination, credits and the disclaimer — while **Device info** lists the connected
headset's name, address, per-ear firmware and transport.

## Credits

- **[Miuix](https://github.com/yukonga/miuix)** — HyperOS-style Compose components (Apache-2.0)
- **[ZeroUI](https://github.com/yukonga/ZeroUI)** — Miuix and Material 3 component kit used by
  the design-system facade (Apache-2.0)
- **HyperEars** — the GPL-3.0 system-bridge foundation this project's `hyperos/` module is
  adapted from
- **OpenQCY Desktop** — protocol research (MIT)
Source for the bridge was adapted from the GPL-3.0 HyperEars project; see `hyperos/` and
`LICENSE` for the applicable license.

Unit tests for the protocol:

```sh
./gradlew :core:protocol:testDebugUnitTest
```

## Disclaimer

HyperQCY is not affiliated with, endorsed by, or supported by QCY. "QCY" and product
names are trademarks of their respective owners. Use at your own risk.

## License

GPL-3.0. See [LICENSE](LICENSE).
