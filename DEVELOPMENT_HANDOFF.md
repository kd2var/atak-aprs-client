# ATAK APRS Client development handoff

## Bulletin-only update · 2026-12-23

My Bulletins now lists persistent outgoing bulletins with offline New/Edit/Save,
separate Send over RF, repeat controls and local Delete. Disconnected sends
show feedback. Received Bulletins refreshes in place after deletion.
One incremental offline CivDebug build and Pixel 3a in-place upgrade succeeded.
Manual testing pending. The earlier checksum and tests below predate this APK.

`app/build/outputs/apk/civ/debug/ATAK-Plugin-atakaprsclient-0.1.0-cbe5eb19-5.6.0-civ-debug.apk`

## Corrective cycle · 2026-12-23 · current instructions

This section and the first section of TESTING_CHECKLIST.md supersede historical
checkpoints below, including instructions to wait for the D2 retest. The operator
confirmed AGWPE RX and TX, UV-Pro Classic KISS, Graywolf localhost, personal chat,
groups and bulletins on D2. Mobile SmartBeaconing was a preliminary PASS after
tuning. KISS acceptance cannot prove RF output. Check voice squelch independently.
DigiRig instability has no established software cause. Defer extended mobile work
until direct USB-C hardware is available. Use Graywolf in the vehicle.

Local baseline cbe5eb19efea1c645b8e606415d4c56dcf8e4ad9, 405 files, master clean at
creation. One authorized commit only. Excluded local SDKs, caches, .takdev,
local.properties, credentials, keys, logs, generated output, APKs and archives.
The wrapper and source assets are tracked. No remote. Corrective edits and new
files remain uncommitted. Keep untracked source and tests when resuming. No release,
submission, push, additional commit, live testing or unrelated device changes.
Use the cached script below. Git now changes TakDev output names and version codes.

### Implementation notes

* Controls and Stations share a single session with separate scroll positions.
  Native info shows the symbol, local times, formatted motion, weather, path H bits,
  positions and available packet history. Dismiss before chat. Stop RF confirmation
  is only on the manual control. Closing the pane leaves links running.
* MapControls uses the 5.6.0 videocollections MapMenuFactory and SDK button handler,
  checks the actual owned marker and unregisters on unload. D2 had selection
  tracking but no standalone menu factory. APRSImport was a visual reference only.
  The lower-right RootLayoutWidget row is below the position box, left aligned
  as accepted by the operator after seeing the Pixel. Do not reposition. Red
  stopped/lost, yellow connecting, green connected. A failed RF client outranks
  working IS until Stop RF. Individual link states remain in Controls. No new
  disconnect alert. TCP does not report Graywolf modem or USB health.
* Keep all 288 images. StationMap renders local nevercot markers with separate
  identities from contacts, using internal bitmaps and overlays. D2 populated
  UserIconDatabase on receive. The migration replaces only the old APRS Client
  set at its owned UID, retaining base paths and checking each icon on startup.
  APRS Client Symbols has 188 addressable slots, printable ! through ~ on each
  wire table. Table 2 and slots 94–95 have no independent wire identity. Never
  alter APRSImport collections. SymbolPath matches strict owner, group, name and
  slot for owned, legacy APRSImport and v3 paths. No verified mapping for other
  packs or generic ATAK symbols. Require manual choice, review image and overlay.
  Legacy overlay-only dropper entries may need reselection.
* Smart defaults 5/60 mph, 15/2 min, 15 s, 10°, 240 degree-mph. D2 float slope
  becomes slopeMph once, preserving the old value times ten. Existing saved
  settings win. Reset in the form requires Save. Intervals use rounded seconds
  internally. Reviewed https://github.com/ge0rg/aprsdroid/blob/master/src/location/SmartBeaconing.scala
  for units. Retain capped inverse-speed timing instead of APRSdroid's linear
  interpolation. At 5 mph new defaults cap at 900 seconds. Legacy 1800 gives
  1440. Compare shortest true course change to the last submitted moving fix,
  strictly greater than angle plus slope/mph. Minimum time inclusive. Use ATAK
  preferred source and elapsed time, reject mock and stale fixes. See Navigation
  for internal corroboration. External provider provenance still needs validation.
