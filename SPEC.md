# RingSpot – Konzept / Spezifikation

| | |
|---|---|
| **Status** | v0.23 – Editor fragt die Standort-Berechtigung selbst ab, wenn aktuelles WLAN oder aktueller Standort übernommen wird (5), 2026-12-04. v0.22 – Vorbereitung GitHub: Altlasten entfernt (3.3), englische Texte überarbeitet, Code-Kommentare auf Englisch, README mit neutralen Screenshots, Release wird im Workflow signiert (11.2), 2026-12-04. v0.21 – Gummiband am Ende der Verlaufsliste (8.1); Standort-Warnkarten nur, wenn eine Regel WLAN oder Ort nutzt (5); Ergebnisse der Prüfung vor der Veröffentlichung behoben (3.6), 2026-12-04. v0.20 – Verlauf: „beendet" statt „nicht mehr aktiv", Pfeil statt Doppelpunkt, Regelnamen fett, Scrollen bleibt in der Liste (8.1), 2026-12-04. v0.19 – Verlauf zugeklappt nur „Verlauf" mit Zahl der Schaltungen heute, keine Doppelung mit der Statuskarte; Warnkarten kürzer, Knopf unter dem Text (8.1), 2026-12-04. v0.18 – Verspätete und nachgeholte Schaltungen im Verlauf, Warnkarte bei Akku-Einschränkung (8.1), 2026-12-04. v0.17 – Detailkasten beschriftet, „verdeckt" heißt jetzt „nachrangig" (3.2, 8.1); v0.16 – Verlauf höchstens 40 % hoch, optimierter Dev-Build, 2026-12-04. v0.15 – Verlauf mit Details je Eintrag und „Alle Ereignisse zeigen" (8.1), 2026-12-04. v0.14 – Anzeige „Von Hand geändert" und Abzeichen „überstimmt" (3.2), 2026-12-04. v0.13 – Abfragelogik je Regel: „Oder" (Standard, eine reicht) oder „Und" (alle müssen zutreffen) (3.2), 2026-12-04. v0.12 – Ergebnisse der Code-Prüfung: Abschalten oder Löschen der geltenden Regel übergibt an die nächste aktive (3.2), Robustheit (3.6), CSV-Grenzen und Formelschutz (8.2), Debug-Werkzeuge (11.1), 2026-12-04. v0.11 – WLAN-Nachprüfung bei ohnehin laufenden Ereignissen (2.2), Bluetooth-Entprellen (2.4), 2026-12-04. v0.10 – „Außerhalb aller Regeln" ersetzt die Aktion je Regel (3.3), freigegeben 2026-12-04. v0.9 – Überlappung: Reihenfolge entscheidet, oben gewinnt (3.2), freigegeben 2026-12-04. v0.8 – Bluetooth (2.4) und Zeitplan (2.5) als weitere Erkennungen, freigegeben 2026-12-04. v0.7 – Verlauf (8.1) und Export/Import als CSV (8.2), freigegeben 2026-12-04. v0.6 – Verlassen-Aktion „Nichts ändern" ist Standard und wird immer ausgeführt (3.3, 2026-12-04). v0.5 – v0.4 **freigegeben 2026-12-03** (inkl. dauerhaftem Signierschlüssel, 11.2); v0.5 ergänzt nur M0-Erkenntnisse (Abschnitt 2, W+/W−-Kette). v0.2: Geofence fest drin (Play-Dienste), Erkennung „WLAN getrennt", minSdk 36, Benachrichtigungen konfigurierbar, Verlassen-Aktion konfigurierbar. v0.3: Bedienung als **Regel-Liste**, Überlappung entschieden (zuletzt erkannte Regel gilt). v0.4: Name RingSpot, Paketname, Benachrichtigungs-Standards bestätigt, Test per WLAN-Debugging, GitHub-Veröffentlichung (Abschnitt 11) |
| **Datum** | 2026-12-03 |
| **App-Name** | **RingSpot** |
| **Paketname** | `io.github.christian1297.ringspot` (Schema wie PairSpot) |
| **Zielgerät** | Testgerät mit Android 16; minSdk 36, targetSdk/compileSdk wie PairSpot |
| **Werkzeugkette** | Gradle/Kotlin wie im PairSpot-Projekt (`scripts\common.ps1`, `Initialize-BuildEnvironment`), kein Python/Node |
| **Oberste Priorität** | **Minimaler Akkuverbrauch** – bei jeder Abwägung gewinnt die sparsamere Lösung |

Markierung: **[PoC-n]** = ungeprüfte Annahme, wird in Meilenstein M0 auf dem Testgerät geprüft (Abschnitt 9).
**[F-n]** = offene Frage (Abschnitt 10).

---

## 1. Ziel, Umfang, Nicht-Ziele

### 1.1 Ziel
Die App stellt den Klingel-/Benachrichtigungston automatisch zwischen **„Vibration"** und **„Laut"** um,
je nachdem, an welchem **Ort** das Handy ist. Ein Ort wird erkannt über
- das verbundene **WLAN (SSID)** – schnell und genau beim Ankommen, und
- einen **Geofence** (Kreis um einen Punkt, über die Google-Play-Dienste) – sorgt vor allem dafür, dass
  das **Verlassen** zuverlässig erkannt wird, auch ohne WLAN-Ereignis.

Beispiel: Zuhause → Laut, Arbeit → Vibration, unterwegs → Laut. Auf dem Heimweg von der Arbeit soll
das Handy **schon kurz nach dem Verlassen** wieder laut sein, nicht erst zuhause.
Die App braucht **kein ADB, keinen Daemon, kein Root** – alles läuft mit normalen App-Rechten.

### 1.2 Funktionsumfang
| # | Funktion | Meilenstein |
|---|---|---|
| A1 | **Regeln** anlegen, bearbeiten, löschen, einzeln ein-/ausschalten. Eine Regel = Name + Ort (SSID(s) und/oder Geofence; mindestens eins Pflicht) + Modus am Ort + Aktion beim Verlassen | M1 |
| A2 | SSID per Knopf „aktuelles WLAN übernehmen" (kein Abtippen nötig) | M1 |
| A3 | Geofence: Mittelpunkt per „aktuellen Standort übernehmen" oder Koordinaten einfügen; Radius in Stufen 100, 150, 200, 300, 500, 750, 1000 m (Standard 150 m); keine Karte | M1 |
| A4 | Je Ort: **Modus am Ort** (Laut / Vibration) | M1 |
| A5 | Je Ort: **Aktion beim Verlassen**, konfigurierbar (Abschnitt 3.3) | M1 |
| A6 | Hauptschalter „Automatik an/aus" | M1 |
| A7 | Statusanzeige: aktueller Ort, Zustand von WLAN/Geofence, „letztes Ereignis" (ein Eintrag, wird überschrieben), Warnungen | M1 |
| A8 | **Optionale Benachrichtigungen**, in der App konfigurierbar (Abschnitt 6) | M1 |
| A9 | Neu-Registrierung nach Neustart, App-Update und Standort aus/an | M1 |
| A10 | Sprachen Deutsch + Englisch | M1 |

