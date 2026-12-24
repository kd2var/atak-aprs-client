# Stage 2 testing tracker

## Corrective candidate · 2026-12-23 · current results

These results supersede all older checkpoints. D2 operator results apply only
to D2. No live transmission, public IS session or new hardware test in this cycle.

| Check | Status | Observation |
|---|---|---|
| D2 operator retest | PASS | Discovery, loading, coexistence, Tools, stopped startup, AGWPE receive and beacon, personal GeoChat both ways, UV-Pro SPP, Graywolf localhost, groups and bulletins at protocol level |
| D2 mobile comparison | PASS | Preliminary speed and corner comparison within seconds after tuning. Extended drive still due |
| Final offline build and desktop | PASS | 120/120 in 21 suites, no skips or errors. build/candidate.log and core XML |
| Final Android 12 ART | PASS | 122/122, 155 initialized classes, 36 inline regex literals, isolated loopback and temporary files, build/candidate-art.log |
| Instrumentation | NOT TESTED | No instrumentation suite run. ART shell and direct ATAK interaction reported separately |
| Android API 26 DEX screen and SDK lint | PASS | Zero flagged references. NewApi, InlinedApi, WrongThread, MissingPermission, InvalidPackage, DefaultLocale and SimpleDateFormat clean. Metrics settings read-only warning |
| Gradle lintCivDebug | BLOCKED | Uncached com.android.tools.lint lint-gradle 31.13.0 offline. No download |
| Signing, install, installed hash | PASS | Debug v2 certificate matches prior host-compatible build. Pixel adb install -r, package and hash verified |
| Standalone discovery, loading, coexistence | PASS | Required manual Load in Plugins after replacement. Both Loaded in final-plugins.png |
| Tools and management artwork | PASS | Tower present in both, black on dark background in management with low contrast. Same manifest and toolbar resource |
| Installer UI, pinned icon, portrait and tablet | NOT TESTED | ADB bypasses installer UI. Toolbar left unchanged |
| Stopped Controls, Stations, station popup, radial info and envelope | PASS | Five cached stations, native path and time display, both actions exercised on existing station in ATAK. Envelope opened correct APRS conversation without sending |
| Initial marker type | FAIL | First corrective APK rendered white spot dots with b-m-p-s-m despite custom icons |
| Final marker type | PASS | Custom type with explicit post-add icon. Real station symbols in map and picker |
| APRS widget red and tap | PASS | Accepted location retained. Opened Controls from map. Yellow/green transitions and coexistence on tablet NOT TESTED |
| Stop RF dialog and Back | PASS | Opened while already stopped. Active cancellation and disconnect NOT TESTED in ATAK |
| Controls and history views | PASS | Opened monitor, TX/RX, received, published, groups, bulletins, notification and diagnostic settings. Empty logs where applicable |
| Preference upgrade | PASS | SMART, Classic, 5/60, D2 slope 24 now 240, angle 10 and 15 s. Saved stale 120 and retention 1440 minutes visible. Group and bulletin preferences enabled on this phone, all new diagnostics off |
| All preferences and records byte comparison | NOT TESTED | No access to host private data used. Existing records sampled. No application data cleared |
| Point dropper | PASS | Three APRS entries and one APRS Client Symbols. Log confirmed 188 on load and reload. Actual drop and remote decode NOT TESTED |
| Plugin unload and reload | PASS | Markers and widget disappeared and returned, contact handler removal/addition logged. No duplicate widget seen |
| Unread | PASS | First corrective APK opened existing GeoChat and combined plugin count changed 1 to 0. No fresh incoming message tested on final build |
| New messages, native badges, group routing and notifications | NOT TESTED | Requires controlled traffic, check manual steps below |
| Own marker and kill in live ATAK | NOT TESTED | Submission, echo, failure, cancellation and entity persistence checked on ART. No synthetic host data created |
| Direct TCP KISS, APRS-IS and physical radio retests | NOT TESTED | Private loopback and fake endpoints only |
| BLE, USB serial, extended Graywolf/DigiRig | DEFERRED | Missing equipment or direct cable. Service denial is not hardware validation |
| Physical API 26, external GPS, rotation, high traffic, sleep and power loss | NOT TESTED | See procedure below |