* Decode the submitted frame once for the station and history, with course/speed
  when both known and supported. No follow-self or update on failure. Own echo
  remains in monitor only. Other station duplicates use the repository window.
  TX and RX binary histories keep 200 each by default, adjustable 1–2000,
  independent totals, latest retained entries and deletion. Snapshots every
  ten seconds and at shutdown. A sudden process kill can lose recent changes.
  StationStore v3 retains transport and reads v1/v2 as Cached. Stale, list
  visibility, map visibility and expiration remain separate. Defaults 60/1440 min.
* Monitor uses TNC2 text, direction, position and text filters, pause, copy,
  details and confirmed clear. 1000 packets, 50k display budget and one-second
  update. Green TX and lavender RX brighten APRSdroid PostListAdapter colors.
  AX.25 and transport receive diagnostics are opt-in. KISS envelopes are
  reconstructed from decoded frames, not a physical serial stream capture.
* GeoChat uses owned single-recipient connectors. Subscribed groups get a
  dedicated GROUP. virtual contact on demand, without native TAK group fan-out.
  Personal alerts default on, group and bulletin off. Muted arrivals save to
  ChatDatabase without an alert broadcast unless already visible. Bulletin
  notifications use a separate Android channel. No startup replay. Removed
  redundant increment before native delivery and dropped-read coalescing.
  Read on connector open and poll visible native fragments for owned targets.
  Old conversations remain available through Messages. Message history has
  no age/5000-entry purge. Storage and RAM still limit full-file snapshots.
  Default group initialization and RF-only ACK/REJ/reply-ACK matching retained.
  Messages shows peer, number, status, attempts and supplied outgoing GeoChat ID.
  No safe native APRS delivery renderer or reliable deletion signal identified.
  ChatDatabaseListener is package-private. The public removeChatMessage by ID
  does not establish native deletion intent. Plugin and host copies require
  separate deletion. No synthetic receipt, host database patch or replay.
* My Published Objects and Received objects are separate. D2 prematurely saved
  KILLED even offline. Require configured ownership and current packet, persist
  inactive only after submission and cancel schedule then. Failed kill leaves
  the active schedule intact. Delete locally to stop without sending. Received
  removal writes only the entity snapshot. APRS101 chapter 11 confirms nine
  name bytes, * live, _ killed, UTC ddHHmmz. Shared incoming names can change
  owner under the protocol. Tombstones suppress older received times. A later
  live report can revive the name. No confirmed cause for the remote radio
  report without captures at both ends.
* Same application ID, tower resource, TOCALL APZTKX, manual starts, RF modes,
  independent IS, Graywolf integration and selected-point-only publication.
  No forwarding of normal ATAK events. Existing hardware limits below apply.

### Final artifact and validation

Installed on Pixel 3a Android 12, ATAK CIV 5.6.0.RC. Package
com.kd2var.atak.aprsclient, 0.1.0 (cbe5eb19) - [5.6.0], versionCode 1798059043.
The hash in the filename identifies the baseline HEAD, not the working-tree diff.

    app/build/outputs/apk/civ/debug/ATAK-Plugin-atakaprsclient-0.1.0-cbe5eb19-5.6.0-civ-debug.apk
    1665e564d46a300e074e05192f97b311a8269354856e009dc9243f66f12f7c5d

The initial candidate passed 119 desktop and 117 Android tests after adapting
two fixture String.lines calls to BufferedReader. It showed white ATAK spot
icons. The correction used a custom type and applied the bitmap after insertion.
An intermediate compile failed due to a leftover ChronoUnit reference. Removed
obsolete CoT lifetime argument. Final build 120 desktop PASS and 122 ART PASS.
See current checklist for separate statuses. No instrumentation. APK API 26
and standalone lint PASS. AGP lint BLOCKED offline. No dependency updates.
ADB upgrade required manual enablement. Restart then auto-loaded. Both links
stopped. Before and after installed checksums match the final ART candidate.
Private evidence under ignored build/final-*.png includes maps and callsigns.
Keep local. Do not publish. Next action is operator testing from the checklist.