### 1.3 Nicht-Ziele
- Keine Lautstärke-Stufen, keine Kalender-Kopplung (Zeitplan und Bluetooth sind seit v0.8 dabei).
- **„Nicht stören" und „Lautlos" werden nicht angefasst** (Abschnitt 4).
- Kein Vordergrunddienst, keine Wake Locks, kein Polling, keine eigenen Standortabfragen im Hintergrund,
  keine dauerhafte Benachrichtigung.
- Keine Internet-Berechtigung, keine Karte, keine Telemetrie; nur ein kurzer lokaler Verlauf (8.1).
- Keine Markennamen und keine persönlichen Daten (SSIDs, Koordinaten, Ortsnamen) im Quellcode oder in
  Beispieldaten – diese liegen nur lokal auf dem Gerät.
- Kein Android < 16 (minSdk 36), kein Altlasten-Code.
- Kein Play Store vorerst; Sideload wie bei PairSpot. Geräte ohne Google-Play-Dienste werden nicht unterstützt.

### 1.4 Erfolgskriterien
- **Betreten** per WLAN: umgeschaltet **≤ 30 s** nach WLAN-Verbindung (Bildschirm aus) in ≥ 19 von 20 Fällen.
- **Verlassen**: umgeschaltet **≤ 5 min** nach Verlassen des Geofence bzw. **≤ 3 min** nach WLAN-Verlust
  (wenn außerhalb des Geofence) in ≥ 19 von 20 Fällen.
- Kein messbarer Zusatzverbrauch (Akkustatistik über 24 h, App erscheint dort praktisch nicht).
- Eine manuelle Änderung des Klingelmodus wird **nie** zurückgedreht; geschaltet wird nur bei Betreten/Verlassen.

---

## 2. Auslöser (Signale)

Die App läuft nie dauerhaft. Sie wird nur vom System geweckt, wertet in wenigen Millisekunden aus und
beendet sich. Es gibt vier Signale:

| Signal | Mechanismus | Bedeutung |
|---|---|---|
| **W+** WLAN verbunden | `ConnectivityManager.registerNetworkCallback(NetworkRequest[TRANSPORT_WIFI], PendingIntent)` | Ort mit dieser SSID betreten |
| **W−** WLAN getrennt | `JobScheduler`-Job mit Netz-Bedingung (Abschnitt 2.2) | Orts-WLAN ist weg |
| **G+** Geofence betreten | Play-Dienste `GeofencingClient`, `GEOFENCE_TRANSITION_ENTER` | Ort betreten |
| **G−** Geofence verlassen | `GEOFENCE_TRANSITION_EXIT` | Ort verlassen |

> **M0-Erkenntnis (2026-12-03, Details in `docs/M0-ERGEBNISSE.md`):** Die PendingIntent-Anmeldung für W+
> ist **einmalig** (das System gibt sie 5 s nach dem Ereignis frei) und feuert sofort, wenn schon ein WLAN
> verbunden ist. Deshalb arbeiten W+ und W− als **Kette**: W+ → W−-Job planen; W−-Job → W+ neu anmelden.
> Zusätzlich melden Geofence-Ereignisse, Neustart/Update und das Öffnen der App W+ neu an, falls gerade
> kein WLAN verbunden ist (deckt WLAN A → WLAN B ohne Mobilfunk und WLAN-Verlust ohne Mobilfunk ab).
> SSID wird über `WifiManager.getConnectionInfo()` gelesen. Standort-an/aus-Broadcasts kommen nicht an.

### 2.1 WLAN verbunden (W+)
- Der `PendingIntent` (FLAG_MUTABLE, das System trägt Netz-Extras ein) zeigt auf einen
  `BroadcastReceiver`. Ereignisgesteuert, kein laufender Prozess.
