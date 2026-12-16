# Kaffee Kiosk

Offline-Prepaid-Abrechnung für die Büro-Kaffeemaschine auf einem Android-Tablet: PIN eingeben,
Kaffee antippen, fertig. Alle Daten bleiben auf dem Tablet und werden einmal täglich auf einen
USB-Stick exportiert.

- `core/`: Buchungslogik, PINs, Export und Wiederherstellung (reines Kotlin, mit Tests)
- `app/`: Android-App (Android 13 oder neuer, ausgelegt für Android 16/17 und Tablets im Querformat)
- `docs/SETUP.md`: Einrichtung des Tablets im Kiosk-Modus (Device Owner)

## App installieren

### 1. APK besorgen

**Variante A: fertige APK aus den Releases (empfohlen)**

Unter [Releases](https://github.com/JulianLeQuack/coffee-tracker/releases) die neueste Datei
`kaffee-kiosk-vX.Y.Z.apk` herunterladen. Alle Releases sind mit demselben Schlüssel signiert,
Updates lassen sich also einfach darüber installieren, ohne dass Daten verloren gehen.

Zum Ausprobieren eines Pull Requests gibt es zusätzlich bei jedem CI-Lauf unter **Actions >
Artifacts** eine Debug-APK (`kaffee-kiosk-debug-apk`). Die ist mit einem wechselnden
Schlüssel signiert und gehört nicht aufs Kiosk-Tablet.

**Variante B: selbst bauen**

Voraussetzung: [Android Studio](https://developer.android.com/studio) (bringt JDK und Android SDK mit).

```
git clone https://github.com/JulianLeQuack/coffee-tracker.git
cd coffee-tracker
./gradlew :app:assembleDebug
```

Die APK liegt dann unter `app/build/outputs/apk/debug/app-debug.apk`.

### 2. APK auf das Gerät bringen

**Per USB-Kabel mit adb** (empfohlen, für das Kiosk-Tablet ohnehin nötig):

1. Am Gerät die Entwickleroptionen freischalten: *Einstellungen > Über das Telefon/Tablet >
   Build-Nummer* siebenmal antippen.
2. In den Entwickleroptionen **USB-Debugging** einschalten.
3. Gerät per USB anschließen und die Nachfrage am Gerät bestätigen.
4. Installieren (adb gehört zu den Android SDK Platform-Tools):
   ```
   adb install -r kaffee-kiosk-vX.Y.Z.apk
   ```

**Ohne Rechner:** APK auf das Gerät kopieren (z. B. per USB-Stick oder Download), in der
Dateien-App antippen und die Installation aus unbekannten Quellen für diese App einmalig erlauben.

### 3. Erster Start

Beim ersten Start legt die App eine 6-stellige Admin-PIN fest und die fünf Standard-Kaffees an (Cappuccino, Espresso, Kaffee, Espresso 2x, Kaffee 2x).
Danach im Admin-Modus (Schloss-Symbol auf dem PIN-Bildschirm) Preise, PayPal.me-Link, Nutzer und
den USB-Exportordner einrichten.

Für den gesperrten Kiosk-Betrieb auf dem Tablet folgt danach die Anleitung in
[docs/SETUP.md](docs/SETUP.md).

## Auf einem Android-Handy testen

Das geht, solange das Handy **Android 13 oder neuer** hat. Einfach die APK wie oben installieren.
Dabei gilt:

- **Ohne Kiosk-Sperre:** Der Kiosk-Modus greift nur, wenn die App als Device Owner eingerichtet
  ist, und das verlangt ein frisch zurückgesetztes Gerät. Auf dem privaten Handy also **keinen**
  Device Owner setzen. Die App läuft dann ganz normal, und Home- und Zurück-Taste funktionieren.
  Lauter+Leiser (3 Sekunden gedrückt) öffnet trotzdem den Dialog „Kiosk-Modus verlassen“. Nach
  der Admin-PIN schließt er sich nur wieder, weil gar keine Sperre aktiv ist.
- **Querformat:** Die App ist für Tablets im Querformat gebaut. Auf dem Handy wird es eng, zum
  Ausprobieren der Abläufe reicht es aber.
- **USB-Export:** Funktioniert mit einem USB-C-Stick oder OTG-Adapter, sofern das Handy USB-OTG
  unterstützt.
- **Entfernen:** Ohne Device Owner lässt sich die App normal deinstallieren. Dabei werden alle
  Testdaten gelöscht.

Alternativ läuft die App im Android-Emulator von Android Studio (Gerät „Pixel Tablet“, Android 16
oder 17).

## Export auf den USB-Stick

Jeden Abend zur Exportzeit (Standard 23:30, nach der Uhr des Tablets) und auf Knopfdruck im
Admin-Bereich legt die App im gewählten USB-Ordner einen neuen Exportordner an, benannt nach Datum
und Uhrzeit des Exports, z. B. `2026-12-16_23-30/`. Darin liegen:

- `kaffee-JJJJ-MM-TT.jsonl`: alle Buchungen eines Tages, eine Zeile pro Buchung; holt der Export
  verpasste Tage nach, liegt je Tag eine Datei mehr im Ordner. Zeilen aus der Datei desselben Tages
  im vorigen Exportordner bleiben erhalten.
- `nutzer-JJJJ-MM-TT_HH-MM.csv` und `einstellungen-JJJJ-MM-TT_HH-MM.json`: Nutzer mit Guthaben
  sowie Produkte und Einstellungen, mit demselben Zeitstempel wie der Ordner.

Frühere Exportordner und lose Dateien älterer Versionen werden nie verändert. Ändern sich Uhrzeit
oder Zeitzone des Tablets, plant die App den nächsten Export neu.

**Wiederherstellen** (Admin > Export) listet alle vollständigen Paare aus den Exportordnern und
lose Paare älterer Versionen mit Datum und Uhrzeit, den neuesten zuerst. Ältere Dateien ohne
Uhrzeit (`nutzer-JJJJ-MM-TT.csv`) werden weiter erkannt.

## Releases

Jeder Merge auf `main` erzeugt automatisch ein neues Release mit der fertigen APK
(`kaffee-kiosk-vX.Y.Z.apk`). Einrichten muss man dafür nichts. Manuell geht es auch über
*Actions > Release > Run workflow*.

Die Versionsnummer kommt aus der Datei `VERSION` (Haupt- und Nebenversion, z. B. `1.0`). Die letzte
Stelle zählt pro Release hoch: 1.0.0, 1.0.1, … Für einen Sprung auf 1.1 oder 2.0 genügt es,
`VERSION` zu ändern.

Alle Releases sind mit demselben festen Schlüssel aus `app/signing/` signiert. Dadurch lässt sich
jede neue Version als Update über die alte installieren, ohne dass Daten verloren gehen.

**Kompromiss:** Der Schlüssel liegt öffentlich im Repository. Wer Zugriff auf das Tablet hat
(USB-Debugging), könnte also eine eigene, gleich signierte App als Update einspielen. Für den
privaten Einsatz im Büro ist das in Ordnung. Den Schlüssel **nicht austauschen**, sonst muss die
App auf dem Tablet neu installiert werden, und dabei gehen alle Daten verloren.

## Entwicklung

```
./gradlew -PwithApp=false :core:test   # Kernlogik ohne Android SDK testen
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
```

Die CI baut und testet jeden Pull Request und prüft alle Abhängigkeiten mit OSV-Scanner auf
bekannte Sicherheitslücken (zusätzlich wöchentlich). Dependabot hält die Versionen aktuell.

## Lizenz

Copyright 2026 Kaffee Kiosk by Andi, Julian und Sabrina. Veröffentlicht unter der
[Apache License 2.0](LICENSE), siehe auch [NOTICE](NOTICE).