Use JDK 17 and scripts/desktop-build.sh --offline :core:test :app:assembleCivDebug
only when needed. Run python3 scripts/check-apk-api.py on that exact APK, then
scripts/android-packet-tests.sh DEVELOPMENT_DEVICE_SERIAL APK_PATH. Verify SHA
against installed base.apk. scripts/art-fixtures.py adapts only temporary test
sources. All suites except a desktop classfile and Java2D test run on device.
Swing display assertions compare formatted text directly. DeviceRuntimeTest
uses a denying ContextWrapper for three service failures and decodes 288 bitmap
assets from the APK. Actual candidate classes precede runner DEX in app_process.
No hardware calls or production storage. See build/candidate-art.log and
build/candidate-lint.log. For standalone lint combine current production sources
and classes, merged manifest and SDK main.jar in an ignored Android project
targeting android-36, with the seven checks listed in TESTING_CHECKLIST.md.

---

## Historical handoff through D2


Stage 1 and its supplemental audit are approved. Continue Stage 2. No release,
remote publication, signing submission or Stage 3 work has been authorized.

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

Use `TESTING_CHECKLIST.md` for individual results, limitations and deferrals.

## Authority and scope

Work in /home/scott/Projects/atak-aprs-client. Treat both sources as read only.

* /home/scott/Projects/aprsdroid-atak-plugin, takx-port, v1.3.5,
  3cb9ef29fac1cb4b53f0032e99e5b4dee8e45177. Initially clean.
* /home/scott/Projects/TAKX-APRS-Client, main, v0.9.0,
  e38c3d31ecaee18483ca1e0c3e11007e20c922ba. Preexisting untracked
  SHA256SUMS-0.9.0.txt and releases/0.8.0, 0.8.1, 0.8.2. Leave untouched.
* Do not change APRSdroid, Meshtastic, other repositories or system Java.
  Aircraft Monitor may be examined only for toolbar compatibility. No Git push,
  release, uninstall, app data clearing, unrelated setting changes, GPS simulation
  on the device or installation of unrelated apps. Use ADB only on the designated
  development phone. Debug plugin installation/update, logs, screenshots, tests
  and iterative correction are authorized. Coordinate hardware with the operator.

**No live RF or public APRS-IS test transmissions without explicit authorization.**
A TNC, including localhost Graywolf, can key a real radio. Even receiving a direct
message can trigger an ACK on a live RF session. Do not start links to real
hardware for testing without coordination. Use a disconnected simulator and
loopback listeners only. Never inject simulated GPS into a live session.

The desktop uses a cellular hotspot. Dependency installation was authorized
for the approved versions only. Use local caches, incremental builds, and
offline mode when populated. No automatic SDK updates, dependency refreshes,
extra toolchains, emulators, Android Studio, repository clones or large downloads
without advance notice. Keep passwords and signing material private.

## Product contract

Independent ATAK APRS Client 0.1.0, com.kd2var.atak.aprsclient, may coexist with
APRSImport. Preserve native appearance and symbol tables. No APRSdroid backend,
intents, runtime or GPL implementation. Retain TAK-X engine and tests. Java,
standard Android controls and ATAK panes. No Compose, web UI or separate modem.

* One RF selection (AGWPE TCP preferred for Dire Wolf, KISS TCP, Bluetooth SPP,
  APRS.fi BLE KISS or USB serial) and independent APRS-IS. Both stopped at launch.
  Manual Start/Stop, no persistent start flag or retry loops. Power loss should
  give one concise status. Closing the pane leaves links running. Stop cancels
  that link's pending work, scheduled beacons, object and bulletin transmissions,
  retries and ACKs. Unload must close everything and preserve durable history.
* Graywolf is optional. Package com.nw5w.graywolf confirmed from its Android
  Gradle file. Open explicitly. Modem-backed 1200 AFSK, 127.0.0.1:8001 KISS,
  editable channel. No IS/connected forwarding, iGate, digipeat or modem startup
  assumptions. Distinguish app visibility, socket reachability and packet flow.
* Use GeoChat for APRS personal contacts only. Never use conversationName,
  ATAK callsign or device name to address or originate APRS. No ordinary CoT
  or GeoChat forwarding, automatic marker sync, digipeating, iGate or RF/IS bridge.
  Explicit confirmed selected-point publication is the only TAK point conversion.
  Personal messages, service commands including ANSRVR, groups, bulletins, ACKs
  and retries are RF only. IS-only responses cannot settle RF retries. IS
  transmission is opt-in and verified for local beacons/objects only.
* Retain WXBOT, WHOIS, SMS, WLNK-1, REPEAT, MPAD, ANSRVR and FIND. Group
  subscriptions are separate from ANSRVR membership. ALL/CQ/QST are seeded once.
  Preserve custom groups, deletions, unread state, history, reply ACK, rejection,
  retry and duplicate policy. Use a dedicated safe group and bulletin pane.
