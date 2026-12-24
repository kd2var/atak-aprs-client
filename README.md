# ATAK APRS Client

**Version 0.1.0 — Beta**

A standalone Automatic Packet Reporting System (APRS) plugin for
ATAK-CIV 5.6.0.

ATAK APRS Client allows amateur radio operators to send and receive APRS
traffic directly within ATAK using an external radio and TNC, a software
TNC, or APRS-IS.

APRSdroid and TAK-X are not required.

## Features

- Display APRS stations and objects on the ATAK map.
- View station position, speed, course, weather, digipeater paths,
  comments and reported voice frequencies.
- Send and receive personal APRS messages through ATAK GeoChat.
- View APRS message acknowledgments and delivery status.
- APRS group messaging and ANSRVR support.
- Create, save, edit, transmit and receive APRS bulletins.
- Manual, fixed-interval and SmartBeaconing position reports.
- Display your own transmitted APRS position on the map.
- Publish selected ATAK map points as APRS objects.
- Complete primary and alternate APRS symbol selection.
- Raw APRS packet monitor with transmit and receive filters.
- Persistent station, message, object and beacon histories.
- Independent RF and APRS-IS connections.
- Configurable message and bulletin notifications.

## Supported Connections

| Connection | Typical use |
| --- | --- |
| AGWPE TCP | Dire Wolf software TNC |
| KISS TCP | Local or remote network-connected TNC |
| Bluetooth Classic KISS | Compatible Bluetooth radios and TNCs |
| Bluetooth LE KISS | Devices supporting the APRS.fi BLE KISS protocol |
| USB Serial KISS | Compatible USB CDC ACM serial TNCs |
| Graywolf | External Android software TNC |
| APRS-IS | Internet-based APRS network |

RF and APRS-IS may operate independently or simultaneously.

## Requirements

- ATAK-CIV 5.6.0.
- A compatible Android device.
- An appropriately signed version of the plugin.
- An amateur radio license for amateur radio transmissions.
- A compatible radio and TNC for RF operation.
- Internet connectivity for APRS-IS operation.

The plugin does not include a software modem. External hardware or
software is required to transmit and receive APRS over RF.

## Getting Started

1. Install the signed ATAK APRS Client plugin.
2. Open ATAK and enable the plugin in Package Management if necessary.
3. Open the APRS Client using the radio tower icon in the Tools menu.
4. Configure your amateur radio callsign and SSID.
5. Select and configure your preferred RF connection.
6. Configure your APRS symbol, beacon comment and digipeater path.
7. Press Start RF when ready to connect.

Both RF and APRS-IS connections start in the stopped state.

Your APRS callsign and SSID are configured independently of your ATAK
callsign. Changing your ATAK callsign does not change your APRS identity.

Closing the APRS Client panel does not disconnect an active connection.
Use Stop RF or Stop APRS-IS to disconnect.

## Connection Status Indicator

A small APRS indicator appears near the ATAK position information box.

| Color | Meaning |
| --- | --- |
| Green | Connected |
| Yellow | Connecting |
| Red | Stopped or disconnected |

Tap the indicator to open the APRS Client Controls.

RF status takes priority when an RF connection is active or has failed.
Check the Controls view for the individual status of each connection.

A connected TNC does not necessarily mean that the radio is successfully
transmitting or receiving over the air.

## Configuring RF Connections

### Dire Wolf — AGWPE TCP

AGWPE is the recommended connection method when using Dire Wolf.

1. Start Dire Wolf on your computer or Raspberry Pi.
2. Ensure its AGWPE network interface is enabled.
3. Select AGWPE TCP in the APRS Client.
4. Enter the IP address or hostname of the Dire Wolf system.
5. Enter the AGWPE port, normally 8000.
6. Press Start RF.

### KISS TCP

Use this option with a compatible network-accessible KISS TNC.

1. Select KISS TCP.
2. Enter the TNC hostname or IP address.
3. Enter its TCP port, commonly 8001.
4. Select the appropriate KISS channel.
5. Press Start RF.

The TNC may be running on the Android device itself or another device
accessible over the network.

### Bluetooth Classic KISS

Use this option with radios and TNCs supporting Bluetooth Classic
Serial Port Profile (SPP) KISS.

1. Pair the radio or TNC with Android.
2. Enable KISS mode on the radio or TNC if required.
3. Select Bluetooth Classic KISS.
4. Grant Bluetooth permissions when requested.
5. Select the paired device.
6. Press Start RF.

The BTECH UV-Pro has been used successfully during development.

Some radios may delay or prevent transmissions depending on their
squelch and channel-busy behavior. Verify actual RF transmission
using an independent receiver.

### Bluetooth LE KISS

Select this option for compatible devices implementing the APRS.fi
Bluetooth LE KISS service.

Grant the required Bluetooth permissions, select the compatible
device and connect.

This option does not support arbitrary proprietary Bluetooth LE
radio control interfaces.