| Full ATAK restart after enabling | PASS | PID 10380 automatic load 16:17:00. Five stations, zero unread, slope 240 again, intervals 15/2 min, SMART and Classic retained. Both stopped. No observed plugin crash, linkage or ICU error |

### Ordered operator retest

Use an isolated installation/profile for destructive tests. Save the current
settings first. Begin with safe local test endpoints and automatic transmissions
disabled. Never use public IS or key a radio without authorization. Check both
capture streams after each operation, including repeats and ACKs.

1. Verify package checksum, load and compare both plugins. Confirm stopped states,
   red APRS tap, Tools, pinned and installer icons, landscape and portrait. On
   tablet later check coexistence above/below the position box without overlap.
2. AGWPE — connect a private server, check yellow then green, malformed then
   valid RX, manual position and independent capture. Cancel Stop, try Back,
   then confirm Stop. Force loss, pending-connect Stop and power-off. Require
   no reconnect, no scheduled RF writes, no repeated alert.
3. Direct TCP KISS — use a private endpoint and selected channel. Check escapes,
   wrong port filtering, RX and submission, reconnect by explicit Start only.
   Verify both links keep working across tab switches and pane close.
4. Bluetooth Classic — paired UV-Pro, verify permission denial and recovery,
   simultaneous independent receive, disconnect and shutdown. Compare actual
   independent RF reception with voice squelch on/off. Preserve VR-N7500 pairing.
5. Graywolf — open externally, verify modem-backed localhost 127.0.0.1 port 8001,
   channel and background operation. Check TCP, audio, USB and RF independently.
   Extended mobile work DEFERRED pending direct USB-C cable. Isolate adapter,
   power, port, RF and Android detach causes. BLE and USB serial DEFERRED.
6. APRS-IS — use a private simulator, verify radius, fallback, receive-only
   rejection and verified opt-in local beacons/objects. Stop RF while IS remains
   connected. Force RF loss while IS works and require red until RF Stop.
   Inject cross-link duplicates. Require no bridging or IS settlement of RF ACKs.
7. Beaconing — record voice prefix, symbol and encoded coordinates. Test manual,
   fixed 0.5 min, stopped/lost state, stale and unverified GPS and recovery.
   Check separate own marker and counters update once per success, never on
   failed writes or movement alone. Test echoes, independent log deletion,
   retention and restart. Compare actual capture to decoded station details.
8. Mobile SmartBeaconing — compare APRSdroid timing at rest, 5, intermediate
   and 60 mph, repeated turns, wraparound, GPS loss, external NMEA and screen
   off. Use a passenger or stationary replay to a disconnected sink. No device
   GPS injection. Record true course, speed, trigger and independent receipt.
9. GeoChat — a beacon alone creates no contact. Use envelope and Info then
   GeoChat, send and receive, test ACK/REJ/reply-ACK, incorrect sender/number,
   duplicate, retries, cancellation and timeout. Check native and plugin counts
   with pane open, closed, another tool, chat already visible and after restart.
   Ordinary TAK, mixed and APRSImport chats must produce zero APRS writes.
   Delete host and plugin copies separately. Test peer access after expiration.
10. Groups — delete one default and add a custom subscription. Restart. Check
    per-group GeoChat, sender prefix, read state, muted group, duplicate
    suppression and ANSRVR join/leave. Check RF-only and no automatic ACK.
11. Bulletins — verify ID, source, content, time, changing text, expiry, repeats,
    Stop, local deletion and clear. For all three categories repeat the four
    visibility cases in step 9 with alerts enabled and disabled. No startup flood.