* Native local markers, overlays, station sorting, local timestamps, APRS Info,
  history, weather, Mic-E, path, reception transport, voice field, received items
  and objects, create/edit/repeat/kill publication, monitor and settings. Default
  60-minute stale threshold and 24-hour retention. Restore original heard times.
* Independent APRS callsign, SSID, destination, symbol, path, comment and optional
  monitored voice frequency. Blank by default, FFF.FFFMHz prefix, 43 printable
  ASCII characters combined. Never tune the radio. Manual by default, fixed and
  SmartBeaconing plus Send Beacon Now. Valid fresh ATAK position for every beacon.
  No manual, stale, simulated, historical or compass-as-course inputs. Fixed mode
  tolerates unknown speed, moving Smart needs speed, corners need valid course.
  5/60 mph, 1800/120 seconds, 28 degrees, slope 26 scaled to 260, 30 s minimum
  turn time. Exactly 5 mph gives 1440 seconds. Shortest angle, no low-speed turns,
  no backlog on recovery. External GPS should follow ATAK's selected live source.
* Original transparent tower, waves, pin and APRS lettering. Compare actual toolbar
  next to APRSImport and Aircraft Monitor on phone. Preserve the existing APRS
  artwork and notices. Review symbol provenance before public distribution only.

## Source map and implementation

Java core under core/src/main/java/org/takx/aprs. The agwpe, kiss, is, core,
receive, station and transport packages are derived from TAK-X. The plugin package
retains PluginSession, MessageService, BroadcastStore, StationStore, EntityStore,
PublishedObjects, ObjectSchedule, PublicationDispatch, BeaconScheduler, PacketMonitor
and ServiceCatalog. MobileBeacon, SmartBeaconing, VoiceFrequency and ChatRoute
implement mobile policy independently of Android. StationRepository is authoritative.
The app and Java core share the internal plugin package for package-private access.

Manifest and assets/plugin.xml point to com.kd2var.atak.aprsclient.AprsClientPlugin.
Android sources under app/src/main/java/org/takx/aprs/plugin include AtakClient
(toolbar, lifecycle, workers and callbacks), ClientPane (mobile controls),
DeviceKiss (native Bluetooth and USB), Navigation (5.6.0 provider), StationMap
(local internal CoT and user icons) and adapted AprsContact, AprsGeoChatBridge,
AprsChatConnector and AprsConnectorHandler. Resource plugin_icon.xml is original.
The four inherited dark-button drawables are required by styles.xml.

## Build and tests

Verified SDK archive at /home/scott/Downloads/ATAK-CIV-5.6.0-SDK.zip extracted to
.sdk/ATAK-CIV-5.6.0-SDK. SDK ff63048 (1762590630), atak.apk 5.6.0.RC (ff63048e),
template targets 5.6.0, main.jar contains the provider framework. TakDev is local.
.sdk contains private distribution material and must remain ignored. The desktop
installed /home/scott/Downloads/platform-36_r02.zip into /home/scott/Android/Sdk.
SHA1 2c1a80dd4d9f7d0e6dd336ec603d9b5c55a6f576. An earlier sandbox-local
.sdk/android fallback is unused. local.properties points to the shared SDK.
Temurin 17, cached Gradle 8.14.3 bin, AGP 8.13.0, compile/build tools 36,
target 34, min 26, JUnit 4.13.2, desugar_jdk_libs 2.0.3. The original min 21
template was raised to 26 for java.nio.file use. Confirm runtime compatibility.
The debug signing config reads the development SDK sample, never expose its values.

Standard build from a normal desktop terminal (no custom APK process):

```bash
cd /home/scott/Projects/atak-aprs-client
export JAVA_HOME=/usr/lib/jvm/temurin-17-jdk-amd64
export PATH="$JAVA_HOME/bin:$PATH"
./scripts/desktop-build.sh --offline :core:test :app:assembleCivDebug
```

Use --offline before task names once dependencies are cached. Script reuses
~/.gradle, records build/desktop-gradle.log and disables Android SDK auto-download.
Do not clean. Version fallback warnings are expected without Git metadata. Check
core/build/test-results/test/TEST-*.xml and app/build/outputs/apk/civ/debug/.
The sandbox restricted loopback and Gradle cache access. Desktop execution
with elevated permissions worked for offline builds, local sockets and ADB.
scripts/check-java.sh runs the same sources directly with javac and JUnit for
sandbox diagnosis. Socket tests need the desktop. No substitute APK build.

