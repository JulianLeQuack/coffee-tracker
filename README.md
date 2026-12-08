# Kaffee-Kiosk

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

Beim ersten Start legt die App eine 6-stellige Admin-PIN fest und die sechs Standard-Kaffees an.
Danach im Admin-Modus (Schloss-Symbol auf dem PIN-Bildschirm) Preise, PayPal.me-Link, Nutzer und
den USB-Exportordner einrichten.

Für den gesperrten Kiosk-Betrieb auf dem Tablet folgt danach die Anleitung in
[docs/SETUP.md](docs/SETUP.md).

## Auf einem Android-Handy testen

Das geht, solange das Handy **Android 13 oder neuer** hat. Einfach die APK wie oben installieren.
Dabei gilt:

- **Ohne Kiosk-Sperre:** Der Kiosk-Modus greift nur, wenn die App als Device Owner eingerichtet
  ist, und das verlangt ein frisch zurückgesetztes Gerät. Auf dem privaten Handy also **keinen**
  Device Owner setzen. Die App läuft dann ganz normal, Home- und Zurück-Taste funktionieren, und
  die Lauter+Leiser-Kombination ist ohne Funktion.
- **Querformat:** Die App ist für Tablets im Querformat gebaut. Auf dem Handy wird es eng, zum
  Ausprobieren der Abläufe reicht es aber.
- **USB-Export:** Funktioniert mit einem USB-C-Stick oder OTG-Adapter, sofern das Handy USB-OTG
  unterstützt.
- **Entfernen:** Ohne Device Owner lässt sich die App normal deinstallieren. Dabei werden alle
  Testdaten gelöscht.

Alternativ läuft die App im Android-Emulator von Android Studio (Gerät „Pixel Tablet“, Android 16
oder 17).

## Releases und Signaturschlüssel

Android installiert ein Update nur, wenn es mit demselben Schlüssel signiert ist wie die
installierte App. Sonst muss die alte App erst deinstalliert werden, und dabei gehen alle Daten
verloren. Deshalb signiert der Workflow **Release** jede Release-APK mit einem festen Schlüssel.

**Einmalig einrichten:** Unter *Settings > Secrets and variables > Actions* diese vier
Repository-Secrets anlegen:

| Secret | Inhalt |
| --- | --- |
| `KIOSK_KEYSTORE_BASE64` | Keystore-Datei (`.jks`) als Base64 |
| `KIOSK_KEYSTORE_PASSWORD` | Passwort des Keystores |
| `KIOSK_KEY_ALIAS` | Alias des Schlüssels |
| `KIOSK_KEY_PASSWORD` | Passwort des Schlüssels |

Einen eigenen Keystore erzeugt man mit `keytool` (gehört zum JDK):

```
keytool -genkeypair -keystore kaffee-kiosk-release.jks -storetype PKCS12 \
  -alias kaffee-kiosk -keyalg RSA -keysize 4096 -validity 10000 -dname "CN=Kaffee-Kiosk"
base64 -w 0 kaffee-kiosk-release.jks   # Ausgabe als KIOSK_KEYSTORE_BASE64 eintragen
```

Bei PKCS12 sind Keystore- und Schlüsselpasswort gleich. **Keystore und Passwort sicher
aufbewahren:** Ohne sie lassen sich keine Updates mehr für die installierte App bauen.

**Release erstellen:** *Actions > Release > Run workflow* und eine Version wie `0.2.0` eingeben,
oder einen Tag `v0.2.0` pushen. Der Workflow baut die signierte APK, prüft die Signatur und
legt das Release mit der APK an.

## Entwicklung

```
./gradlew -PwithApp=false :core:test   # Kernlogik ohne Android SDK testen
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
```

Die CI baut und testet jeden Pull Request und prüft alle Abhängigkeiten mit OSV-Scanner auf
bekannte Sicherheitslücken (zusätzlich wöchentlich). Dependabot hält die Versionen aktuell.
