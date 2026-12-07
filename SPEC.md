# RingSpot – Spezifikation

| | |
|---|---|
| **App** | RingSpot, Paket `io.github.christian1297.ringspot` |
| **Android** | minSdk 36 (Android 16), targetSdk 37; getestet auf einem Gerät mit Android 16 |
| **Werkzeugkette** | Gradle/Kotlin, Jetpack Compose; `scripts\common.ps1` → `Initialize-BuildEnvironment`; kein Python/Node |
| **Oberste Priorität** | **Minimaler Akkuverbrauch**: bei jeder Abwägung gewinnt die sparsamere Lösung |

Dieses Dokument beschreibt den aktuellen Stand; wie er entstanden ist, steht in der Git-Historie.
Die Abschnittsnummern werden im Code zitiert („SPEC 2.5“) und bleiben deshalb stabil.

---

## 1. Ziel und Umfang

### 1.1 Ziel
RingSpot stellt den Klingelmodus automatisch zwischen **Laut** und **Vibration** um. Der Nutzer legt
**Regeln** an; eine Regel erkennt eine Situation an einem WLAN, einem Ort, einem Bluetooth-Gerät oder
einem Zeitfenster und setzt den gewählten Modus. Beispiel: Nacht → Vibration, Zuhause → Laut,
Arbeit → Vibration, Auto → Laut. Normale App-Rechte genügen: kein ADB, kein Root, kein Daemon.

### 1.2 Funktionen
- Regeln anlegen, bearbeiten, löschen, einzeln ein- und ausschalten, per Ziehen sortieren.
- Vier Erkennungen (Abschnitt 2), je Regel kombinierbar mit „Oder“ oder „Und“ (2.6).
- Die oberste aktive Regel gilt (3.2); eine feste letzte Karte „Außerhalb aller Regeln“ (3.3).
- Hauptschalter „Automatik“, Statuskarte, Warnkarten bei Problemen.
- Verlauf mit Details je Schaltung (8.1), Export und Import als CSV (8.2).
- Optionale Benachrichtigungen (6).
- Deutsch und Englisch.

### 1.3 Bewusst nicht
- Keine Lautstärke-Stufen, kein Kalender, keine Karte.
- „Nicht stören“ und Lautlos werden nie angefasst (4).
- Kein Vordergrunddienst, keine Wake Locks, kein Polling (einzige Ausnahme: WLAN ohne Internet, 2.2),
  keine eigenen Standortabfragen im Hintergrund, keine dauerhafte Benachrichtigung.
- Keine Internet-Berechtigung, keine Telemetrie.
- Keine persönlichen Daten (WLAN-Namen, Koordinaten, Ortsnamen, Geräte) im Code oder in Beispielen.
- Kein Play Store; Installation per APK aus den GitHub-Releases.

### 1.4 Ziele für den Alltag
- Betreten per WLAN: umgeschaltet spätestens 30 s nach der Verbindung (Bildschirm aus).
- Verlassen: spätestens 5 min nach dem Verlassen eines Orts bzw. 3 min nach WLAN-Verlust.
- Kein messbarer Mehrverbrauch in der Akkustatistik über 24 h.
- Eine Änderung des Nutzers wird nie zurückgedreht; geschaltet wird nur bei Regelwechseln (3.4).

### 1.5 Gemessen (Testgerät, Android 16)
- Nachttest 10 h auf Akku: RingSpot im Hintergrund **etwa 0,2 mAh**, rund 2 s CPU bei Bildschirm
  aus, 8 h tiefer Ruhezustand, keine Abstürze. Ankündigungen desselben WLANs wecken die App nicht.
- W−-Job: startet unter 1 s nach dem Abschalten des WLANs (am Schreibtisch, ohne Ruhezustand).
- Geofence mit Test-Standorten: ENTER nach etwa 5 s, EXIT unter 1 s.
- Standort an/aus kommt bei Manifest-Empfängern **nicht** an; deshalb Prüfung beim Öffnen der App (2.3).
- Das Play-Dienste-Paket bringt keine zusätzlichen Berechtigungen mit.

---

## 2. Erkennungen

Die App läuft nie dauerhaft. Android weckt sie bei einem Ereignis, sie wertet in Millisekunden aus und
beendet sich. Angemeldet wird nur, was eingeschaltete Regeln brauchen; ohne Regeln oder bei
ausgeschalteter Automatik ist alles abgemeldet.

| Signal | Mechanismus | Angemeldet, wenn |
|---|---|---|
| **W+** WLAN verbunden | `registerNetworkCallback(TRANSPORT_WIFI, PendingIntent)` | eine Regel WLAN nutzt |
| **W−** WLAN weg | `JobScheduler`-Job, Bedingung „Mobilfunk ist Standardnetz“ | nach jedem W+ |
| **G+ / G−** Ort betreten / verlassen | Play-Dienste `GeofencingClient` | eine Regel einen Ort hat |
| **B+ / B−** Bluetooth verbunden / getrennt | Manifest-Empfänger `ACL_CONNECTED` / `ACL_DISCONNECTED` | eine Regel Bluetooth nutzt |
| **Z** Zeitfenster-Grenze | ein ungefährer Wecker `setAndAllowWhileIdle` | eine Regel ein Zeitfenster hat |