Initial desktop reports verified 98/98 passed, 0 skipped or failed in 18 suites,
including real loopback KISS, AGWPE reconnect and AGWPE shared-link tests.
Sandbox passed 95/98, only the three socket tests blocked. Core tests include
TAK-X transfer plus MobileTest. Test-only desktop artwork fixture remains Java SE.
Desktop message display assertions were ported to ChatRoute.delivery and the
offline ACK fixture queues directly against MessageService with a recording link.
Initial Android resources failed for missing btn_gray. Copied the original
selector and its three dependent drawables. See latest result below.

## Outstanding work and next actions

1. Record the operator's D2 retest in TESTING_CHECKLIST.md. If it fails,
   capture the earliest exception and cause from the affected ATAK process.
2. Before future replacements, verify package, signing, test reports and hash.
   Update only the development phone with adb install -r and verify its base.apk
   checksum. Restart ATAK and confirm actual plugin loading in logcat.
3. Check logcat, toolbar screenshots and readability, pane sizing, map overlays,
   stale restoration, large station lists, contact coexistence and unloading.
   Verify GeoChat conversationId, sender and reply bundles, mark-read behavior,
   service responses, duplicate notifications, group isolation, delivery retry,
   object ownership and confirmed selected point behavior. Never relax UID checks
   to display-name routing. Exercise two isolated local test servers and forced
   link failures, stop races, power loss and lifecycle restart. Check stored settings.
4. Verify effective ATAK Bluetooth permissions, URI/package visibility and USB
   grants when hardware is available. Classic SPP UUID 00001101-0000-1000-8000-00805F9B34FB on paired UV-Pro
   and VR-N7500. BLE only the APRS.fi documented service, no hardware confirmed.
   DeviceKiss uses native single-function CDC ACM 8N1. Other serial chipsets need
   a licensed driver if required. Test cable removal. Confirm Graywolf modem
   startup, channel, background operation and packet exchange. Audio/PTT needs
   coordinated hardware testing. Physical BLE and USB testing are deferred
   for lack of equipment and do not block private beta signing.
5. Check the selected ATAK GPS source, provider identifier, derived and elapsed
   times, speed units, course validity, external NMEA and manual/simulated sources.
   Internal GPS uses Android last-known data only for corroboration. It may
   suppress valid fixes on some hosts. Validate stationary, turns, driving,
   GPS loss/recovery and screen-off with a disconnected test sink. Explicit
   approval is required for any actual RF/public network test.
6. Review remaining defects below. Stage 3 will require physical validation,
   independent review, licensing, current TAK.gov requirements and source ZIP
   inspection. scripts/package-source.sh --check is a manifest-only check.
   Do not submit, push or publish without separate authorization.

## Historical builds before D1 and D2

The first standard desktop CivDebug build succeeded in 52 seconds, 42 tasks,
30 executed and 12 up to date. It predates the corrections below. Retain
build/first-civ-debug.log and build/first-civ-debug.apk for comparison only.
The normal output overwritten by the next build is

`app/build/outputs/apk/civ/debug/ATAK-Plugin-atakaprsclient-0.1.0--5.6.0-civ-debug.apk`

First build only, 688229 bytes, SHA-256
`0d6d0018648ef71f432a5160e1f9172970776fb7cca9227782a0c32ccf1351b9`.
Archive, alignment and v2 signature checks passed. Signer matched the SDK's
atak.apk. Check the installed host independently. Inspected compiled metadata
confirmed com.kd2var.atak.aprsclient, ATAK APRS Client, code 1, version
`0.1.0 () - [5.6.0]` with empty Git fallback, com.atakmap.app@5.6.0.CIV,
exported com.atakmap.app.component discovery and singleton IPlugin registration.
Confirmed entry class in DEX, 288 symbol assets, four-path plugin_icon vector
and restored btn_gray resources. INTERNET, legacy Bluetooth through API 30,
CONNECT and SCAN with neverForLocation declared. BT, LE and USB hardware
optional. Graywolf query is com.nw5w.graywolf. Check effective ATAK process
permissions for Bluetooth, USB device grants, location and notifications.

### Changes after the first APK