12. Symbols — verify one complete Client palette, original sets untouched and
    stable count after RX. Create disposable test points only in isolated data.
    Check primary, alternate, numeric and letter overlay, both verified import
    formats, unknown/manual choice, final preview and independent decoder.
13. Objects — create, edit, repeat and publish now. Capture name bytes, owner,
    timestamp and live flag. Fail kill offline and on write, expect still active.
    Submit kill and check underscore, schedule cancellation, peer removal and
    restart. Delete locally on either side and verify no TX. Reject foreign kill.
14. Persistence — test station stale/list/map flags and expiration separately.
    Retain conversations. Delete each history independently and restart twice.
    Exercise monitor filters, pause, copy, clear, diagnostics and heavy activity.
    Unload and reload during pending work. Verify one widget and handler, no
    crashes, stale callbacks or duplicate transmissions.

---

## Historical tracker through D2


## Resume here · 2026-12-23 · Stage 2

**D2 is installed on the development Pixel 3a** running Android 12 and ATAK CIV
5.6.0.RC (ff63048e). Do not rebuild or reinstall just to resume. The next
step is the operator's manual D2 AGWPE receive and beacon retest inside ATAK.
Obtain the result before marking either crash resolved on live equipment.
The last pane check showed RF and APRS-IS stopped and FIXED mode retained.
Starting RF can trigger a beacon or ACK. Do not start links or transmit
without operator coordination and explicit authorization. Preserve the
VR-N7500 pairing and reserve the everyday tablet for signed private beta.

- Workspace `/home/scott/Projects/atak-aprs-client`. Desktop Git status reports
  no Git repository here. No branch, HEAD, tracked changes or clean/dirty
  determination is available. Preserve the files on disk. No commit or push.
- Current APK `app/build/outputs/apk/civ/debug/ATAK-Plugin-atakaprsclient-0.1.0--5.6.0-civ-debug.apk`
- `com.kd2var.atak.aprsclient` · code 1 · `0.1.0 () - [5.6.0]` · 864857 bytes.
  The output path and version were reused. Identify builds by SHA-256.
- Local and installed SHA-256 rechecked at handoff
  `fadca43a891b42b69bfc8aad4d9e3129ba4452ff5d82da8eaccc87a4671b6379`.
- D1 replaced the unsupported AX.25 builder call. D2 also escaped ICU regex
  delimiters in personal and group messages. Earlier APKs are superseded.
- Saved D2 evidence shows 108/108 desktop tests in 20 suites and 50/50
  Android 12 ART tests with 152 production classes initialized and 33 inline
  regex literals compiled. ART used isolated loopback and separate storage.
  ATAK restart, automatic loading and stopped controls passed separately.
  Physical API 26 execution and live D2 traffic remain unverified.

Use NOT TESTED, PASS, FAIL, BLOCKED or DEFERRED. Update each row with date, build, observed result, sanitized evidence and defect ID. Keep previous failures in the defect log with retest results. Desktop passes cover only the named checks.

## Historical first device build (superseded by D1 and D2 below)

- `app/build/outputs/apk/civ/debug/ATAK-Plugin-atakaprsclient-0.1.0--5.6.0-civ-debug.apk`
- Package `com.kd2var.atak.aprsclient` · version `0.1.0 () - [5.6.0]` · code 1 · 747710 bytes
- Local and installed SHA-256 `a96b0ae44ac71a6d3e023b88ef6a65c45f9298a2fe000e921beda34781a3e182`
- APK and installed host certificate SHA-256 `ccb0994def1e512877a02bf84ef1099ebae3d156dd78e638b77f5c31c9ac7234`