Immer angemeldet (selten): Neustart, App-Update, Uhrzeit- und Zeitzonenwechsel (3.5).

### 2.1 WLAN verbunden (W+)
- Die PendingIntent-Anmeldung ist **einmalig**: Das System gibt sie nach dem Auslösen frei und löst
  sofort aus, wenn schon ein WLAN verbunden ist. Deshalb eine **Kette**: W+ plant den W−-Job,
  der W−-Job meldet W+ neu an.
- Android filtert nicht nach Namen: W+ kommt bei jedem WLAN, auch fremden. Die App vergleicht den
  Namen mit den Regeln.
- Den WLAN-Namen liest `WifiManager.getConnectionInfo()`. Das braucht den genauen Standort,
  „Immer zulassen“ und eingeschalteten Standortdienst; sonst ist der Name unbekannt und es passiert nichts.
- WLAN-Namen werden exakt verglichen (nur Anführungszeichen und Leerraum am Rand zählen nicht).

### 2.2 WLAN weg (W−)
Android meldet „WLAN getrennt“ nur an dauerhaft laufende Prozesse. Ersatz ohne Polling (Ausnahme siehe „WLAN ohne Internet“):
- Nach W+ wartet **ein** Job mit der Bedingung „Standardnetz ist Mobilfunk“. Solange das WLAN hält,
  schläft er; das System prüft die Bedingung ohnehin. Mindestwartezeit 1 Minute, damit kurze Aussetzer
  nicht zählen. Der Job übersteht keinen Neustart (bewusst: er könnte laufen, bevor das WLAN wieder
  verbunden ist). Ist nach dem Neustart ein WLAN gemerkt, aber keines verbunden, wird er neu geplant.
- Startet der Job, ist das WLAN weg → W−, und W+ wird neu angemeldet.
- **WLAN ohne Internet** (Auto, Drucker, Anmeldeseite): Mobilfunk ist dann Standardnetz, das WLAN aber
  noch verbunden. Der Job wertet es nach Namen aus und meldet W+ nur für WLANs mit Internet neu an,
  damit es nicht sofort wieder auslöst. Das Verlassen dieses WLANs meldet dann kein Signal mehr.
  Deshalb prüft **nur solange ein gemerktes WLAN einer Regel ein WLAN ohne Internet ist** ein Job
  etwa alle 15 Minuten nach (ungefähr, das System darf bündeln). Ist das WLAN weg, gilt W−. Die
  Nachprüfung endet mit W+, sobald das WLAN Standardnetz ist oder kein WLAN einer Regel mehr gemerkt ist.
- **Nachprüfen ohne eigene Weckrufe:** Zwei Lücken bleiben (WLAN weg ohne Mobilfunk; direkter Wechsel
  in ein anderes WLAN, während der Job wartet). Deshalb vergleicht die App bei jedem Ereignis, das sie
  ohnehin weckt (Ort, Bluetooth, Zeitfenster, App öffnen), das aktuelle WLAN mit dem gespeicherten
  Stand. Beim Ort geschieht das **vor** der Auswertung.
- Hat eine Regel nur WLAN, empfiehlt der Editor, zusätzlich einen Ort einzutragen.

### 2.3 Ort (G+ / G−)
- Geofences der Play-Dienste: Kreis um einen Punkt, Radius 100, 150, 200, 300, 500, 750 oder 1000 m
  (Standard 150 m). Sehr sparsam, weil die Play-Dienste die Ortung für alle Apps bündeln; Verzögerung
  typisch 2–5 Minuten.
- `setNotificationResponsiveness` 2 Minuten: Die Play-Dienste dürfen einen Wechsel bis zu 2 Minuten
  später melden und dafür seltener prüfen. Spart Akku; die Verzögerung bleibt im Rahmen von 2–5 Minuten.
- Anmeldung mit `INITIAL_TRIGGER_ENTER | INITIAL_TRIGGER_EXIT`, ohne Ablauf. Ein neuer oder
  verschobener Ort gilt damit sofort als „drinnen“ oder „draußen“.
- Neu angemeldet wird nach Neustart, Update, beim Speichern und als Sicherheitsnetz beim Öffnen der App,
  wenn sich Berechtigungen oder der Standortdienst geändert haben.
- Melden die Play-Dienste die Orte als nicht verfügbar (meist Standort aus): Warnkarte mit
  „Erneut versuchen“, Eintrag unter den Problemen im Verlauf. Sind die Orte wieder angemeldet (oder
  wird die Automatik ausgeschaltet), verschwindet die Problem-Benachrichtigung.
