<div align="center">

# RingSpot

**Your phone switches between loud and vibrate by itself: at home, at work, in the car, at night.**

[![CI](../../actions/workflows/ci.yml/badge.svg)](../../actions/workflows/ci.yml)
[![Latest release](https://img.shields.io/badge/download-latest%20release-2ea44f)](../../releases/latest)
[![License: MIT](https://img.shields.io/badge/license-MIT-blue)](LICENSE)
![Android 16 | 17](https://img.shields.io/badge/Android-16%20%7C%2017-3ddc84)
[![Built with AI](https://img.shields.io/badge/built%20with-AI%20assistance-8a63d2)](#how-this-project-was-made)

[Deutsch](#deutsch)

</div>

RingSpot is a small Android app for one job: it sets the ringer to **Loud** or **Vibrate** based on
rules you define. A rule recognizes a situation by a **Wi-Fi network**, a **place on the map**, a
**Bluetooth device** or a **time window**, and sets the ringer mode you chose for it.

It does not run in the background. Android wakes it briefly when something relevant happens, and it
exits again right away.

## Screenshots

<table>
  <tr>
    <td align="center"><img src="docs/screenshots/main.png" width="240" alt="Main screen with rules"><br><sub>Status and rules at a glance</sub></td>
    <td align="center"><img src="docs/screenshots/history.png" width="240" alt="History with details"><br><sub>History: why it switched</sub></td>
    <td align="center"><img src="docs/screenshots/editor.png" width="240" alt="Editing a rule"><br><sub>A rule: Wi-Fi and time window</sub></td>
    <td align="center"><img src="docs/screenshots/howto.png" width="240" alt="How RingSpot works"><br><sub>Built-in explanation</sub></td>
  </tr>
</table>

## Features

- **Four detections.** Wi-Fi network, place (geofence with a radius), Bluetooth device (car audio,
  headphones) and time window (days and hours). A rule can use several of them.
- **And or Or.** By default one detection is enough. With *And*, all of them have to apply, for
  example "office Wi-Fi *and* Monday to Friday, 8 to 5".
- **Order decides.** Like a firewall, the first active rule in the list wins. Drag rules to change
  their priority. When the top rule ends, the next active one takes over.
- **Outside all rules.** When no rule applies, RingSpot leaves the ringer alone, or sets Loud,
  Vibrate or the mode from before, as you choose.
- **Never against you.** Do Not Disturb and silent mode always win: RingSpot does not change anything
  then. A mode you set by hand stays until the next rule change.
- **History.** Every switch with its trigger, the mode before and after, and how each rule stood at
  that moment. Switches that Android delivered late are marked as caught up.
- **Warnings instead of silence.** Missing permissions, location switched off or battery restrictions
  that keep Android from waking the app show up as a card with a button that fixes it.
- **Export and import** of your rules as a CSV file.
- **Optional notifications** for switches, held back switches and problems, each can be turned off.
- English and German.

## How it works

```mermaid
flowchart LR
    subgraph Android
        W[Wi-Fi connected<br>or lost]
        G[Geofence<br>entered or left]
        B[Bluetooth device<br>connected or disconnected]
        T[Approximate alarm<br>at a time window edge]
    end
    W & G & B & T --> APP["RingSpot<br><i>wakes up for a moment</i><br>checks the rules in order"]
    APP --> R[Ringer mode<br>Loud or Vibrate]
    APP --> H[History]
```

RingSpot tells Android once which events it is waiting for, then exits. When one of them happens,
Android starts the app for a fraction of a second. It updates the state of the affected rule, picks
the first active rule in the list and sets its mode, but only if that is a change.

Android does not tell sleeping apps that Wi-Fi was disconnected. RingSpot therefore leaves a job
with Android that only runs once the phone is online through mobile data, which means Wi-Fi is gone.
Dropouts shorter than about a minute are ignored.

Details are in the app under *Settings → How RingSpot works* and in [SPEC.md](SPEC.md) (German).

## Battery

- No background service, no foreground notification, no wake locks, no polling. One exception:
  while a rule's Wi-Fi is connected but has no internet (car, printer), a job checks about every
  15 minutes whether that Wi-Fi is still there, since Android reports nothing when it goes away.
- No location requests of its own in the background. Places use the system's geofencing, which
  Android runs anyway.
- Time windows use approximate alarms, so Android can batch them with other work.
- At most one waiting job per purpose, cancelled as soon as it is no longer needed.

## Permissions

RingSpot asks for each permission only when a rule needs it.

| Permission | Why |
|---|---|
| `ACCESS_FINE_LOCATION`, `ACCESS_COARSE_LOCATION` | Android only reveals the Wi-Fi name with location access. Also needed for places. Only requested once a rule uses Wi-Fi or a place. |
| `ACCESS_BACKGROUND_LOCATION` ("Allow all the time") | Read the Wi-Fi name and receive geofence events while the app is closed |
| `BLUETOOTH_CONNECT` ("Nearby devices") | List paired devices and notice them connecting. Only requested once a rule uses Bluetooth. Never used to scan. |
| `POST_NOTIFICATIONS` | Only requested when you switch notifications on |
| `ACCESS_WIFI_STATE`, `ACCESS_NETWORK_STATE` | Notice Wi-Fi changes |
| `RECEIVE_BOOT_COMPLETED` | Register the events again after a reboot |

**Deliberately not requested:** Internet, foreground service, wake lock, exact alarms, Do Not Disturb
access. The build removes these even if a library asks for them.

## Privacy

- **No Internet permission.** Nothing leaves the phone: no telemetry, no analytics, no ads.
- Wi-Fi names, places and Bluetooth devices are stored only in the app's private storage.
  Backups are switched off, so they do not end up in a cloud backup either.
- The location is read once and only when you tap "Use current location" while the app is open.

## Requirements

- A phone with **Android 16 or 17**. Developed and tested on one device with Android 16.
- **Google Play services** for places (geofences). Wi-Fi, Bluetooth and time windows work without them.

## Installation

1. Download `ringspot-<version>.apk` from the [latest release](../../releases/latest) on the phone.
2. Open it and allow installing apps from this source once.
3. Open RingSpot, create your first rule and grant the permissions it asks for.

**Updates** install over the previous version. Your rules and permissions stay. Every release is
signed with the same key, which exists only as an encrypted secret of this repository's release
workflow.

### Verifying a release (optional)

Releases are built by GitHub Actions directly from the tagged commit, and each comes with a signed
build provenance attestation. With the [GitHub CLI](https://cli.github.com/) you can check that a
download was built from this repository:

```powershell
gh attestation verify ringspot-<version>.apk --repo christian1297/RingSpot
```

`SHA256SUMS` in the release lists the checksum of the APK.

## Building from source

Requirements: Android Studio (for its JDK) and the Android SDK with platform 37.2, Build-Tools 37.0.0
and platform-tools.

```powershell
.\build.cmd                     # unit tests and the optimized test version "RingSpot Dev"
.\scripts\install-dev.ps1       # install it on the connected phone
```

The test version has its own package name (`…ringspot.dev`) and the debug key, so it can be
installed next to the release version. The scripts find the JDK and SDK in Android Studio's default
locations, or use `JAVA_HOME` and `ANDROID_HOME` if they are set.

Before every push, [`scripts/check-private.ps1`](scripts/check-private.ps1) looks for e-mail
addresses, Bluetooth addresses and coordinates. CI runs it as well.

## Limitations

- Wi-Fi loss is only noticed through mobile data. Without mobile data, RingSpot notices it at the
  next other event (place, Bluetooth, time window) or when you open the app. Leaving a Wi-Fi
  without internet is noticed up to about 15 minutes late.
- Time windows are approximate: Android may deliver the alarm a few minutes late.
- If Android restricts the app's battery use, events can arrive late or not at all. RingSpot warns
  about it and marks switches that were caught up.
- Not on Google Play or F-Droid. This is a sideloaded hobby project.

## Documentation

- [SPEC.md](SPEC.md): specification and design decisions (German)
- [SECURITY.md](SECURITY.md): reporting a vulnerability

## How this project was made

RingSpot was built with AI assistance. The code, the scripts and the documentation were written by
an AI coding assistant (Claude by Anthropic, using Claude Code), directed by a human who set the
requirements, made the design decisions and tested every version on a real phone. Commits made this
way carry a `Co-Authored-By` line.

## License

[MIT](LICENSE). Bundled AndroidX and Jetpack Compose libraries are under the Apache License 2.0. The
Google Play services location library is proprietary. See [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).

---

## Deutsch

**RingSpot schaltet den Klingelmodus selbst zwischen Laut und Vibration um: zu Hause, bei der
Arbeit, im Auto, nachts.**

Du legst Regeln an. Eine Regel erkennt eine Situation an einem **WLAN**, einem **Ort auf der
Karte**, einem **Bluetooth-Gerät** oder einem **Zeitfenster** und setzt den Modus, den du dafür
gewählt hast. Die erste aktive Regel in der Liste gilt; die Reihenfolge änderst du per Ziehen.
Nicht stören und Lautlos haben immer Vorrang.

- **Akku:** kein Hintergrunddienst, keine Wake Locks, kein Abfragen. Android weckt die App nur
  kurz, wenn sich etwas ändert.
- **Datenschutz:** keine Internet-Berechtigung, nichts verlässt das Telefon, keine Sicherung in
  die Cloud.
- **Berechtigungen** fragt die App erst, wenn eine Regel sie braucht (Tabelle oben).
- **Installation:** `ringspot-<version>.apk` aus dem [neuesten Release](../../releases/latest)
  auf dem Telefon öffnen. Updates werden darüber installiert, die Regeln bleiben erhalten.
- Die App ist auf Deutsch und Englisch. Die ausführliche Beschreibung steht in [SPEC.md](SPEC.md).