| Check and acceptance criteria | Status | Evidence or dependency |
|---|---|---|
| Desktop build and core tests | PASS | Historical desktop run, 30 s, 42 tasks. Reports since replaced. 104 passed across 19 suites, zero failures, errors or skips |
| SDK and tools | PASS | Temurin 17.0.21, Gradle 8.14.3, shared platform and tools 36, ATAK main.jar, min 26 target 34. Use scripts/desktop-build.sh --offline |
| Localhost bind and ADB | PASS | Elevated desktop loopback bind succeeded, authorized USB device. Sandbox denies sockets and Gradle cache writes |
| Archive, alignment, v2 signature, host match and plugin discovery metadata | PASS | ZIP CRC, zipalign, apksigner on both APKs, aapt CIV 5.6.0, dex-audit entry true and missing [] |
| Host installation and permissions | PASS | dumpsys package confirms Internet, Bluetooth connect/scan, fine/coarse/background location. Notification app-op defaults to allow |
| Fresh debug installation | PASS | adb install -r Success, package added in logcat, device base.apk hash matches |
| ATAK discovery, loading and initial startup | PASS | 09:36 descriptor discovered, initially disabled. Sync Packages refreshed stale list. 09:41:27 AtakPluginRegistry loaded AprsClientPlugin, registered icon set and chat handler. Both plugins Loaded in build/loaded.png. No fatal exception observed |
| Tools icon alongside APRS Import | PASS | build/tools.png shows white tower, waves, pin and readable APRS lettering on transparent background |
| Pinned toolbar and Aircraft Monitor comparison | NOT TESTED | Retained current toolbar layout. Aircraft Monitor unavailable |
| Native landscape pane and scrolling | PASS | build/pane.png and build/lower.png show half-width pane, readable controls and empty counts. See UI1 |
| Rotation and pane reopening | NOT TESTED | Manual follow-up |
| Initial load defaults | PASS | 09:42 RF AGWPE and APRS-IS both Stopped, MANUAL, internal GNSS, No beacon sent. UI observation only |
| Independent traffic capture during restart | NOT TESTED | D2 restart and stopped controls passed separately. No independent capture |
| Settings persist independently of ATAK name, callsign and device name | NOT TESTED | Verify APRS callsign, SSID, destination, path, symbol and comment |

## Links and lifecycle

Use disconnected sinks first. Obtain equipment confirmation before physical radio tests and explicit authorization before any RF or public APRS-IS transmission, including automatic ACKs. Preserve VR-N7500 pairing.

| Check and acceptance criteria | Status | Evidence or dependency |
|---|---|---|
| Desktop KISS framing, escapes, loopback, AGWPE shared link and independent RF/IS routing | PASS | Desktop XML including MobileSessionTest |
| BLE and USB compiled and packaged | PASS | DEX assertions for APRS.fi UUID, BluetoothGatt, USB connection and CDC ACM guard. Shared KISS tests only |
| Independent Start/Stop, one RF selection plus IS, pane close leaves links running | NOT TESTED | Two isolated servers |
| AGWPE receive and beacon on original 104-test APK | FAIL | Operator logcat, D1 |
| AGWPE receive and beacon on D1 replacement | FAIL | Operator crash in AprsMessage, see D2 |
| TCP KISS port, framing, receive, send and loss | NOT TESTED | Isolated then coordinated Direwolf |
| Classic SPP permissions, paired selection, exchange and shutdown | NOT TESTED | UV-Pro, independent RF peer |
| Physical BLE KISS service, notifications, write and disconnect | DEFERRED | No compatible hardware, no private beta block |
| Physical USB grants, CDC ACM 8N1, exchange and cable removal | DEFERRED | No compatible hardware, no private beta block |
| Graywolf visibility and explicit launch | NOT TESTED | Package installed and manifest query present. Verify host URI resolution |
| Graywolf localhost KISS, editable channel and background flow | NOT TESTED | 127.0.0.1 port 8001, verify modem readiness separately |
| Graywolf 1200 AFSK audio and PTT, no forwarding | NOT TESTED | Baofeng and DigiRig |
| APRS-IS login, filter, receive, unverified TX rejection and verified opt-in local beacons/objects only | NOT TESTED | Private simulator, dummy credentials |
| Loss and radio power off produce one status without reconnect loops | NOT TESTED | Include pending writes and blocked connect |
| Stop cancels only affected ACKs, retries, beacons, bulletins and object work | NOT TESTED | Race Stop against timers and writes |
| Background, screen off, unload and reload | NOT TESTED | Close sockets, scans, callbacks, workers and timers. Preserve history, no duplicate listeners |