* Removed PluginSession's unused EventQueue callback and desktop Bluetooth
  sources from production. Production source scan found no AWT or Swing imports.
  Replaced newer stream, charset and future calls for Android compatibility.
  Corrected APRS-IS software identification, disabled inherited reconnect,
  tightened cancellation on loss and extended transmit monitoring.
* ChatRoute.target requires exactly one namespaced destination. Missing arrays,
  mixed recipients and conflicting conversation IDs fail closed. See SDK
  samples/smsservice SmsDropDownReceiver for destinations. AtakClient checks
  the action, AprsGeoChatBridge.owns checks the actual registered contact
  instance, and resolve validates the canonical address. Check sender UID when
  present and deduplicate successful submissions by message ID when supplied.
  Never fall back to a conversation label or a conversation ID alone.
  Confirm actual ATAK bundles using isolated sinks before live testing.
* MobileSessionTest covers compiled PluginSession desktop references, destination
  ambiguity, Stop and retry cancellation, blocked connect, beacon duplication
  and independent RF/IS routing. Corrected sandbox run in build/final-sandbox.log
  had 100 passes of 104. Four SocketException failures were Operation not
  permitted on loopback, including the three previously passing desktop tests
  and new independentLinksAndInternetMessagesNeverGateToRadio. Both new safety
  checks passed. MobileTest separately passed 7/7. These counts overlap.
  The subsequent 104-test desktop build passed but exposed D1 on Android.

Before installing, check build/desktop-gradle.log and core XML reports for the
new run. Use the project root and verify the replacement artifact.

```bash
apk=app/build/outputs/apk/civ/debug/ATAK-Plugin-atakaprsclient-0.1.0--5.6.0-civ-debug.apk
bt=/home/scott/Android/Sdk/build-tools/36.0.0
stat -c '%s bytes' "$apk"
sha256sum "$apk"
"$bt/apksigner" verify --verbose "$apk"
"$bt/aapt" dump badging "$apk" | head
python3 scripts/check-apk-api.py "$apk"
```

### Outstanding implementation and validation gaps

Beyond the recorded ART and ATAK startup checks, test ordinary TAK, APRSImport, mixed destinations, missing IDs,
duplicate callbacks and received APRS chat with a recording sink. Require zero
unintended sends. Verify group and bulletin notices (currently transient),
personal notifications, unread synchronization and delivery details. Check
received entity removal, transport attribution across restarts (currently
in memory), monitor filtering, pause and clear controls and station details.
USB support is limited to CDC ACM. BLE hardware compatibility is unknown.
Validate external GPS source identification and simulated input rejection,
including hosts with incomplete metadata. Verify loss, Stop and unload during
pending writes and schedules. APRS-IS TCP is unencrypted and the passcode is
stored in private preferences without additional encryption. Keep logs and
screenshots free of credentials. The isolated tests did not use live RF or public
APRS-IS. Signing readiness has not been established.

## Stage 2 update · 2026-12-23 · Android packet crash

The first corrected desktop run passed 104/104. Its APK (SHA-256
a96b0ae44ac71a6d3e023b88ef6a65c45f9298a2fe000e921beda34781a3e182)
loaded on the Android 12 Pixel 3a alongside APRS Import after Sync Packages
and explicit enablement. **Do not use that APK for packet tests.** Manual
AGWPE testing exposed NoSuchMethodError on aprs-agwpe and aprs-beacon at
Ax25Decoder.address line 150. StringBuilder.isEmpty() survived D8 and needs
API 35. Use length() > 0. No other matching builder/buffer/CharSequence
calls were found. Incoming RF and IS callbacks and post-write TX monitor
callbacks now isolate RuntimeException and log operation and exception class
without payloads. Errors propagate. Do not retry an already submitted packet
because a diagnostic callback failed.