Physical BLE testing remains pending.

### USB Serial KISS

Connect a compatible USB CDC ACM serial TNC using an appropriate
USB OTG connection.

Select USB Serial KISS, configure the serial connection and grant
Android USB access when requested.

The current implementation supports single-port CDC ACM devices
using 8N1 serial communication.

Vendor-specific FTDI, CP210x and CH34x serial chipsets are not
supported by the current native USB serial adapter.

Physical USB serial KISS testing remains pending.

## Using Graywolf

[Graywolf](https://github.com/chrissnell/graywolf) is an optional,
independent Android software TNC.

It allows APRS Client to communicate with a radio through compatible
audio and PTT hardware.

In Graywolf:

1. Configure your radio audio input, output and PTT.
2. Configure a 1200-baud AFSK modem channel.
3. Enable the TCP server in Modem mode.
4. Configure local-only KISS TCP on port 8001.
5. Disable independent APRS beaconing, digipeating, iGate operation,
   APRS-IS forwarding and connected-mode forwarding.
6. Start the modem.

In ATAK APRS Client:

1. Select the Graywolf connection option.
2. Use address 127.0.0.1 and port 8001.
3. Select the appropriate KISS channel.
4. Press Start RF.

Graywolf must be configured and running separately.

A successful TCP connection does not confirm that the modem,
USB audio interface or radio PTT is functioning.

Graywolf is not bundled with this plugin.

[Download Graywolf](https://github.com/chrissnell/graywolf/releases)

## APRS-IS

APRS-IS allows you to receive APRS traffic over the Internet
without a radio.

Configure an APRS-IS server, port, callsign, passcode and reception
filter in the APRS-IS settings.

A radius filter limits the amount of traffic received. If a live
GPS position is unavailable, configure a filter center manually.

Begin with receive-only operation. Enable permitted publication
only when you intend to transmit your own APRS beacons or objects
to APRS-IS.

APRS-IS has its own Start and Stop controls and may operate
simultaneously with an RF connection.

Standard APRS-IS TCP connections are unencrypted. The configured
passcode is stored in ATAK's private application settings.

Personal messages, acknowledgments, group messages, bulletins
and ANSRVR commands are transmitted over RF only.

## Beaconing

The plugin uses ATAK's available live position information
for automatic position reporting.

Configure your:

- APRS callsign and SSID.
- APRS symbol and optional overlay.
- Beacon comment.
- Digipeater path.
- Optional monitored voice frequency.
- Beaconing mode.

For example, a monitored voice frequency can be entered as 146.520.

Choose a digipeater path appropriate for your local APRS network.

### Manual Beaconing

Manual beaconing is the default mode.

Press Send Beacon Now to submit your current position using
the configured APRS identity and beacon settings.

### Fixed-Interval Beaconing

Fixed mode transmits position reports at a configured interval.

Intervals are entered in minutes. Fractional values are supported;
for example, 0.5 represents 30 seconds.

### SmartBeaconing

SmartBeaconing adjusts the beacon interval according to movement
and can transmit additional position reports during significant turns.

The default settings are:

| Setting | Default |
| --- | --- |
| Slow speed | 5 mph |
| Fast speed | 60 mph |
| Slow interval | 15 minutes |
| Fast interval | 2 minutes |
| Minimum turn time | 15 seconds |
| Minimum turn angle | 10 degrees |
| Turn slope | 240 |

These settings can be adjusted for your operating requirements.

Automatic beaconing requires a valid live position.

Your own APRS map marker represents your last successfully
submitted APRS position report. It does not continuously follow
your ATAK self marker.

The beacon history provides separate transmitted and received
position reports and transmission reasons.

## Viewing APRS Stations

Open the Stations view to browse received APRS stations.

Select a station to view its available information, including:

- Callsign and SSID.
- Position.
- Speed and course.
- Last heard time.
- Digipeater path.
- Beacon comment.
- Reported voice frequency.
- Weather information, when available.
- Reception history.

APRS station markers also provide radial menu actions:

- APRS INFO opens the station information dialog.
- The APRS envelope opens the station's APRS GeoChat conversation.

Station retention and map visibility can be configured in Settings.

## Personal Messaging

Select an APRS station and use its APRS envelope action to open
an APRS GeoChat conversation.

Enter your message and send it using the APRS conversation.

An active RF connection is required.

The plugin's Messages view provides additional delivery information,
including APRS message numbers, acknowledgments and retry status.

An APRS acknowledgment indicates a protocol acknowledgment.
It does not mean that the recipient has personally read the message.

Native GeoChat history and the plugin's message history are
maintained separately in this beta.

Ordinary ATAK GeoChat messages are not automatically transmitted
over APRS.

## Group Messaging

The Groups view allows you to configure APRS group destinations.

Default groups include ALL, CQ and QST.

Group messages use the configured RF connection. ANSRVR service
support is also available for compatible APRS group operations.

Group notification preferences can be configured independently
of personal message notifications.

## Bulletins

Open Bulletins to access two separate lists.

### My Bulletins

Create and save your own outgoing APRS bulletins.

Saved bulletins can be edited, deleted or transmitted using
Send over RF.

Saving a bulletin and transmitting it are separate operations.
An active RF connection is required for transmission.

### Received Bulletins

View announcements received from other APRS stations.

Received bulletins can be deleted locally without closing
the bulletin list.

Bulletin notifications can be enabled or disabled in Settings.

## APRS Objects

ATAK map points can be manually published as APRS objects.

1. Place or select a map point.
2. Select Publish Selected Point as APRS Object.
3. Review the object name, position, symbol and comment.
4. Select the desired publication settings.
5. Confirm publication.

The APRS Client Symbols collection provides APRS symbols for
use with the ATAK point dropper.

For unrecognized map icons, manually select the appropriate
APRS symbol before publishing.

### My Published Objects

Review and manage your own published APRS objects.

Use Kill to request removal of an object from remote APRS stations.

Deleting an object locally stops its local publication scheduling
but does not remove copies already received by other stations.

Object kill behavior is a known beta issue. Remote removal may
not occur as expected.

### Received Objects

Received APRS objects are maintained separately from your
own published objects.

Local removal of a received object does not transmit an
object kill packet.

## Packet Monitor

The packet monitor displays incoming and outgoing APRS traffic.

Use the available filters to inspect transmitted packets,
received packets and beacon traffic.

Packets can be inspected and copied for troubleshooting.

Additional transport diagnostics can be enabled in Settings
when needed.

A transmitted packet in the monitor indicates submission to
the transport. It is not independent proof of over-the-air
transmission.

## Notifications

Personal message notifications are enabled by default.

Group and bulletin notifications are disabled by default
and can be enabled independently in Settings.

## Operating Boundaries

ATAK APRS Client is an APRS client, not a general-purpose
TAK-to-APRS gateway.

- Ordinary TAK Cursor-on-Target traffic is not automatically
  forwarded to APRS.
- Ordinary ATAK GeoChat conversations are not automatically
  forwarded to APRS.
- Publishing a TAK map point as an APRS object requires
  an explicit user action.
- APRS messaging, group traffic, bulletins and acknowledgments
  are RF only.
- The plugin does not implement automatic digipeating or iGate
  forwarding.

Operators are responsible for complying with applicable amateur
radio regulations and local APRS operating practices.

## Beta Status and Known Limitations

Version 0.1.0 is an initial beta release.

- Remote APRS object removal using Kill requires further
  investigation.
- Native GeoChat does not display all APRS delivery details.
  Use the plugin's Messages view for those details.
- Native GeoChat and plugin message histories must be deleted
  separately.
- Bluetooth LE and USB serial KISS physical testing is pending.
- Extended Graywolf and USB audio hardware reliability testing
  is pending.
- Some radio-specific KISS transmission behavior depends on
  radio firmware, squelch and channel-busy settings.
- Additional tablet and long-duration operational testing
  is planned.

AGWPE, Bluetooth Classic KISS and Graywolf localhost KISS
have been used successfully during development.

Not all supported connection types have completed physical
validation on the final beta candidate.

## Building From Source

This section is intended for developers.

### Build Requirements

- JDK 17.
- Gradle 8.14.3.
- Android Gradle Plugin 8.13.0.
- Android SDK platform and Build Tools 36.
- ATAK CIV 5.6.0 SDK.

Create a private local.properties file containing:

- sdk.dir: Android SDK directory.
- sdk.path: Extracted ATAK SDK directory.
- takdev.plugin: Path to atak-gradle-takdev.jar.

Keep the SDK template and matching development signing material
inside the local SDK.

Never commit SDK files, local.properties or signing credentials.

Build using the configured local Gradle cache:

    ./scripts/desktop-build.sh --offline :core:test :app:assembleCivDebug

APK outputs are located under:

    app/build/outputs/apk/civ/debug/

Development APKs require an ATAK host that accepts their
development signature.

The Android application ID is:

    com.kd2var.atak.aprsclient

### Source Packaging

The project includes a source packaging script.

Inspect the source manifest using:

    ./scripts/package-source.sh --check

Run the script without arguments to create the source archive.

Review the archive contents and current TAK.gov submission
requirements before submitting.

## Project Background

ATAK APRS Client builds on the development experience and
APRS functionality of two related projects:

- [APRSImport for ATAK](https://github.com/kd2var/aprsdroid-atak-plugin)
- [TAK-X APRS Client](https://github.com/kd2var/TAKX-APRS-Client)

This is a separate standalone plugin and does not require
either project to be installed.

## Feedback

Please report reproducible issues through the project's
GitHub Issues page.

When reporting an issue, include the plugin version, ATAK version,
Android version, connection type and relevant diagnostic information.

Remove private information and credentials from diagnostic logs
before sharing them.
