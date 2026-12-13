<div align="center">

# RingSpot

**Your phone switches between loud and vibrate by itself: at home, at work, in the car, at night.**

[![CI](../../actions/workflows/ci.yml/badge.svg)](../../actions/workflows/ci.yml)
[![Latest release](https://img.shields.io/github/v/release/christian1297/RingSpot?label=download&color=2ea44f)](../../releases/latest)
[![License: MIT](https://img.shields.io/badge/license-MIT-blue)](LICENSE)
![Android 16+](https://img.shields.io/badge/Android-16%2B-3ddc84)
[![Built with AI](https://img.shields.io/badge/built%20with-AI%20assistance-8a63d2)](#how-this-project-was-made)

<img src="docs/hero.svg" width="100%" alt="Four rules light up in turn: Home sets Loud, Work sets Vibrate, Car sets Loud, Night sets Vibrate, and the phone follows each change">

</div>

RingSpot sets the ringer to **Loud** or **Vibrate** based on rules you define. A rule recognizes a
situation by a **Wi-Fi network**, a **place on the map**, a **Bluetooth device** or a **time
window**. The app does not run in the background: Android wakes it for a moment when one of these
changes, and it exits again right away.

## Screenshots

<table>
  <tr>
    <td align="center"><img src="docs/screenshots/main.png" width="190" alt="Main screen with rules"><br><sub>Status and rules</sub></td>
    <td align="center"><img src="docs/screenshots/history.png" width="190" alt="History with details"><br><sub>Why it switched</sub></td>
    <td align="center"><img src="docs/screenshots/editor.png" width="190" alt="Editing a rule"><br><sub>Wi-Fi and time window</sub></td>
    <td align="center"><img src="docs/screenshots/howto.png" width="190" alt="How RingSpot works"><br><sub>Built-in explanation</sub></td>
  </tr>
</table>

## Features

- **Four detections:** Wi-Fi, place (geofence), Bluetooth device and time window. A rule can combine
  them: one is enough by default, or all of them have to apply ("office Wi-Fi *and* Mon to Fri, 8
  to 5").
- **Order decides:** the first active rule in the list wins. Drag to reorder. A
  fixed last entry, *Outside all rules*, decides what happens when none applies.
- **Respects you:** Do Not Disturb and silent mode always win, and a mode you set by hand stays until
  the next rule change.
- **History:** every switch with its trigger and how each rule stood at that moment.
- **Warnings instead of silence:** missing permissions, location off or battery restrictions show up
  as a card with a button that fixes it.
- CSV export and import, optional notifications, English and German.

## How it works

```mermaid
flowchart LR
    subgraph Android
        W["Wi-Fi<br>connected or lost"]
        G["Place<br>entered or left"]
        B["Bluetooth device<br>connected or disconnected"]
        T["Time window<br>starts or ends"]
    end
    W & G & B & T --> APP["<b>RingSpot</b><br><i>wakes up for a moment</i><br>checks the rules in order"]
    APP --> R["Ringer mode<br><b>Loud</b> or <b>Vibrate</b>"]
    APP --> H[History]

    classDef ev fill:#E3F0FA,stroke:#2B8BC4,color:#0B2F47
    classDef app fill:#2B8BC4,stroke:#0B5E8E,color:#FFFFFF
    classDef out fill:#FFF3D6,stroke:#F0AE00,color:#3A2800
    class W,G,B,T ev
    class APP app
    class R,H out
    style Android fill:transparent,stroke:#8C9BA8,stroke-dasharray:4 4
```

RingSpot registers these events with Android once and then exits. Android cannot filter Wi-Fi
networks or Bluetooth devices by name, so RingSpot also wakes up for other ones and stops right
away. It runs only for a fraction of a second per event. When no rule is active, *Outside all rules*
decides. How each detection works in detail is explained in the app under *Settings → How RingSpot
works*.

## Battery and privacy

- No background service, no wake locks, no polling. RingSpot only hooks into events Android handles
  anyway: network changes, Bluetooth connections, Play services geofencing and approximate alarms.
  The one exception: while a rule's Wi-Fi has no internet (car, printer), a job checks about every
  15 minutes whether it is still there, because Android reports nothing when it goes away.
- **No Internet permission.** Nothing leaves the phone: no telemetry, no analytics, no ads. Backups
  are off, so your Wi-Fi names and places do not end up in a cloud backup either.
- The location is read only when you tap *Use current location* in the open app.

## Permissions

Each permission is requested only once a rule needs it.

| Permission | Why |
|---|---|
| Location, precise | Android only reveals the Wi-Fi name with it. Also needed for places. |
| Location, "Allow all the time" | Wi-Fi name and geofence events while the app is closed |
| Nearby devices (`BLUETOOTH_CONNECT`) | List paired devices and notice them connecting. Never scans. |
| Notifications | Only if you switch notifications on |
| Wi-Fi and network state, run at startup | Notice Wi-Fi changes, register events again after a reboot |

**Not requested:** Internet, foreground service, wake lock, exact alarms, Do Not Disturb access. The
build removes them even if a library asks for them.

## Installation

Requires **Android 16 or newer**. Places need **Google Play services**; Wi-Fi, Bluetooth and time
windows work without them.

1. Download `ringspot-<version>.apk` from the [latest release](../../releases/latest) on the phone.
2. Open it and allow installing apps from this source. Play Protect may warn about an unknown app,
   because RingSpot is not on Google Play.
3. Open RingSpot, create your first rule and grant the permissions it asks for.

Updates install over the previous version and keep your rules. Every release is built by GitHub
Actions from the tagged commit and signed with the same key, which exists only as an encrypted
secret of this repository. To check a download with the [GitHub CLI](https://cli.github.com/):

```sh
gh attestation verify ringspot-<version>.apk --repo christian1297/RingSpot
```

## Limitations

- **Places and time windows** switch a few minutes late, not to the second.
- **Leaving a Wi-Fi** is noticed through mobile data. Without it (data off, airplane mode, no SIM),
  a Wi-Fi-only rule stays active until the next other event or until you open the app. Adding a
  place to the rule closes this gap. Leaving a Wi-Fi without internet is noticed up to 15 minutes
  late.
- **Do Not Disturb:** if it was on when a rule started, RingSpot does not switch afterwards when Do
  Not Disturb ends. The home screen offers a button for it.
- **Battery restrictions:** if Android or the manufacturer restricts the app, events arrive late or
  not at all. Android also pauses apps that have not been opened for months. RingSpot warns about
  both.
- Developed and tested on one phone with Android 16. Not on Google Play or F-Droid.

## Building from source

Windows with Android Studio (for its JDK) and the Android SDK with platform 37.2, Build-Tools 37.0.0
and platform-tools.

```powershell
.\build.cmd                     # unit tests and the optimized test build "RingSpot Dev"
.\scripts\install-dev.ps1       # install it on the connected phone
```

The test build has its own package name (`…ringspot.dev`), so it installs next to the release. The
scripts find JDK and SDK in Android Studio's default locations, or use `JAVA_HOME` and
`ANDROID_HOME`.

## Contributing

Issues with bug reports and ideas are welcome. Before a push,
[`scripts/check-private.ps1`](scripts/check-private.ps1) checks for e-mail addresses, Bluetooth
addresses and coordinates; CI runs it as well. Security issues: see [SECURITY.md](SECURITY.md).
The design decisions are documented in [SPEC.md](SPEC.md) (German).

## How this project was made

RingSpot was built with AI assistance. The code, the scripts and the documentation were written by
an AI coding assistant (Claude by Anthropic, using Claude Code), directed by a human who set the
requirements, made the design decisions and tested every version on a real phone. Commits made this
way carry a `Co-Authored-By` line.

## License

[MIT](LICENSE). Bundled AndroidX and Jetpack Compose libraries are under the Apache License 2.0; the
Google Play services location library is proprietary. See [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
