# M0 – Ergebnisse der Test-App (Wegwerf-PoC)

Testgerät: Android 16, Play-Dienste 26.45. Test-App `io.github.christian1297.ringspot.poc` (Debug).
Protokoll auf dem Handy: `adb shell run-as io.github.christian1297.ringspot.poc cat files/poc.log`
(SSIDs nur als Kurz-Hash, keine Koordinaten).

## Ergebnisse (2026-12-03, Schreibtisch + Simulation per USB)
| PoC | Ergebnis |
|---|---|
| **PoC-1** SSID im Hintergrund | ✅ `WifiManager.getConnectionInfo().ssid` liefert die SSID auch im Hintergrund. `NetworkCapabilities.transportInfo` liefert `<unknown>` → **Legacy-Weg verwenden.** |
| **PoC-2a** WLAN-Callback per PendingIntent | ⚠️ Meldet nur „verfügbar", nie „verloren" (wie erwartet). **Neu:** Die Anmeldung ist **einmalig** – das System gibt sie **5 s nach dem Zustellen** wieder frei (`dumpsys connectivity`: REGISTER 20:52:20 → RELEASE 20:52:25). Sie feuert außerdem sofort, wenn beim Anmelden schon ein WLAN verbunden ist. |
| **PoC-2b** WLAN getrennt per Job | ✅ Job mit `NETWORK_TYPE_CELLULAR` startete **< 1 s** nach dem Abschalten des WLANs (Handy am USB, also ohne Doze). Im Feldtest mit Akku noch zu bestätigen. |
| **Folgerung 2a+2b** | **Kette statt Daueranmeldung:** W+ (einmalig) → Job „Mobilfunk" planen → Job startet bei WLAN-Verlust → W+ neu anmelden. Kein Polling, keine Schleife. Lücke: direkter Wechsel WLAN A → WLAN B ohne Mobilfunk dazwischen, und WLAN-Verlust ohne Mobilfunk → abgefangen durch Geofence-Ereignisse (die W+ ebenfalls neu anmelden) und beim Öffnen der App. |
| **PoC-3** Standort aus/an | ❌ `android.location.MODE_CHANGED` / `PROVIDERS_CHANGED` kommen bei Manifest-Receivern **nicht** an. → Neu-Registrierung beim Öffnen der App + Warnung. |
| **PoC-4** „Nicht stören" | ✅ Ohne DND: Laut ↔ Vibration ohne Sonderrecht. Mit DND: `SecurityException: Not allowed to change Do Not Disturb state` → vorher Filter prüfen, bei DND nichts tun. |
| Geofence (Play-Dienste) | ✅ Mit Test-Standorten: **ENTER nach 5 s, EXIT nach < 1 s**. Mit `INITIAL_TRIGGER_ENTER` meldet der Geofencer nur, wenn der letzte bekannte Standort im Kreis liegt („initial event filter not matched" sonst). Bei der allerersten Registrierung mit echtem Standort kam kein ENTER – im Feldtest beobachten. |
| `MY_PACKAGE_REPLACED` | ✅ kommt an, Neu-Registrierung funktioniert. |
| Merged Manifest | ✅ Play-Dienste-Bibliothek bringt **keine** zusätzlichen Berechtigungen (kein INTERNET). |
| Cached-App-Freezer | Prozess wird ~1 min nach dem Verlassen eingefroren; System-Broadcasts/Jobs wecken ihn trotzdem (W- Job kam an). |

## Simulation (nur PoC)
Emulator nicht nutzbar (AVD ohne installiertes System-Image; Download ~1,5–2 GB).
Stattdessen am Handy: Knöpfe „Sim: 1,1 km weg" / „Sim: zurück" speisen Test-Standorte in den
Fused-Provider (`appops set … android:mock_location allow`; nach dem Test wieder `deny`).
WLAN-Verlust per `adb shell svc wifi disable` (nur über USB möglich, nicht über WLAN-Debugging).

## Nachttest M1 (RingSpot 0.1.0-dev, 3.12. 21:44 – 4.12. ~07:50, ~10 h auf Akku)
Geprüft per adb aus einer anderen Sitzung:
- Akku gesamt ~4,6 mAh, davon ~4,4 mAh Display bei offener App; **Hintergrund ~0,2 mAh in 10 h**.
  Bildschirm-aus-CPU ~2 s, 1 Wakelock „Geofencer" 143 ms, 1× GPS 26 ms, 8 h Deep Doze.
- Keine Abstürze/ANRs. Standby-Bucket „active", nicht auf der Doze-Ausnahmeliste.
- WifiLostJob wartet korrekt (nur Netz-Bedingung offen, Handy im WLAN).
- Viele WLAN-Neuankündigungen des Geräts haben RingSpot nicht geweckt.
- PoC-App wurde deinstalliert.

## Noch offen (Feldtest mit echtem Ortswechsel, Handy auf Akku)
- Verzögerung des W−-Jobs im Alltag (Doze/Standby)
- Echte Geofence-Verzögerung (EXIT/ENTER) bei 150 m Radius
- Erste Registrierung am Ort: kommt das ENTER?