- Neu anmelden heißt: alle Geofences entfernen, danach die aktuellen hinzufügen. Laufen mehrere
  Anmeldungen kurz nacheinander (z. B. Speichern und Öffnen), fügt nur die neueste hinzu; eine ältere
  würde sonst nach dem Entfernen der neueren veraltete Orte eintragen. Ausschalten verwirft wartende
  Anmeldungen ebenso.
- Höchstens 100 Geofences (Grenze der Play-Dienste).
- Die Bibliothek ist proprietär; das gemergte Manifest wird geprüft (keine zusätzlichen Rechte).

### 2.4 Bluetooth (B+ / B−)
- Auswahl aus den **gekoppelten** Geräten, mit Suchfeld; kein Scan, kein Standort. Gespeichert werden
  Adresse und Name; Texte zeigen nur den Namen.
- Signale: `ACL_CONNECTED` / `ACL_DISCONNECTED`, zusätzlich A2DP- und Headset-Statuswechsel. Der
  Empfänger ist nur eingeschaltet, solange eine eingeschaltete Regel Bluetooth nutzt.
- **Entprellen:** Ein Trennen zählt erst, wenn das Gerät etwa **1 Minute** weg bleibt (ein einmaliger
  Job je Gerät). Verbindet es sich vorher neu, wird der Job verworfen.
- **Startzustand** (Neustart, App-Start, neue Regel): einmal die verbundenen Geräte über die
  Profil-API (A2DP, Headset, LE Audio) und GATT abfragen. Der Abgleich fügt nur hinzu; entfernt wird nur
  über Trenn-Ereignisse. Gemerkte, aber nicht gefundene Geräte bekommen das verzögerte Trennen.
  Ein Gerät, das per LE verbunden ist (Uhr, Fitnessband), gilt nicht als getrennt.
- Nutzt keine eingeschaltete Regel mehr Bluetooth, vergisst die App die verbundenen Geräte (der
  Empfänger ist dann aus, ein Trennen käme nie an). Wird eine solche Regel wieder eingeschaltet, liest
  der Abgleich den Stand neu.
- Bluetooth aus: Android meldet für jedes Gerät `ACL_DISCONNECTED`; die Regeln enden nach dem Entprellen.
- **Berechtigung entzogen:** Ohne „Geräte in der Nähe“ kommt kein Trennen mehr an. Beim nächsten
  Anmelden (Öffnen der App nach der Rechte-Änderung, Neustart, Update) vergisst die App deshalb die
  verbundenen Geräte, wie bei Bluetooth aus (Verlauf: „Berechtigung ‚Geräte in der Nähe‘ entzogen“,
  nachgeholt). Die Warnkarte fragt die Berechtigung wieder an.

### 2.5 Zeitfenster (Z)
- Je Regel: Wochentage, Beginn, Ende. Ende vor Beginn = über Mitternacht, gilt ab dem Beginn-Tag.
- **Ungefähre Wecker** ohne Sonderrecht für exakte Wecker: Android darf bündeln, geschaltet wird
  einige Minuten später. Immer nur **ein** Wecker für die nächste Grenze aller Zeitfenster.
- Neu gesetzt bei App-Start, Speichern, Neustart, Update, Uhrzeit- und Zeitzonenwechsel.
- Überall mit „ca.“ angezeigt („Mo–Fr · ca. 22:00–06:30“); Editor-Hinweis „Schaltet ein paar Minuten
  nach der Uhrzeit.“

### 2.6 Mehrere Erkennungen in einer Regel
- **„Oder“** (Standard): aktiv, sobald eine Erkennung zutrifft. **„Und“**: aktiv nur, solange alle
  zutreffen.
- Mehrere WLAN-Namen oder Bluetooth-Geräte zählen als **eine** Erkennung („eins davon“).
- Die Auswahl „Abfragelogik: Und / Oder“ erscheint im Editor ab zwei Arten von Erkennung. Zwischen den
  Erkennungen steht „und“ bzw. „oder“, in der Regelliste ein „+“ zwischen den Symbolen bei „Und“.
- Kein UND/ODER je einzelner Bedingung (zu komplex).

---

## 3. Regellogik

Die Logik liegt ohne Android-Klassen in `Engine.kt` und ist per Unit-Test abgedeckt.

### 3.1 Gespeicherter Zustand
Je Regel: `inWifi`, `inFence`, `inBluetooth`, `inSchedule`. Dazu die geltende Regel (`winner`), die
verbundenen Bluetooth-Geräte und `modeBefore` (Modus vor der ersten Regel, für „Vorheriger Modus“).

### 3.2 Aktiv, Reihenfolge, Wechsel
- Eine Regel ist **aktiv** nach ihrer Abfragelogik (2.6).
- **Die Reihenfolge entscheidet** wie bei Firewall-Regeln: Von mehreren aktiven Regeln gilt die
  **oberste**. Die anderen sind **nachrangig** (Abzeichen) und lösen nichts aus.