Run scripts/desktop-build.sh with --offline as above, then run

    python3 scripts/check-apk-api.py app/build/outputs/apk/civ/debug/*.apk

Use the cached desktop script directly. The wrapper can download Gradle even
with --offline. Desktop JUnit checks protocol and failure handling only.
The APK check compares packaged DEX platform types, fields and method
descriptors with SDK 36 data/api-versions.xml at API 26, after desugaring.
It excludes DEX annotation metadata and checks that platform Flow references
are confined to generated j$ conversion wrappers via dexdump. This static
screen does not exercise reflection, runtime linking or hardware. The old
build/dex-audit.py excluded isEmpty and is insufficient. AGP lintCivDebug
requires uncached lint-gradle 31.13.0. Do not fetch it on the hotspot.

See TESTING_CHECKLIST.md for the replacement build and device evidence.
Operator retest required for incoming AGWPE and beacon processing. No live
transmission is authorized by this handoff.

D1 replacement SHA-256 55262d248c3ff152adf7982dc67475d7fc3d91e28c4861ea1f0aa5617a5f4ea2.
106/106 passed, standalone SDK lint NewApi/InlinedApi clean, DEX check clean.
Installed and hash verified. ATAK required manual plugin enablement after
restart. Confirmed loaded with both links stopped. FIXED mode was retained.
Starting RF may transmit automatically. Await operator retest.

## Stage 2 update · D2 · 2026-12-23 · Android ICU

The D1 APK above is superseded. Pixel 3a ART reproduced PatternSyntaxException
at AprsMessage.<clinit>:14 on that APK (isolated process 17487). Subsequent
initialization and class-loading errors were consequences. AprsMessage
REPLY_ACK and RESPONSE and AprsBroadcast.groupText now escape the literal
closing brace in two static patterns, two matches and one split. Keep the
wire delimiter unchanged. D1 callback isolation remains. The posted ATAK
notification now has its own runtime exception boundary. GeoChat checks the
self marker and uses locale-independent case. BLE permission loss is handled
during scan, discovery, notification subscription, MTU negotiation and close.
AGWPE and KISS workers handle permission denial without enabling reconnect.

Replacement debug APK in the standard path, SHA-256
fadca43a891b42b69bfc8aad4d9e3129ba4452ff5d82da8eaccc87a4671b6379.
Offline cached desktop build passed 108/108 in 20 suites. After each build run

    python3 scripts/check-apk-api.py app/build/outputs/apk/civ/debug/*.apk
    ./scripts/android-packet-tests.sh DEVELOPMENT_DEVICE_SERIAL

Use a designated development phone only. The second command uses cached
JUnit/Hamcrest, javac and D8 to stage test code in a unique temporary shell
directory. It runs the candidate APK itself under app_process, initializes
all core classes plus four device transport classes and compiles inline
regex literals on ART. Temporary test copies adapt HexFormat, repeat,
writeBytes and Stream.toList fixture helpers. Production DEX is unchanged.
The inline literal scan is a source heuristic, so review computed patterns
manually. The new PacketRuntimeTest exercises the real PluginSession and
AGWPE client on an ephemeral IPv4 loopback port with isolated files, an
in-memory test fix and no ATAK GPS injection. Never point this fixture at
a physical modem. Pixel Android 12 passed 50 tests, 152 class initializations
and 33 inline regex compilations. See build/art.log and build/icu-build.log.
These tests omit the ATAK UI, Android application sandbox and physical links.

Audit notes. Standalone SDK lint ran against both source sets and class
outputs with merged manifest, SDK 36, min 26 and ATAK main.jar. NewApi,
InlinedApi, WrongThread, MissingPermission, InvalidPackage, DefaultLocale
and SimpleDateFormat returned no issues. Gradle lint remains unavailable
offline. No API baseline or NewApi suppression found. MissingClass suppression
covers the ATAK discovery activity. No production AWT/Swing or reflective
desktop loading found. DEX check returned zero flagged references. D8 and
desugar_jdk_libs 2.0.3 handle modern library calls including collector
backports. API checks cannot establish ICU behavior or device permissions.

Local SDK 5.6.0 comparisons included plugintemplate and cotinjector lifecycle,
plugin context, toolbar, PaneBuilder and internal CoT dispatch, smsservice
destinations and receiver cleanup, selfmarkerdata self marker access, framework
location Javadoc for preferred provider, monotonic updates and m/s speed, and
read-only APRSImport toolbar, icon database and chat integration. Host context
owns files, preferences and permission checks. Plugin context supplies assets.
Keep owned destination checks and internal-only marker dispatch. Retest external
GPS, permission revocation, real GeoChat, marker rendering and unload under load.

D2 installed with adb install -r on Pixel 3a. Device base.apk hash matched.
ATAK restarted and automatically loaded the corrected plugin at 10:22:51.
No startup plugin exceptions observed. Both links stopped, FIXED retained.
Operator manual AGWPE retest is next. Do not start links automatically.