## Map, chat and safety

| Check and acceptance criteria | Status | Evidence or dependency |
|---|---|---|
| Local markers, overlays, base and alternate symbols, overlays on symbols | NOT TESTED | Check no TAK export |
| Station list sorting, large lists and APRS Info | NOT TESTED | Local times, history, weather, Mic-E, path, voice and transport |
| Restart restores original heard times, stale at 60 min, retention 24 h | NOT TESTED | L2 |
| Personal GeoChat contact coexistence, sender UID, conversationId, destinations and reply bundles | NOT TESTED | Check registered instance and canonical address |
| Personal RF delivery, reply ACK, reject, retries, timeout and duplicates | NOT TESTED | Verify delivery details, duplicate callback IDs and IS cannot settle RF |
| Ordinary CoT, GeoChat, APRSImport, wrong sender, missing or mixed recipients and inbound echoes send nothing | NOT TESTED | Record both sinks. No label fallback, bridging, digipeating, iGate or automatic marker sync |
| Groups ALL/CQ/QST seeded once, edits, deletions, unread and history survive restart | NOT TESTED | Isolated RF group pane |
| ANSRVR join, leave and send independent of subscriptions | NOT TESTED | Simulated RF only |
| Bulletin send, repeat, receive and cancellation | NOT TESTED | Dedicated pane, RF only |
| Service commands and responses | NOT TESTED | WXBOT, WHOIS, SMS, WLNK-1, REPEAT, MPAD, ANSRVR and FIND via isolated RF |
| Notifications, read synchronization and suppression of duplicates | NOT TESTED | Personal, group and bulletin, foreground and background, L1 |
| Packet monitor RX/TX attribution, raw text, filter, pause, resume and clear | NOT TESTED | Exclude secrets from evidence |

## Position and publication

| Check and acceptance criteria | Status | Evidence or dependency |
|---|---|---|
| ATAK selected internal and external NMEA fixes | NOT TESTED | Check provider, elapsed and derived times, speed units and course. Internal corroboration may suppress good fixes |
| Reject stale, manual, historical, simulated and ambiguous fixes, never use compass as course | NOT TESTED | Offline fixtures only, no device GPS injection |
| Manual default and Send Beacon Now, fixed interval with unknown speed | NOT TESTED | Fresh fix required every time |
| SmartBeaconing stationary, moving, turns and recovery without backlog | NOT TESTED | 5/60 mph, 1800/120 s, exactly 5 gives 1440 s. Require speed, valid course for turns, shortest angle, 28 degrees, slope 26 scaled to 260, 30 s minimum, no low-speed turns |
| Driving comparison, GPS loss and screen off | NOT TESTED | APRSdroid comparison with disconnected sink |
| Voice comment blank default, FFF.FFFMHz prefix, combined 43 printable ASCII, no tuning | NOT TESTED | Inspect encoded packets |
| Received objects and items, updates, ownership, kills and removal | NOT TESTED | Inspect map and restored state |
| Local creation, edit, publish, repeat and kill | NOT TESTED | Require confirmation for selected TAK point, cancellation sends nothing |

## Beta gates

| Check | Status | Evidence or dependency |
|---|---|---|
| Private beta candidate regression and signing preparation | NOT TESTED | Resolve significant defects, record candidate hash, review compatibility, independent review, licensing, symbol provenance before public distribution, current TAK.gov requirements and source ZIP contents. Manifest check alone insufficient |
| Signing submission and release | BLOCKED | Separate authorization required |
| Signed tablet daily use, VR-N7500 SPP, stability, battery and background recovery | DEFERRED | After signing, preserve existing pairing |

## Known limitations and defects