- Nur **Wechsel** der geltenden Regel schalten:
  - Eine Regel wird die geltende → ihr Modus wird gesetzt.
  - Die geltende endet und eine andere ist aktiv → deren Modus.
  - Die geltende endet und keine ist aktiv → „Außerhalb aller Regeln“ (3.3).
  - Wiederholte Ereignisse ohne Wechsel → nichts.
- Beim ersten Übergang von „keine Regel“ zu einer Regel wird der aktuelle Modus als `modeBefore` gemerkt.
- **Sortieren:** am Griff ⋮⋮ ziehen; über der Liste steht „Nach Priorität“. Neue und importierte
  Regeln kommen ans Ende. Eine neue Reihenfolge wirkt sofort. Hält man die Regel nahe am oberen oder
  unteren Rand, scrollt die Liste mit (schneller, je näher am Rand), so lassen sich Regeln auch über
  den sichtbaren Bereich hinaus verschieben. Mit TalkBack: Aktionen „Nach oben“ / „Nach unten“.
- **Abschalten oder Löschen** der geltenden Regel zählt wie ihr Ende. Entfernt man im Editor eine
  Erkennung, zählt deren letzter Stand nicht mehr. Nach jedem Speichern, Sortieren, Ein- und
  Ausschalten wird neu bewertet. Ausgeschaltete Regeln sind komplett abgemeldet.
- **Modus der geltenden Regel geändert:** Stellt man im Editor den Modus der Regel um, die gerade
  gilt, wird der neue Modus sofort gesetzt (Verlauf: „Arbeit geändert → Laut“). Dafür merkt sich der
  Zustand den Modus der geltenden Regel (`winnerMode`). Andere Änderungen an ihr schalten nichts.
- Ausschalten der Automatik meldet alles ab und vergisst den Zustand; der Verlauf bleibt.
- **Von Hand überstimmt:** Weicht der echte Klingelmodus vom Modus der geltenden Regel ab (auch Lautlos
  oder „Nicht stören“), zeigt die Statuskarte „Von Hand geändert“ (bzw. „Nicht stören ist an“) und dass
  RingSpot erst beim nächsten Wechsel wieder schaltet. Hat RingSpot wegen „Nicht stören“ nicht
  umgeschaltet (letzte Schaltung „nicht umgeschaltet“), steht dort „Nicht umgeschaltet“ statt
  „Von Hand geändert“. Die Regel bekommt das Abzeichen „überstimmt“ und
  einen gestrichelten Rahmen. Ein Knopf stellt den Regelmodus wieder her, aber nur zwischen Laut und
  Vibration (Lautlos und „Nicht stören“ beenden darf nur eine App mit Zugriff auf „Nicht stören“).
  Reiner Vergleich beim Anzeigen, nichts wird gespeichert.
- „Nicht stören“ beim Beginn einer Regel: Der Modus wird **nicht nachgeholt**, wenn „Nicht stören“
  endet; erst der nächste Wechsel schaltet (nur Wechsel zählen). Die Hilfe erklärt das.
- **Regelnamen sind eindeutig** (Groß-/Kleinschreibung und Leerraum am Rand zählen nicht, `ruleNameKey`):
  Statuskarte, Verlauf und Benachrichtigungen nennen Regeln nur beim Namen. Der Editor weist einen
  schon vergebenen Namen ab („Eine Regel mit diesem Namen gibt es schon.“), der Import hängt „ (2)“,
  „ (3)“ … an (8.2).

### 3.3 Außerhalb aller Regeln
Eine feste letzte Karte in der Liste, wie die Default Policy einer Firewall (gestrichelt, kein Griff,
kein Schalter, Antippen öffnet ein Auswahlblatt). Sie gilt, wenn die letzte aktive Regel endet.

| Option | Wirkung |
|---|---|
| **Nichts ändern** (Standard) | Modus bleibt |
| **Vorheriger Modus** | `modeBefore` wiederherstellen |
| **Laut** | auf Laut stellen |
| **Vibration** | auf Vibration stellen |

Die gewählte Option wird **immer** ausgeführt, auch wenn der Nutzer zwischendurch selbst umgestellt
hat. Wer seine Einstellung behalten will, wählt „Nichts ändern“.

### 3.4 Nie gegen den Nutzer
RingSpot beobachtet den Klingelmodus zwischen den Wechseln nicht und stellt ihn nie „zurück“.
„Nicht stören“ und Lautlos haben immer Vorrang (4).

### 3.5 Neustart, Update, Sonderfälle
- `BOOT_COMPLETED` und `MY_PACKAGE_REPLACED`: alles neu anmelden. Kein Umschalten allein deswegen;
  erst ein echter Wechsel schaltet.