- SSID lesen ist standortgeschützt: `ACCESS_FINE_LOCATION` + `ACCESS_BACKGROUND_LOCATION`
  („Immer zulassen") und eingeschalteter Standortdienst. Ist der Standort aus, kommt `<unknown ssid>` →
  nichts tun, Warnung in Statusanzeige (und ggf. Benachrichtigung).
- **[PoC-1]** Welcher Weg liefert die SSID im Hintergrund zuverlässig? `getNetworkCapabilities()`
  schwärzt die SSID ohne `FLAG_INCLUDE_LOCATION_INFO` (gibt es nur für Callback-Objekte);
  Fallback `WifiManager.getConnectionInfo()` (veraltet, funktioniert aber mit Standortrecht).

### 2.2 WLAN getrennt (W−) – Antwort auf „geht das ohne Polling?"
Android bietet für Apps, die nicht dauerhaft laufen, **kein direktes „WLAN getrennt"-Ereignis**:
- Der PendingIntent-Weg meldet nur „Netz verfügbar", nicht „verloren" **[PoC-2a]**.
- Ein klassischer Netz-Callback meldet „verloren", braucht aber einen dauerhaft laufenden Prozess
  (= Vordergrunddienst, Akku) → ausgeschlossen.
- Der alte Broadcast `CONNECTIVITY_ACTION` wird an Apps im Manifest nicht mehr zugestellt.

**Lösung ohne Polling:** Sobald die App einen Ort per WLAN erkannt hat, plant sie **einen einzigen**
`JobScheduler`-Job mit der Bedingung „Standardnetz ist **Mobilfunk**"
(`setRequiredNetworkType(NETWORK_TYPE_CELLULAR)`). Solange das Handy im WLAN hängt, ist die Bedingung
nicht erfüllt und der Job schläft – das System prüft das selbst im Rahmen seiner ohnehin laufenden
Netzverwaltung. Fällt das WLAN weg und Mobilfunk übernimmt, startet das System den Job; der prüft kurz
und beendet sich.
- Mindestlatenz ~1 min gegen Flattern (kurze WLAN-Aussetzer); beim Start wird geprüft, ob das Orts-WLAN
  inzwischen wieder da ist.
- **[PoC-2b]** Prüfen: Startet der Job zuverlässig bei WLAN-Verlust (Bildschirm aus, Handy in Bewegung)?
  Wie groß ist die Verzögerung? Unterwegs ist das Handy in Bewegung, daher greift der Tiefschlaf (Doze)
  normalerweise nicht.
- Ohne Mobilfunk (Flugmodus, Funkloch) startet der Job nicht – dann übernimmt **G−**.
- Ein Wechsel direkt in ein **anderes** WLAN kommt ohnehin als **W+** mit anderer SSID an.
- **Nachprüfen ohne eigene Weckrufe (v0.11, 2026-12-04):** Die Kette hat zwei Lücken: WLAN weg
  **ohne Mobilfunk** (der W−-Job startet nie) und ein **direkter Wechsel** in ein anderes WLAN,
  solange der W−-Job wartet (W+ ist dann nicht angemeldet). Deshalb wird bei jedem Ereignis, das die
  App ohnehin weckt (Geofence, Bluetooth, Zeitplan-Wecker, App öffnen), das aktuelle WLAN mit dem
  gespeicherten Zustand verglichen: kein WLAN mehr → W−; anderes WLAN → W+ mit dessen Namen. Beim
  Geofence geschieht das **vor** der Auswertung, sonst bliebe eine Regel mit WLAN + Standort ohne
  Mobilfunk fälschlich aktiv. Hat eine Regel nur WLAN und kommt kein anderes Ereignis, bleibt die
  Lücke bis zum nächsten Mobilfunk-Kontakt oder Öffnen der App; deshalb der Editor-Hinweis, einen
  Standort zu ergänzen.

### 2.3 Geofence (G+ / G−) – Play-Dienste
- `GeofencingClient` aus `play-services-location`: sehr sparsam (nutzt die ohnehin vorhandene
  WLAN-/Funkzellen-Ortung des Systems), Verzögerung typisch 2–5 min. Entscheidung: **Play-Dienste**,
  da Akku oberste Priorität hat (Framework-Variante `addProximityAlert` verworfen: mehr Verbrauch,
  im Hintergrund unzuverlässig).
- Registrierung mit `INITIAL_TRIGGER_ENTER | INITIAL_TRIGGER_EXIT`, Übergänge ENTER/EXIT, keine Ablaufzeit.
  EXIT als Anfangsmeldung sorgt dafür, dass ein verschobener oder neu angelegter Ort, an dem man
  gerade nicht ist, sofort als „draußen" gilt.
- Bibliothek ist nicht quelloffen; das gemergte Manifest wird geprüft (keine zusätzlichen Rechte,
  kein INTERNET).
- Neu-Registrierung nötig nach: Neustart, App-Update, Standort aus → an, gelöschten Play-Dienste-Daten.
  Zusätzlich als Sicherheitsnetz bei jedem Öffnen der App (kostet nichts).
- **[PoC-3]** Kann die App „Standort wieder eingeschaltet" ohne laufenden Prozess mitbekommen?
  Falls nein: Warnung beim nächsten Öffnen der App + Neu-Registrierung dann.

### 2.4 Bluetooth-Gerät verbunden (B+ / B−) – v0.8, entschieden 2026-12-04
- Auswahl aus den **gekoppelten Geräten** (kein Scan, kein Standort). Gespeichert: Adresse + Name
  (Name nur zur Anzeige, nie die Adresse in Texten/Benachrichtigungen).
- Signal: Manifest-Empfänger für `ACL_CONNECTED` / `ACL_DISCONNECTED` (vom Hintergrund-Verbot
  ausgenommen) – **kein Prozess, kein Wecker, kein Polling**. Wie in PairSpot zusätzlich
  Adapter-`STATE_CHANGED` sowie A2DP-/Headset-Statuswechsel, weil beim Ausschalten von Bluetooth das
  ACL-Trennen nicht zuverlässig gemeldet wird → „Bluetooth aus" = alle Geräte getrennt.
- Startzustand (Neustart, App-Start, neue Regel): einmalig die verbundenen Geräte über die öffentliche
  Profil-API (A2DP, Headset, LE Audio) abfragen.
- Berechtigung **„Geräte in der Nähe"** (`BLUETOOTH_CONNECT`), erst angefragt, wenn eine
  Bluetooth-Erkennung hinzugefügt wird. Fehlt sie, Warnkarte auf der Startseite.
- **Entprellen (v0.11, 2026-12-04):** Ein Trennen zählt erst, wenn das Gerät etwa **1 Minute**
  getrennt bleibt (ein JobScheduler-Job je Gerät mit Mindestwartezeit, läuft einmal). Verbindet es
  sich vorher neu, wird der Job verworfen und nichts geschaltet (Freisprechanlage beim Motorstopp,
  Uhr, die sich neu verbindet). „Bluetooth aus" zählt weiter sofort. Im Ruhezustand kann das System
  den Job etwas später ausführen.

### 2.5 Zeitplan (Z+ / Z−) – v0.8, entschieden 2026-12-04
- Je Regel ein Zeitfenster: Wochentage + Beginn + Ende (Ende vor Beginn = über Mitternacht,
  gilt ab dem Beginn-Tag).
- **Ungefähre Wecker** (`setAndAllowWhileIdle`, ohne Sonderrecht „exakte Wecker"): Android darf
  im Ruhezustand bündeln, es wird also **einige Minuten später** geschaltet. Akku hat Vorrang.
  Immer nur **ein** Wecker für die nächste Grenze aller Zeitpläne; beim Auslösen auswerten und den
  nächsten setzen.
- Neu setzen bei: App-Start, Speichern, Neustart, Update, Uhrzeit-/Zeitzonenwechsel
  (`TIME_SET`, `TIMEZONE_CHANGED`, vom Hintergrund-Verbot ausgenommen).
- **Erkennbar ungefähr:** Zeiten werden überall mit „ca." angezeigt („Mo–Fr · ca. 22:00–06:30"),
  im Editor ein kurzer Hinweis „Schaltet ein paar Minuten nach der Uhrzeit – spart Akku."
- Bewusst kein Kalender (bräuchte Kalenderzugriff und Beobachten von Änderungen).

### 2.6 Mehrere Erkennungen in einer Regel
Eine Regel ist aktiv, solange **mindestens eine** ihrer Erkennungen zutrifft (ODER), wie bisher bei
WLAN + Standort. Kein UND („Arbeit nur Mo–Fr") – bewusst einfach gehalten. Weil Regeln jetzt nicht
mehr nur Orte sind, heißt es in der Oberfläche wieder **„Regel"**; der Editor gliedert sich in
**„Wenn" → „Dann"** (seit v0.10; „Danach" ist jetzt „Außerhalb aller Regeln", 3.3).

---

## 3. Regeln (Zustandslogik)

### 3.1 Zustand je Ort (lokal gespeichert)
`imWlan` (ja/nein), `imGeofence` (ja/nein/unbekannt), `amOrt` (abgeleitet),
`modusVorBetreten`.

### 3.2 Betreten und Verlassen
- **Am Ort** = `imWlan` **oder** `imGeofence`.
- **Abfragelogik (v0.13, entschieden 2026-12-04):** je Regel ein Schalter im Editor, sichtbar ab zwei
  Arten von Erkennung, Überschrift **„Abfragelogik"**, Knöpfe **„Und" / „Oder"**. **„Oder"** (Standard, wie
  bisher: aktiv, sobald eine Erkennung zutrifft) oder **„Und"** (aktiv nur, solange alle gleichzeitig zutreffen; endet, sobald eine nicht
  mehr zutrifft). Mehrere WLAN-Namen oder Bluetooth-Geräte zählen immer als eine Erkennung („eins
  davon"). Zwischen den Erkennungen steht im Editor „und" bzw. „oder", in der Liste ein „+" zwischen
  den Symbolen bei „Und". Kein zusätzlicher Hinweistext, die Auswahl erklärt sich selbst. UND/ODER je einzelner Bedingung wurde verworfen (zu komplex).
  Kein Einfluss auf den Akku: dieselben Signale, nur die Auswertung ist anders.
- **Betreten** = Übergang „nicht am Ort" → „am Ort" (erstes von W+ oder G+). Dann:
  aktuellen Modus als `modusVorBetreten` merken, Modus des Orts setzen.
- **Verlassen** = Übergang „am Ort" → „nicht am Ort", also erst wenn **beide** Signale „draußen" sagen:
  - W− kommt, Geofence sagt noch „drinnen" → noch nicht verlassen (WLAN-Aussetzer im Gebäude);
    G− folgt dann ohnehin.
  - G− kommt, WLAN ist noch verbunden → noch nicht verlassen (Ortungs-Ungenauigkeit).
  - Hat der Ort nur WLAN oder nur Geofence, zählt nur dieses Signal.
- Wiederholte Ereignisse ohne Übergang → nichts tun.
- **Überlappende Regeln (v0.9, entschieden 2026-12-04): die Reihenfolge entscheidet**, wie bei
  Firewall-Regeln. Sind mehrere Regeln gleichzeitig aktiv, gilt die **oberste** in der Liste; die
  anderen sind „nachrangig" (Abzeichen in der Liste; bis v0.16 „verdeckt") und lösen nichts aus. Endet die oberste, während
  eine andere noch aktiv ist, wird statt der Verlassen-Aktion der Modus der nächsten aktiven Regel
  gesetzt. Wird eine nachrangige Regel neu aktiv, passiert nichts; wird eine Regel über der geltenden
  aktiv, übernimmt sie sofort.
  - **Sortieren:** in der Liste am Griff ⋮⋮ ziehen; über der Liste steht „Nach Priorität" (First-Match-Prinzip wie bei Firewalls). Neue und
    importierte Regeln kommen ans Ende. Eine neue Reihenfolge wirkt sofort (beim Speichern wird neu
    geprüft): liegt die neue oberste aktive Regel über der bisher geltenden, wird ihr Modus gesetzt.
  - Beispiel: „Nacht" (Vibration) über „Zuhause" (Laut) → nachts immer Vibration, auch wenn man erst
    um 23:00 heimkommt. „Auto" (Bluetooth, Laut) über „Arbeit" → im Auto laut.
  - Ersetzt die frühere Regel „zuletzt erkannte gilt" (v0.3).
- Ausgeschaltete Regeln werden komplett abgemeldet (kein Netz-Callback-Abgleich, kein Geofence, kein Job).
- **Abschalten oder Löschen der geltenden Regel (v0.12, 2026-12-04):** zählt wie ihr Ende. Ist eine
  andere Regel aktiv, übernimmt die oberste davon (wie oben); sonst gilt „Außerhalb aller Regeln" (3.3).
  Der Verlauf behält den Namen einer gelöschten Regel. Entfernt man im Editor eine Erkennung (z. B. das
  WLAN), zählt deren letzter Stand nicht mehr; die Regel ist nur noch aktiv, wenn eine verbliebene
  Erkennung zutrifft. Nach jedem Speichern, Sortieren, Ein- und Ausschalten wird neu bewertet.
- **Von Hand überstimmt (v0.14, 2026-12-04):** Weicht der echte Klingelmodus vom Modus der geltenden
  Regel ab (auch Lautlos oder „Nicht stören"), zeigt die Statuskarte statt „Danach: …" einen Hinweis
  „Von Hand geändert" (bei „Nicht stören": „Nicht stören ist an") mit dem Modus, den die Regel setzen würde,
  und dass RingSpot erst beim nächsten Wechsel wieder schaltet. Die Regel bekommt das Abzeichen
  „überstimmt" und einen gestrichelten Rahmen. Ein Knopf „<Modus> einschalten" stellt den Regelmodus
  wieder her, aber nur zwischen Laut und Vibration: Lautlos und „Nicht stören" darf Android nur mit
  Zugriff auf „Nicht stören" beenden, den RingSpot nicht hat. Kein Akku: reiner Vergleich beim
  Anzeigen, nichts wird gespeichert, kein zusätzlicher Empfänger.

### 3.3 Außerhalb aller Regeln (v0.10, entschieden 2026-12-04)
Statt einer Aktion je Regel gibt es **eine** feste letzte Stelle in der Regelkette, wie die
Default Policy einer Firewall: **„Außerhalb aller Regeln"**. Sie gilt beim Übergang zu „keine Regel
aktiv", also wenn die letzte aktive Regel endet. Endet eine Regel, während eine darunter noch aktiv ist,
gilt diese (3.2). In der Liste steht sie immer als letzte Karte (gestrichelter Rahmen, kein Griff,
kein Schalter); Antippen öffnet ein Auswahlblatt. Der Editor ist nur noch **„Wenn" → „Dann"**.

| Option | Wirkung |
|---|---|
| **Nichts ändern** (Standard) | Modus bleibt, wie er ist |
| **Zurück zum vorherigen Modus** | `modusVorBetreten` wiederherstellen |
| **Laut** | auf Laut stellen |
| **Vibration** | auf Vibration stellen |

Die gewählte Aktion wird **immer** ausgeführt, auch wenn der Nutzer am Ort selbst
umgestellt hat (v0.6, Entscheidung 2026-12-04). Wer die eigene Einstellung behalten will, wählt
„Nichts ändern" – das ist der Standard. Damit entfällt `vonAppGesetzterModus` samt Hinweistext.

- **Standard:** „Nichts ändern", bis der Nutzer etwas anderes wählt. (Die Umstellung von der Aktion je
  Regel aus der Entwicklungszeit wurde vor der Veröffentlichung entfernt, v0.22.)
- **Statuskarte:** „Danach:" zeigt die nächste aktive Regel darunter (Name und Modus) oder sonst
  diese Einstellung.
- Weniger fein einstellbar als je Regel, dafür übersichtlich; bewusst so entschieden.

### 3.4 Nie gegen den Nutzer
Die App beobachtet den Klingelmodus zwischen den Übergängen nicht und stellt ihn nie „zurück".
Sie schaltet nur bei Übergängen (Betreten/Verlassen); „Nicht stören" und Lautlos haben immer Vorrang.

### 3.5 Neustart, Update, Sonderfälle
- `BOOT_COMPLETED` und `MY_PACKAGE_REPLACED`: Netz-Callback, Geofences und ggf. W−-Job neu registrieren.
  **Kein** Umschalten allein wegen des Neustarts; Geofences mit `INITIAL_TRIGGER_ENTER | INITIAL_TRIGGER_EXIT` liefern den
  aktuellen Stand nach, erst ein echter Übergang schaltet.
- Nach „Beenden erzwingen" stellt Android keine Ereignisse mehr zu, bis die App geöffnet wird
  (Android-Regel) → Hinweis in der App.
- Fehler (Standort aus, Recht entzogen, Geofence nicht verfügbar): Statusanzeige + optional Benachrichtigung.
- Geofence nicht verfügbar (z. B. Play-Dienste melden einen Fehler): Warnkarte mit „Erneut versuchen".

### 3.6 Robustheit (v0.12, nach Code-Prüfung)
- **WLAN ohne Internet:** Bleibt ein WLAN ohne Internet verbunden, prüft der W−-Job das und meldet es
  als „noch verbunden"; der Callback wird dann auch für solche Netze angemeldet. Sonst würde ein
  WLAN ohne Internet als „weg" gelten.
- **Bluetooth:** Der Abgleich beim Anmelden fügt nur verbundene Geräte hinzu, entfernt aber keine (das
  machen nur die Trenn-Ereignisse mit Entprellen). Nach einem Neustart wird für gemerkte, aber nicht
  gefundene Geräte das verzögerte Trennen eingeplant. Bluetooth aus beendet alle Bluetooth-Regeln sofort.
  Der Bluetooth-Empfänger ist nur eingeschaltet, solange eine aktive Regel Bluetooth nutzt.
- **App-Start:** Neu angemeldet wird nur einmal je Prozess oder wenn sich Berechtigungen bzw. Standort
  an/aus geändert haben, nicht bei jedem Öffnen.
- **Grenzen:** höchstens 100 Geofences (Play-Dienste), 50 Regeln beim Import.
- **Prüfung vor der Veröffentlichung (v0.21):** Fehlgeschlagene Standortabfrage im Editor stürzt nicht mehr
  ab; eine beschädigte gespeicherte Regel wird übersprungen statt alle zu verlieren; Problem-Einträge und
  Zurücksetzen laufen gesperrt wie die Ereignisverarbeitung; Bluetooth zählt auch LE-Verbindungen (Uhren,
  Fitnessbänder), ein Trennen nach Neustart greift nicht, solange das Gerät per LE verbunden ist;
  Eingaben in den Ort- und Zeitplan-Fenstern überstehen Drehen; versionCode/versionName kommen im
  Release-Workflow aus dem Tag.

---

## 4. Aktion: Klingelmodus setzen
- `AudioManager.setRingerMode(RINGER_MODE_NORMAL | RINGER_MODE_VIBRATE)`.
  Wechsel **Normal ↔ Vibration** braucht **keine** besondere Berechtigung.
- Klingel- und Benachrichtigungston folgen auf aktuellem Android demselben Klingelmodus; die App ändert
  **keine Lautstärke-Stufen**.
- **„Nicht stören" / „Lautlos":** Jede Änderung, die „Nicht stören" berührt (auch der Wechsel von/zu
  „Lautlos"), braucht den Sonderzugriff `ACCESS_NOTIFICATION_POLICY`. Die App fordert ihn **nicht** an.
  Ist „Nicht stören" aktiv oder das Handy auf Lautlos, ändert sie **nichts** und vermerkt
  „Nicht stören aktiv – nicht umgestellt". „Nicht stören" hat immer Vorrang.
- **[PoC-4]** Verhalten von `setRingerMode` bei aktivem „Nicht stören" auf dem Testgerät; die App prüft
  vorher `NotificationManager.getCurrentInterruptionFilter()`.

---

## 5. Berechtigungen

| Berechtigung | Art | Wofür |
|---|---|---|
| `ACCESS_FINE_LOCATION` | Laufzeit: im Editor beim Übernehmen von aktuellem WLAN oder Standort (v0.23), sonst per Warnkarte, sobald eine Regel WLAN oder einen Ort nutzt (v0.21) | SSID lesen, Geofence, „aktuellen Standort übernehmen" |
| `ACCESS_COARSE_LOCATION` | Laufzeit (zusammen mit FINE angefragt, Android verlangt beide) | – |
| `ACCESS_BACKGROUND_LOCATION` | Laufzeit („Immer zulassen", nur über Einstellungsseite) | SSID und Geofence im Hintergrund |
| `ACCESS_WIFI_STATE` | normal | WLAN-Verbindungsinfo |
| `ACCESS_NETWORK_STATE` | normal | Netz-Callback, Netz-Bedingung des Jobs |
| `RECEIVE_BOOT_COMPLETED` | normal | Neu-Registrierung nach Neustart |
| `POST_NOTIFICATIONS` | Laufzeit, **nur wenn** in der App Benachrichtigungen eingeschaltet werden | Benachrichtigungen |
| `BLUETOOTH_CONNECT` | Laufzeit („Geräte in der Nähe"), erst wenn eine Regel Bluetooth nutzt | gekoppelte Geräte lesen, Verbindungen erkennen |

**Bewusst nicht:** `INTERNET`, `FOREGROUND_SERVICE`, `WAKE_LOCK`, `ACCESS_NOTIFICATION_POLICY`,
`NEARBY_WIFI_DEVICES`, `SCHEDULE_EXACT_ALARM`. Das gemergte Manifest wird bei jedem Build geprüft;
unerwünschte Rechte aus Bibliotheken werden mit `tools:node="remove"` entfernt.
Härtung: `allowBackup=false` (SSIDs/Koordinaten sind persönlich), Receiver nicht exportiert (außer für
System-Broadcasts), keine Daten verlassen das Gerät.

## 6. Benachrichtigungen (optional)
- Standard: **aus**. Erst beim Einschalten in der App wird `POST_NOTIFICATIONS` angefragt. Wird das Recht
  verweigert, bleibt der Schalter aus, mit Hinweis.
- In der App einzeln schaltbar (zusätzlich je eigener Android-Kanal, also auch in den Systemeinstellungen):

| Art | Beispiel | Vorschlag Standard nach Einschalten |
|---|---|---|
| **Umgeschaltet** | „Arbeit betreten – Vibration" / „Arbeit verlassen – Laut" (verschwindet nach 1 min) | an |
| **Nicht umgeschaltet** | „Nicht stören aktiv – nicht umgeschaltet" | aus |
| **Probleme** | „Standort aus – Automatik pausiert", „Hintergrund-Standort fehlt" | an |

- Keine dauerhafte Benachrichtigung, kein Vordergrunddienst.

## 7. Akku-Prinzipien
- Kein dauerhaft laufender Prozess. Geweckt wird die App nur durch System-Ereignisse
  (W+, W−-Job, G+/G−, Neustart/Update).
- Pro Ort höchstens **ein** wartender Job; er wird gelöscht, sobald er nicht mehr gebraucht wird.
- Kein Polling, keine Wake Locks, kein Vordergrunddienst, keine eigenen Standortabfragen im Hintergrund
  (der einmalige Standort für „aktuellen Standort übernehmen" wird nur in der geöffneten App abgefragt).

## 8. Oberfläche – Regel-Liste
Entscheidung: **Liste aus Regel-Karten** (untereinander, volle Breite) statt Kacheln. Grund: Jede Regel
hat mehrere Angaben (Ort, Modus, Verlassen-Aktion, Schalter), die in einer schmalen Kachel abgeschnitten
würden; eine Liste bleibt auch mit 1–10 Regeln übersichtlich und ist einfacher umzusetzen.

```
┌───────────────────────────────────────────┐
│ Automatik                          [ ● ]  │
│ Aktiv: Arbeit · Vibration · seit 08:12    │
│ ⚠ (nur bei Problemen, z. B. Standort aus) │
├───────────────────────────────────────────┤
│ ▌Arbeit                            [ ● ]  │  ← aktive Regel farbig markiert
│  WLAN + Geofence                          │
│  Am Ort: Vibration · Verlassen: Laut      │
├───────────────────────────────────────────┤
│  Zuhause                           [ ● ]  │
│  WLAN                                     │
│  Am Ort: Laut · Verlassen: nichts ändern  │
├───────────────────────────────────────────┤
│  Verein                            [ ○ ]  │  ← ausgeschaltet (grau)
└───────────────────────────────────────────┘
                                   ( + Regel )
```

- **Startseite:** Hauptschalter, Statuszeile (aktive Regel, letztes Ereignis, Warnungen), Regel-Karten,
  Knopf „+ Regel". Antippen einer Karte → bearbeiten; Löschen im Bearbeiten-Dialog mit Rückfrage.
- **Regel bearbeiten:** Name; **Ort:** SSID(s) (Knopf „aktuelles WLAN übernehmen") und/oder Geofence
  (Knopf „aktuellen Standort übernehmen" oder Koordinaten einfügen, Radius); **Am Ort:** Laut/Vibration;
  **Beim Verlassen:** Laut / Vibration / vorheriger Modus / nichts ändern.
- **Einstellungen:** Benachrichtigungen (Abschnitt 6) als Karte: Hauptschalter oben, die drei Arten darunter eingerückt (gedimmt, wenn aus); Regeln sichern; Über mit Seite „So funktioniert RingSpot" (Technik je Erkennung, Akku, Grenzen, Datenschutz in einfacher Sprache) und Lizenzen.
- **Geführter Berechtigungsablauf:** erst „Standort beim Verwenden", dann Erklärung + Sprung zu
  „Immer zulassen".

> **Stand UI-Redesign (2026-12-04):** Farbige Statuskarte (Modus groß, Ort · seit, Beim Verlassen,
> Automatik-Schalter), Ort-Karten mit Symbol, Editor als „Wenn ich hier bin → Dann → Beim Verlassen"
> mit Auswahlblatt. Farben aus dem Systemthema (Material You): Laut = Hauptfarbe, Vibration =
> Akzentfarbe; eigene Farben nur als Rückfall. Die Skizze oben zeigt noch den alten Stand.

> **Bewegung (2026-12-04, nach Material 3):** Regel-Karte und „+ Regel" wachsen in den Editor
> hinein und beim Zurück wieder hinein (Container-Transform). Einstellungen kommen mit leichtem
> seitlichen Versatz und Überblendung (Shared Axis X). Die Zurück-Geste des Systems zeigt den Weg
> zurück schon während des Wischens (Predictive Back). Innerhalb der Seiten werden Farben,
> Größen, Listeneinträge und der Verlauf weich animiert. Nur sichtbare UI, kein Einfluss auf den
> Akku im Hintergrund. Die Bluetooth-Auswahl hat oben ein Suchfeld (Name oder Adresse).

### 8.1 Verlauf (v0.7, entschieden 2026-12-04)
- Gespeichert werden die **letzten 50 Ereignisse** (Zeit, Art, Ort, Modus) lokal in den App-Daten;
  ältere fallen heraus. Nur Ereignisse mit Übergang (Betreten, Verlassen, Rückfall, „Nicht stören").
- **Zugeklappt (v0.19):** nur „Verlauf" und die Zahl der Schaltungen heute (z. B. „3 Schaltungen heute"),
  rechts ⋮ und ein Pfeil ⌄. Die letzte Schaltung steht schon in der Statuskarte und wird nicht wiederholt.
- **Ausgeklappt:** Liste mit allen Einträgen, die neueste oben, **höchstens 40 % der Bildschirmhöhe** (v0.16, vorher ¾: man musste erst die Liste durchscrollen); darin
  wird gescrollt. Am Listenende bleibt das Scrollen in der Liste und geht nicht an die Seite über
  (v0.20); nur eine Liste, die zu kurz zum Scrollen ist, gibt es weiter. Am Ende gibt die Liste
  ein Stück nach (höchstens 40 dp, zunehmend schwerer) und federt zurück; ein Wischen gegen das Ende
  prallt kurz ab (v0.21). Über oder unter der Liste
  scrollt sofort die Seite, so dass man die Liste ohne Zuklappen überspringen kann.
- **Einträge (v0.20):** „**Regel** aktiv → Modus", „**Regel** beendet → Modus", „**Regel** beendet,
  **andere** aktiv → Modus"; Regelnamen fett. Die Benachrichtigung nutzt dieselben Texte (ohne Fettdruck).
- Pfeil ⌃ klappt wieder zu. Zustand wird nicht gespeichert (beim Öffnen der App zugeklappt).
- Kein „Verlauf löschen" nötig; beim Ausschalten der Automatik bleibt der Verlauf erhalten.
- **Darstellung (v0.17, 2026-12-04):** drei kleine Überschriften: „Auslöser" (Symbol, Text, Uhrzeit mit
  Sekunden), „Klingelmodus" (groß „vorher → nachher", ggf. „· nichts geändert" / „· abgelehnt"),
  „Regeln" (Stand jeder Regel nach dem Ereignis, je Regel eine Zeile). Abzeichen wie in der Regelliste: „aktiv" (gefüllt, bestimmt den
  Modus), „nachrangig" (umrandet, trifft zu, aber eine höhere gewinnt), ausgeschaltete Regeln grau mit
  Power-Symbol und „ausgeschaltet"; ohne Abzeichen = trifft nicht zu. Erkennungen als Plakette aus Symbol
  und ✓ (trifft zu, getönt) bzw. ✗ (umrandet, blass); „+" dazwischen bei „Und".
- **Details (v0.15, 2026-12-04):** Antippen eines Eintrags klappt darunter auf: Auslöser mit Sekunden
  (z. B. „WLAN verbunden: Zuhause", „Ort betreten: Arbeit", Bluetooth-Gerätename), Klingelmodus und geltende
  Regel vorher, jede eingeschaltete Regel danach mit ihren Erkennungen (ja/nein) und Abfragelogik, Ergebnis
  (welche Regel gilt, was gesetzt wurde, abgelehnt oder nichts). WLAN-Namen werden **nicht** gespeichert,
  nur die Regeln, zu denen das WLAN passt; unbekannte Bluetooth-Geräte nur mit dem Ende der Adresse.
  Einträge von vor v0.15 haben keine Details.
- **Menü ⋮ neben dem Pfeil: „Alle Ereignisse zeigen"** mischt zusätzlich die Ereignisse ohne Regelwechsel
  ein (eigene Liste, höchstens 50, grau mit Info-Symbol) und Probleme (Orte nicht verfügbar oder nicht
  angemeldet, mit Warnsymbol). Gleiche Einträge unter den letzten fünf (z. B. die Prüfungen bei jedem
  App-Start) ersetzen den älteren, statt die Liste zu füllen. Die Auswahl gilt nur, solange die App offen ist.
- **Kein Akku:** Details entstehen nur, wenn ein Ereignis ohnehin verarbeitet wird (ein kleiner Eintrag in
  den App-Daten); kein zusätzliches Aufwachen, kein Empfänger, keine Abfrage.
- **Verpasste Schaltungen erkennen (v0.18, 2026-12-04):** Wenn Android die App im Hintergrund schlafen
  legt, kommen Ereignisse zu spät oder gar nicht. Drei Hinweise, alle ohne Akku-Mehrverbrauch:
  - **Verspätung:** Orte messen ab dem Zeitpunkt der Ortung, Zeitpläne ab dem Fensterbeginn bzw. -ende.
    Ab 5 Minuten steht im Detailkasten „N Min. verspätet." und der Eintrag trägt ein Uhr-Symbol.
  - **„Nachgeholt":** Hat eine Nachprüfung (WLAN beim App-Start oder bei anderen Ereignissen,
    Bluetooth-Abgleich) die geltende Regel geändert, ist vorher ein Ereignis verloren gegangen. Der
    Eintrag wird entsprechend markiert.
  - **Warnkarte auf der Startseite**, solange die Akkunutzung der App auf „Eingeschränkt" steht oder Android
    sie in die strengste Standby-Gruppe gesteckt hat und mindestens eine Regel eingeschaltet ist. Tippen
    öffnet die App-Info. Geprüft wird nur beim Öffnen der App.

### 8.2 Export / Import (v0.7, entschieden 2026-12-04)
- **Format: CSV** (RFC 4180), UTF-8 mit BOM, **Semikolon** als Trenner (öffnet in deutschem Excel /
  LibreOffice direkt in Spalten), Kopfzeile, eine Zeile je Ort:

  `name;aktiv;symbol;modus;wlans;breite;laenge;radius_m;bluetooth;tage;von;bis;alle`

  (Seit v0.10 ohne Spalte `verlassen`; ältere Dateien mit dieser Spalte lassen sich weiter importieren,
  sie wird ignoriert. „Außerhalb aller Regeln" wird nicht exportiert.)

  - `aktiv`: `ja`/`nein`; `symbol`, `modus`: feste englische Werte (`HOME`, `LOUD`,
    `NOTHING` …) – sprachunabhängig.
  - `wlans`: mehrere WLAN-Namen **durch Zeilenumbruch getrennt** in einer (in Anführungszeichen
    gesetzten) Zelle – Semikolon/Komma dürfen im WLAN-Namen vorkommen, ein Zeilenumbruch nicht.
  - `breite`/`laenge` mit Punkt als Dezimaltrenner; leer = kein Standort.
  - `bluetooth`: je Gerät eine Zeile `Adresse Name` (z. B. `00:11:22:33:44:55 Auto`).
  - `tage`: `MON,TUE,…` (sprachunabhängig), `von`/`bis`: `HH:MM`; leer = kein Zeitplan.
  - `alle`: `ja` = alle Erkennungen müssen zutreffen; fehlt die Spalte (ältere Dateien) oder `nein` = eine reicht.
- **Export:** Knopf in den Einstellungen → Speichern-Dialog des Systems (Storage Access Framework,
  **keine Berechtigung**), Dateiname `ringspot-regeln-JJJJ-MM-TT.csv`. Hinweis: Die Datei enthält
  WLAN-Namen und Koordinaten – sie liegt dort, wo du sie speicherst.
- **Import:** Öffnen-Dialog des Systems; vorher Rückfrage **„Ersetzen"** (alle Orte) oder
  **„Hinzufügen"**. Ungültige Zeilen werden übersprungen und gezählt („3 Orte importiert,
  1 Zeile übersprungen"). Nach dem Import neu anmelden (`armAll`).
- Kein Verlauf, kein Zustand, keine Einstellungen im Export – nur die Orte.
- **Schutz (v0.12):** Zellen, die mit `= + - @` beginnen, bekommen beim Export ein Hochkomma
  (Tabellenprogramme würden sie sonst als Formel ausführen); beim Import wird es wieder entfernt.
  Höchstens 1 MB und 50 Regeln je Datei, Namen bis 60 und WLAN-Namen bis 32 Zeichen. „Ersetzen" braucht
  eine zweite Bestätigung. Alte Mac-Zeilenenden (nur ``) werden gelesen.

## 9. Meilensteine
| | Inhalt |
|---|---|
| **Tests** | Installation und Tests auf dem Testgerät per **WLAN-Debugging** (`adb pair`/`adb connect` vom PC). ADB dient nur dem Testen – die App selbst braucht kein ADB. Nach den Testphasen WLAN-Debugging am Handy wieder ausschalten. |
| **M0** | Wegwerf-PoC auf dem Testgerät: PoC-1 (SSID im Hintergrund), PoC-2 (W− per Job: Zuverlässigkeit, Verzögerung), PoC-3 (Standort wieder an), PoC-4 („Nicht stören"), dazu Geofence-Verzögerung real messen. Ergebnis fließt in SPEC v0.3. |
| **M1** | Vollständige App (A1–A10), Akku-Messung 24 h, Alltagstest Zuhause ↔ Arbeit |

## 10. Offene Fragen
- **F1 – entfällt:** Regeln legst du selbst in der App an; SSIDs und Koordinaten kommen nicht in den Code.
- **F2 – entschieden:** RingSpot, `io.github.christian1297.ringspot`.
- **F3 – entschieden:** Benachrichtigungs-Standards wie in Abschnitt 6.
- **F4 – angenommen:** Standard „Aktion beim Verlassen" bei neuen Regeln = Laut (in der Regel änderbar).
- **F5 – entschieden:** Reihenfolge in der Liste entscheidet, oben gewinnt (3.2, v0.9; vorher: zuletzt erkannte).
- **F6 – Signierschlüssel:** siehe 11.2.

## 11. Veröffentlichung auf GitHub
Ziel: sauberes, öffentliches Repository wie bei PairSpot (`christian1297/RingSpot`).

### 11.1 Inhalt und Sauberkeit
- MIT-Lizenz („RingSpot contributors"), `README.md` (DE/EN-Kurzfassung, Berechtigungen und warum,
  Akku-Prinzipien, Installation), `SECURITY.md`, `THIRD_PARTY_NOTICES.md` (Play-Dienste-Bibliothek
  ist proprietär → ausdrücklich nennen).
- Keine persönlichen Daten im Repo: keine SSIDs, Koordinaten, Ortsnamen, Gerätenamen, E-Mail-Adressen,
  Screenshots mit echten Daten. Vor jedem Push ein Prüfskript (Suche nach bekannten Mustern), wie bei
  PairSpot.
- `.gitignore` nach PairSpot-Vorbild (Build-Ordner, `local.properties`, `.claude/`, private
  `*BRIEFING*.md`, Schlüssel).
- Git-Autor: GitHub-„noreply"-Adresse statt privater E-Mail.
- **Debug-Werkzeuge (2026-12-04):** alles, was nur zum Testen dient, liegt in `DebugTools.kt`
  (Logcat-Ausgabe unter dem Tag `RingSpot`: Ereignis → Ergebnis, nächster Zeitplan-Wecker,
  Bluetooth aus). Schalter `DEBUG_TOOLS` in `app/build.gradle.kts`: in Testversionen an, in
  Release-Versionen immer aus. Bluetooth-Adressen werden gekürzt ausgegeben. Zum endgültigen
  Entfernen die Datei und alle Aufrufe `DebugTools.` löschen. Warnungen bei Fehlern (WLAN-Anmeldung,
  Geofences) bleiben auch in Release, sie enthalten keine persönlichen Daten.
- Releases über GitHub Actions direkt aus dem Tag, mit Build-Herkunftsnachweis (wie PairSpot).
- **Hinweis Name:** „Ring" ist auch eine bekannte Türklingel-Marke; „RingSpot" ist als eigene
  Wortkombination unkritisch, in README/Store-Texten wird keine fremde Marke genannt.

### 11.2 Signierschlüssel (F6)
PairSpot erzeugt pro Build einen Wegwerf-Schlüssel → jedes Update = Deinstallieren + Neuinstallieren.
Bei RingSpot würden dabei **alle Regeln und die Standort-Freigabe „Immer zulassen" verloren gehen**.
**Entschieden:** ein **dauerhafter Release-Schlüssel**, der **nur als verschlüsseltes GitHub-Secret**
liegt (nicht im Repo, keine Sicherung auf dem PC nötig). Updates sind dann einfache Überinstallationen,
die Regeln bleiben erhalten.
- Einmalig: Schlüssel lokal mit `keytool` erzeugen → per `gh secret set` (Base64) zusammen mit den
  Passwörtern hochladen → lokale Datei löschen.
- Secrets liegen in einer GitHub-**Umgebung „release"**, die nur bei Versions-Tags freigegeben ist;
  Workflows aus Forks/Pull-Requests bekommen sie nicht.
- **Folge:** GitHub-Secrets lassen sich nicht wieder auslesen. Signiert wird **nur** in GitHub Actions.
  Geht das Konto oder Repo verloren, ist der Schlüssel weg → dann einmalig Neuinstallation (Regeln neu
  anlegen). Für eine selbst installierte App vertretbar; eine zusätzliche Offline-Kopie bleibt freiwillig.
- Lokale Test-Builds (WLAN-Debugging) nutzen den Debug-Schlüssel und das Paket
  `io.github.christian1297.ringspot.dev`, damit sie neben der Release-Version installiert sein können
  und sich die Signaturen nie in die Quere kommen.
