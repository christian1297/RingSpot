# Security policy

RingSpot has no Internet access and keeps all rules on the phone. It stores Wi-Fi names, places and
Bluetooth devices, so reports about leaking that data are taken seriously.

## Reporting a vulnerability

Please **do not open a public issue**. Use GitHub's private vulnerability reporting instead:
*Security* tab of this repository → *Report a vulnerability*.

Please include the RingSpot version, the Android version and the steps to reproduce.

## Scope

Of particular interest:

- ways for another app to read RingSpot's rules or history, or to make it switch the ringer;
- broadcasts or intents that RingSpot accepts from other apps;
- personal data (Wi-Fi names, coordinates, device addresses) ending up in logs, notifications,
  exported files or backups.

Out of scope: attacks that already require root, an unlocked bootloader or an authorised ADB
connection. Those have full control over the phone without RingSpot.

## Supported versions

Only the latest release receives fixes.