- Nach „Beenden erzwingen“ stellt Android nichts mehr zu, bis die App geöffnet wird.
- Fehlende Rechte, Standort aus, Orte nicht verfügbar, Akku eingeschränkt: Warnkarte auf der
  Startseite, optional Benachrichtigung.
- **Ruhezustand:** Wird eine App monatelang nicht geöffnet, pausiert Android sie, entzieht die
  Berechtigungen und löscht Wecker und Jobs. RingSpot läuft gerade ohne Öffnen. Solange „App-Aktivität
  pausieren“ für RingSpot an ist (`PackageManager.isAutoRevokeWhitelisted()` = false) und eine Regel
  eingeschaltet ist, zeigt die Startseite eine Warnkarte; der Knopf öffnet die passende
  Systemeinstellung (`Intent.ACTION_AUTO_REVOKE_PERMISSIONS`). Keine Berechtigung nötig.

### 3.6 Robustheit
- Ereignisverarbeitung, Problem-Einträge und Zurücksetzen laufen gesperrt (`@Synchronized`).
- Eine beschädigte gespeicherte Regel wird übersprungen, statt alle zu verlieren.
- Eine fehlgeschlagene Standortabfrage im Editor führt zu einer Meldung, nicht zum Absturz. Die Abfrage
  endet spätestens nach 30 s („Standort nicht verfügbar.“) und wird abgebrochen, sobald der Editor
  geschlossen wird; sie läuft nie im Hintergrund weiter.
- Neu angemeldet wird beim Öffnen der App nur einmal je Prozess oder wenn sich Berechtigungen bzw.
  Standort an/aus geändert haben.
- Eingaben in den Ort- und Zeitfenster-Blättern überstehen das Drehen.

---

## 4. Klingelmodus setzen
- `AudioManager.setRingerMode(RINGER_MODE_NORMAL | RINGER_MODE_VIBRATE)`; dafür braucht es keine
  Berechtigung. Lautstärke-Stufen bleiben unverändert.
- Ist „Nicht stören“ aktiv oder das Handy lautlos, ändert RingSpot **nichts** und vermerkt
  „nicht umgeschaltet“. Änderungen an „Nicht stören“ bräuchten `ACCESS_NOTIFICATION_POLICY`; das wird
  bewusst nicht angefragt.

---

## 5. Berechtigungen

Jede Laufzeit-Berechtigung wird erst angefragt, wenn eine Funktion sie braucht.

| Berechtigung | Wann angefragt | Wofür |
|---|---|---|
| `ACCESS_FINE_LOCATION` + `ACCESS_COARSE_LOCATION` | im Editor bei „Aktuelles WLAN“ oder „Aktueller Standort“; sonst per Warnkarte, sobald eine Regel WLAN oder einen Ort nutzt | WLAN-Namen lesen, Geofences, aktueller Standort |
| `ACCESS_BACKGROUND_LOCATION` | Warnkarte → Systemeinstellung „Immer zulassen“; fragt Android nicht mehr nach (`shouldShowRequestPermissionRationale` = false nach einer Ablehnung), öffnet die Karte die App-Info | WLAN-Name und Geofences im Hintergrund |
| `BLUETOOTH_CONNECT` („Geräte in der Nähe“) | beim Hinzufügen eines Bluetooth-Geräts; sonst per Warnkarte | gekoppelte Geräte, Verbindungen |
| `POST_NOTIFICATIONS` | beim Einschalten der Benachrichtigungen | Benachrichtigungen |
| `ACCESS_WIFI_STATE`, `ACCESS_NETWORK_STATE` | normal | WLAN-Info, Netz-Callback, Job-Bedingung |
| `RECEIVE_BOOT_COMPLETED` | normal | neu anmelden nach Neustart |

**Bewusst nicht:** `INTERNET`, `FOREGROUND_SERVICE`, `WAKE_LOCK`, `ACCESS_NOTIFICATION_POLICY`,
`NEARBY_WIFI_DEVICES`, `SCHEDULE_EXACT_ALARM`. `INTERNET`, `WAKE_LOCK` und `FOREGROUND_SERVICE` werden
per `tools:node="remove"` auch aus Bibliotheken entfernt.
Härtung: `allowBackup=false` (WLAN-Namen und Koordinaten sind persönlich); Empfänger nicht exportiert,
außer für System-Broadcasts.

---

## 6. Benachrichtigungen
- Standard **aus**; beim Einschalten wird `POST_NOTIFICATIONS` angefragt. Wird es verweigert, bleibt
  der Schalter aus, mit Hinweis.
- Drei Arten, einzeln schaltbar, je ein eigener Android-Kanal:

| Art | Beispiel | Standard |
|---|---|---|
| **Umgeschaltet** | „Arbeit aktiv → Vibration“, verschwindet nach 1 Minute; nur wenn sich der Modus wirklich geändert hat | an |
| **Nicht umgeschaltet** | „Nicht stören“ oder lautlos war aktiv | aus |
| **Probleme** | Standort ausgeschaltet, Hintergrund-Standort fehlt | an |