- L1 Group and bulletin notices are transient. Check missed notices and unread state.
- L2 Reception transport attribution is memory-only across restarts.
- L3 USB supports single-function CDC ACM only. Other chipsets would require suitable licensed drivers. BLE compatibility unknown.
- L4 APRS-IS TCP is unencrypted. Private preferences store the passcode without additional encryption. Never capture credentials.
- UI1 Minor landscape wrapping on Pixel 3a. The accuracy unit m appears alone on the next line after ±10. No controls obscured.

## D1 · Android 12 AGWPE crash · 2026-12-23

Operator logcat showed NoSuchMethodError at Ax25Decoder.address:150 on
aprs-agwpe and aprs-beacon. Replaced StringBuilder.isEmpty() with a length
check. Incoming packet and outgoing monitor callbacks isolate runtime
exceptions while allowing linkage errors to surface.

| Regression | Status | Evidence |
|---|---|---|
| Desktop decoder, receiver and session tests | PASS | 17/17, build/focused-api26.log. Includes all-padding callsigns, callback recovery and Error propagation |
| Detect original unsupported call | PASS | scripts/check-apk-api.py on build/pre-api26.apk flagged StringBuilder.isEmpty()Z at API 35 |
| Gradle lintCivDebug | BLOCKED | Offline cache lacks lint-gradle 31.13.0 |
| Standalone SDK lint NewApi and InlinedApi | PASS | build/sdk-lint.log, combined production sources and classes, merged min 26 manifest and compile SDK 36 |
| Full offline assembly and regression | PASS | 41 s, 106/106 across 19 suites. DEX check zero flagged references |
| Replacement install and host restart | PASS | adb install -r, installed SHA-256 matches 55262d248c3ff152adf7982dc67475d7fc3d91e28c4861ea1f0aa5617a5f4ea2 |
| Load after update | PASS | Initially disabled after restart. Explicitly loaded via Plugins, registry 10:02:11.973 PID 16038, connector registered 10:02:12.011. build/api26-pane.png shows both links stopped, FIXED retained, no beacon sent |

## D2 · Android ICU · 2026-12-23 · current candidate

Standard CivDebug path, unchanged code 1. Local and installed SHA-256
`fadca43a891b42b69bfc8aad4d9e3129ba4452ff5d82da8eaccc87a4671b6379`.

| Regression | Status | Evidence |
|---|---|---|
| Reproduction of ICU crash on D1 APK | PASS | Old APK in isolated Pixel process 17487 reproduced PatternSyntaxException at AprsMessage:14. Literal closing braces fixed in personal and group parsing |
| Offline desktop tests and assembly | PASS | build/icu-build.log, 36 s, XML 108/108 across 20 suites |
| SDK standalone lint and final DEX API 26 screen | PASS | build/sdk-lint.log no issues, check-apk-api.py zero flagged references. AGP lint dependency still absent |
| Android 12 ART, actual candidate APK | PASS | build/art.log, 152 initialized production classes, 33 inline regex compilations, 50/50 JUnit tests |
| AX.25, positions, compressed, Mic-E, weather, objects/items, malformed inputs, ACK/REJ/reply-ACK, groups and bulletins | PASS | ART decoder, receiver, parser, broadcast, position and repository suites plus PacketRuntimeTest |
| Private AGWPE receive, monitor filtering, station file restore and beacon | PASS | PacketRuntimeTest.isolatedAgwpeReceiveAndBeacon through PluginSession on ephemeral 127.0.0.1, separate shell process |
| In-place install, checksum, ATAK restart and load | PASS | PID 17823 auto-loaded 10:22:51.206, connector and icon registered. No plugin exception in startup logcat. build/icu-pane.png shows both stopped, FIXED retained, no beacon sent |
| D2 manual AGWPE reception and beacon in ATAK | NOT TESTED | Operator retest. FIXED mode can transmit on Start RF |
| API 26 physical runtime, permission revocation and lifecycle under packet load | NOT TESTED | API 26 static screen and Android 12 ART only |
