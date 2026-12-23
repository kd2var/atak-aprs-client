# ATAK APRS Client 0.1.0

Standalone ATAK CIV 5.6.0 development plugin. The Android application ID is
`com.kd2var.atak.aprsclient`. No APRSdroid or TAK-X installation is required.

## Build

Use JDK 17, Gradle 8.14.3 binary, AGP 8.13.0, Android platform and Build
Tools 36, plus the ATAK CIV 5.6.0 SDK. Create a private local.properties with
`sdk.dir` pointing to the Android SDK, `sdk.path` pointing to the extracted
ATAK SDK directory and `takdev.plugin` pointing to its atak-gradle-takdev.jar.
Keep the SDK template and matching development signing material inside that SDK.
Never commit the SDK, local.properties or signing credentials.

Run `./gradlew :core:test :app:assembleCivDebug`. Use `--offline` once cached.
The standard outputs are under app/build/outputs/apk/civ/debug. Build a debug
plugin for an ATAK host that accepts its development signature. Do not overwrite
an existing host app or another plugin. The Java core uses JUnit 4.13.2 and
local fake/loopback transports. A socket-restricted environment cannot run all tests.

## Operation

Open the tower icon. Both connections start stopped. Configure your APRS
identity and radio settings separately from ATAK. Stop a link before changing
its endpoint. Closing the pane leaves manually started links active. Unload the
plugin to close both. Start is deliberate and can enable protocol ACKs and any
previously configured automatic publications. Keep hardware disconnected during
simulation. Do not connect a real TNC for testing without authorization.

* AGWPE TCP is preferred for external Dire Wolf. Default port 8000.
* KISS TCP supports local or remote TNCs, typically port 8001. Select the KISS port.
* Classic KISS uses a paired SPP device. UV-Pro and VR-N7500 need validation.
* BLE uses the documented APRS.fi KISS service. Vendor control interfaces are excluded.
* USB uses single-port CDC ACM with 8N1. Vendor-specific FTDI, CP210x and CH34x
  chipsets are not supported by this native adapter. Authorize the selected device.
* APRS-IS uses a radius filter and independent Start/Stop. Provide a filter center
  if GPS is unavailable. Begin receive-only. Verified publication applies to local
  beacons and objects. Standard TCP is unencrypted. The passcode is currently
  stored in the host's private settings directory.

Graywolf is optional. In Graywolf use a modem-backed 1200-baud AFSK channel,
Modem mode, and local-only KISS TCP on 127.0.0.1 port 8001. Disable IS and
connected-mode forwarding, independent beacons, digipeating and iGate. Start
the modem separately and check received packets. App detection, a TCP connection
and working RF audio/PTT are separate checks. Releases are available on
[GitHub](https://github.com/chrissnell/graywolf/releases).

Manual beaconing is the default. Fixed requires a live position. Smart uses
mph and seconds with Kenwood slope scaling. Voice frequency uses 146.520 style
input. Select a table and symbol, or replace the alternate table character with
a valid overlay. GeoChat conversations must be APRS-owned. Service, group,
bulletin, personal and acknowledgment transmissions are RF only. No gateway or
automatic CoT forwarding is implemented. Review the point snapshot and explicitly
confirm any publication. Received objects are separate from saved publications.

## Release review

Run `scripts/package-source.sh --check` to inspect the input manifest. After
release authorization run without arguments, inspect the listed contents and
checksum, extract into an empty directory and repeat the standard build.
Review attribution, symbol provenance, SDK license and current TAK.gov submission
requirements first. No publication or submission is performed by this project.