- Keine dauerhafte Benachrichtigung.

---

## 7. Akku
- Kein dauerhaft laufender Prozess; geweckt wird die App nur durch die Signale aus Abschnitt 2.
- Höchstens ein wartender Job je Zweck (W− einmal, WLAN-Nachprüfung einmal, Bluetooth-Trennen
  einmal je Gerät), gelöscht, sobald er nicht mehr gebraucht wird.
- Kein Polling, keine Wake Locks, kein Vordergrunddienst. Einzige Ausnahme: die WLAN-Nachprüfung alle
  etwa 15 Minuten, nur solange ein gemerktes WLAN einer Regel keinen Internetzugang hat (2.2).
- Der Standort wird nur einmal abgefragt, wenn im geöffneten Editor „Aktueller Standort“ gewählt wird.
- Größte Posten: W+ bei jedem WLAN und Bluetooth-Ereignisse bei jedem Gerät; jeweils nur kurzes Wecken.

---

## 8. Oberfläche

**Startseite** (von oben):
- **Statuskarte:** Modus groß mit Symbol, geltende Regel „· seit HH:MM“, „Danach: …“ (nächste aktive
  Regel darunter oder „Außerhalb aller Regeln“), Schalter „Automatik“.
- **Warnkarten** bei Problemen: kurzer Titel (das Problem, z. B. „Standort ist aus“), darunter eine
  kurze Zeile mit der Folge („WLAN und Orte schalten nicht.“), Knopf darunter (Erlauben,
  Einstellungen öffnen, Einschalten, Erneut versuchen). Ausgewogene Zeilenumbrüche ohne Silbentrennung;
  Begriffe in Anführungszeichen werden nicht umbrochen. Standort-Karten nur, wenn eine Regel WLAN oder einen Ort nutzt.
- **Verlauf** (8.1).
- **„Deine Regeln“** mit Hinweis „Nach Priorität“; je Regel eine Karte: Griff, Symbol, Name, Abzeichen
  („aktiv“, „nachrangig“, „überstimmt“), Erkennungs-Symbole, Modus, Zeitfenster-Zeile, Schalter.
  Antippen öffnet den Editor.
- Letzte Karte **„Außerhalb aller Regeln“** (3.3), unten rechts **„+ Regel“**.

**Editor:** Symbol und Name; **„Wenn“** mit Abfragelogik (2.6), Liste der Erkennungen und
„Erkennung hinzufügen“ (Auswahlblatt: aktuelles WLAN, aktueller Standort, Bluetooth-Gerät, Zeitfenster,
WLAN von Hand, Koordinaten); **„Dann“** Laut / Vibration; „Speichern“. Löschen über das Menü ⋮ mit
Rückfrage.

**Einstellungen:** Benachrichtigungen als Karte (Hauptschalter, die drei Arten eingerückt), Regeln
sichern (8.2), Über mit „So funktioniert RingSpot“ (Technik je Erkennung, Akku, Grenzen, Datenschutz in
einfacher Sprache) und Lizenzen.

**Gestaltung:** Material 3 mit Farben aus dem Systemthema (Laut = Hauptfarbe, Vibration =
Akzentfarbe; ab Android 12 immer vorhanden, daher keine eigene Palette). Regel-Karte und „+ Regel“ wachsen in den Editor
(Container-Transform), Einstellungen mit Shared Axis X, Predictive Back; Inhalte animieren weich.
Texte in der App so kurz wie möglich, ohne Gedankenstriche als Satzzeichen.

### 8.1 Verlauf
- Gespeichert: die **letzten 50 Schaltungen** lokal. Dazu getrennt die letzten 50 Ereignisse ohne
  Wechsel und Probleme; gleiche Einträge unter den letzten fünf ersetzen den älteren. Ein beschädigter
  Eintrag wird beim Lesen übersprungen, der Rest bleibt.
- **Zugeklappt:** „Verlauf“ und „N Schaltungen heute“, rechts ⋮ und Pfeil. Die letzte Schaltung steht
  schon in der Statuskarte und wird nicht wiederholt. Beim Öffnen der App immer zugeklappt.
- **Ausgeklappt:** alle Einträge, neueste oben, höchstens **40 % der Bildschirmhöhe**. Gescrollt wird in
  der Liste; am Ende geht das Scrollen nicht an die Seite über. Die Liste gibt dort bis 40 dp nach und
  federt zurück. Über und unter der Liste scrollt die Seite.
- **Einträge:** „**Regel** aktiv → Modus“, „**Regel** beendet → Modus“, „**Regel** beendet, **andere**
  aktiv → Modus“; Regelnamen fett. Benachrichtigungen nutzen dieselben Texte.
- **Details** (Antippen): „Auslöser“ (Symbol, Text, Uhrzeit mit Sekunden), „Klingelmodus“ (vorher →
  nachher, ggf. „nichts geändert“ / „abgelehnt“), „Regeln“ (Stand jeder Regel danach: Abzeichen wie in
  der Liste, Erkennungen als Plakette mit ✓ / ✗, „+“ bei „Und“, ausgeschaltete grau).
  WLAN-Namen werden **nicht** gespeichert, nur die passenden Regeln; unbekannte Bluetooth-Geräte nur mit
  dem Ende der Adresse.
- **Menü ⋮ „Alle Ereignisse zeigen“** mischt die Ereignisse ohne Wechsel (grau, Info-Symbol) und
  Probleme (Warnsymbol) ein; gilt, solange die App offen ist.
- **Verpasste Schaltungen:**
  - Verspätung ab 5 Minuten (Ort: ab der Ortung, Zeitfenster: ab der Grenze) → „N Min. verspätet“ und
    Uhr-Symbol. Beim Zeitfenster nur, wenn der Wecker der Grenze die App geweckt hat; eine Regel, die
    mitten im Fenster gespeichert oder eingeschaltet wird, ist nicht verspätet. Gerechnet mit Zeitzone,
    die Zeitumstellung zählt nicht als Verspätung.
  - „Nachgeholt“, wenn eine Nachprüfung (WLAN, Bluetooth-Abgleich) die geltende Regel geändert hat.
  - Warnkarte, solange die Akkunutzung auf „Eingeschränkt“ steht oder die App in der strengsten
    Standby-Gruppe ist und eine Regel eingeschaltet ist; Knopf öffnet die App-Info.
- Kein Akku-Mehrverbrauch: Details entstehen nur, wenn ein Ereignis ohnehin verarbeitet wird.

### 8.2 Export / Import
- **CSV** (RFC 4180), UTF-8 mit BOM, Semikolon, Kopfzeile, eine Zeile je Regel:
  `name;aktiv;symbol;modus;wlans;breite;laenge;radius_m;bluetooth;tage;von;bis;alle`
  - `aktiv`, `alle`: `ja` / `nein` (`alle` fehlt oder `nein` = „Oder“).
  - `symbol`, `modus`, `tage`: feste englische Werte (`HOME`, `LOUD`, `MON,TUE` …).
  - `wlans`: mehrere Namen durch Zeilenumbruch in einer Zelle.
  - `breite` / `laenge` mit Punkt; leer = kein Ort.
  - `bluetooth`: je Gerät eine Zeile `Adresse Name`.
  - `von` / `bis`: `HH:MM`; leer = kein Zeitfenster.
  - Unbekannte Spalten werden ignoriert.
- **Export:** Speichern-Dialog des Systems (keine Berechtigung), Dateiname
  `ringspot-regeln-JJJJ-MM-TT.csv` bzw. `ringspot-rules-…` auf Englisch. Hinweis, dass die Datei
  WLAN-Namen und Koordinaten enthält.
- **Import:** Öffnen-Dialog, dann „Ersetzen“ (mit zweiter Bestätigung) oder „Hinzufügen“. Ungültige
  Zeilen werden übersprungen und gezählt. Danach wird alles neu angemeldet.
- Nur Regeln: kein Verlauf, kein Zustand, keine Einstellungen, nicht „Außerhalb aller Regeln“.
- **Schutz:** Zellen, die mit `= + - @`, Tab oder CR beginnen, bekommen beim Export ein Hochkomma (sonst Formel im
  Tabellenprogramm), beim Import wird es entfernt. Höchstens 1 MB und 50 Regeln je Datei, Namen bis 60,
  WLAN-Namen bis 32 Zeichen. Dieselben Grenzen gelten im Editor (`Limits` in `Model.kt`): höchstens
  50 Regeln, Namen bis 60, WLAN-Namen bis 32 Zeichen, Gerätenamen werden auf 60 Zeichen gekürzt. Alle Zeilenenden (CRLF, LF, CR) werden gelesen.

---

## 9. Entwicklung und Test
- `build.cmd`: Unit-Tests und die optimierte Testversion **RingSpot Dev** (Build-Typ `dev`: R8 wie
  Release, nicht debuggable, Paket `…ringspot.dev`, Debug-Schlüssel). `scripts\install-dev.ps1`
  installiert sie per USB oder WLAN-Debugging und kompiliert sie vorab (`cmd package compile -m speed`).
- Der Build-Typ `debug` hat dasselbe Paket und denselben Schlüssel; er ersetzt die Dev-Version samt
  Daten und erlaubt `run-as`.
- **Testkniffe:** Orte mit Test-Standorten (`appops set <paket> android:mock_location allow`, danach
  wieder `deny`); WLAN-Verlust per `adb shell svc wifi disable` (nur über USB); Akku-Einschränkung per
  `cmd appops set <paket> RUN_ANY_IN_BACKGROUND ignore`, zurück mit `allow`; Sprache je App per
  `cmd locale set-app-locales <paket> --locales en-US`.
- **Debug-Werkzeuge** liegen in `DebugTools.kt` (Logcat-Tag `RingSpot`: Ereignis → Ergebnis, nächster
  Zeitfenster-Wecker; Bluetooth-Adressen gekürzt). Schalter `DEBUG_TOOLS` in `app/build.gradle.kts`:
  in Test-Builds an, im Release immer aus.

## 10. Bekannte Grenzen
- WLAN weg wird nur über Mobilfunk bemerkt; ohne mobile Daten, im Flugmodus oder ohne SIM erst beim
  nächsten anderen Ereignis oder beim Öffnen der App (2.2), bis dahin bleibt die Regel aktiv.
  Ein WLAN ohne Internet wird erst bei der Nachprüfung als verlassen erkannt,
  also bis zu etwa 15 Minuten später.
- Zeitfenster schalten einige Minuten später (2.5); Orte reagieren mit 2–5 Minuten Verzögerung (2.3).
- Bei eingeschränkter Akkunutzung kommen Ereignisse verspätet oder gar nicht; RingSpot warnt (8.1).
- Orte brauchen die Google-Play-Dienste.
- „Nicht stören“ beim Beginn einer Regel wird nicht nachgeholt (3.2).
- Eine entzogene Bluetooth-Berechtigung bemerkt RingSpot erst beim Öffnen oder nach einem Neustart (2.4).
- Nach Monaten ohne Öffnen kann Android die App pausieren; RingSpot warnt, solange das möglich ist (3.5).

---

## 11. Veröffentlichung auf GitHub
Öffentliches Repository `christian1297/RingSpot`, MIT-Lizenz.

### 11.1 Inhalt und Sauberkeit
- `README.md` (Englisch mit deutschem Kurzteil, neutrale Screenshots in `docs/screenshots`),
  `LICENSE`, `SECURITY.md`, `THIRD_PARTY_NOTICES.md` (Play-Dienste-Bibliothek ausdrücklich als
  proprietär genannt). Keine fremden Markennamen.
- Code-Kommentare auf Englisch.
- **Keine persönlichen Daten** im Repo: keine WLAN-Namen, Koordinaten, Ortsnamen, Gerätenamen,
  E-Mail-Adressen, keine Screenshots mit echten Daten. `scripts/check-private.ps1` sucht vor jedem Push
  und in der CI nach E-Mail-Adressen, Bluetooth-Adressen und Koordinaten, dazu nach eigenen Begriffen aus
  der nicht eingecheckten `scripts/private-patterns.txt`.
- Git-Autor: neutrale Kennung „RingSpot“ mit einer noreply-Adresse (lokale `git config`), nie die
  private E-Mail.
- `.gitignore`: Build-Ordner, `local.properties`, `.claude/`, `*BRIEFING*.md`, Schlüsseldateien,
  `scripts/private-patterns.txt`.
- **CI** (`ci.yml`, bei Push und Pull-Request): Datenprüfung, Gradle-Wrapper-Prüfung, Unit-Tests, Lint,
  Release-Build. Nur Lesezugriff, keine Secrets.

### 11.2 Release und Signierschlüssel
Ein **dauerhafter Release-Schlüssel**, damit Updates über die alte Version installiert werden und
Regeln sowie „Immer zulassen“ erhalten bleiben.
- Der Schlüssel liegt **nur als GitHub-Secret** in der Umgebung **„release“**, freigegeben nur für Tags
  `v*`; Forks und Pull-Requests bekommen ihn nicht.
- Einmalig erzeugt mit `scripts/new-release-key.ps1`: Zufallspasswörter, die vier Secrets
  (`RINGSPOT_KEYSTORE_BASE64`, `RINGSPOT_KEYSTORE_PASSWORD`, `RINGSPOT_KEY_ALIAS`,
  `RINGSPOT_KEY_PASSWORD`) nacheinander über die Zwischenablage, danach Schlüsseldatei gelöscht.
- Secrets lassen sich nicht auslesen; signiert wird **nur** in GitHub Actions. Geht der Schlüssel
  verloren, ist einmalig eine Neuinstallation nötig (Regeln vorher exportieren).
- **Release-Workflow** (`release.yml`, bei Tag `vMAJOR.MINOR.PATCH`):
  1. *build*: Datenprüfung, Tests, Lint, unsignierter Release-Build; keine Secrets.
     `versionName` = Tag ohne „v“, `versionCode` = Major·10000 + Minor·100 + Patch.
  2. *sign*: signiert mit `apksigner` (eigener Job, führt keinen Build-Code aus), `SHA256SUMS`.
  3. *release*: Build-Herkunftsnachweis (`gh attestation verify`) und ein **Entwurf**, der von Hand
     veröffentlicht wird.
- Test-Builds nutzen den Debug-Schlüssel und das Paket `…ringspot.dev`, damit sie neben der
  Release-Version laufen.
