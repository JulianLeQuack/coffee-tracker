# Einrichtung des Kaffee-Kiosk-Tablets

Der Kiosk-Modus nutzt den Android-Lock-Task-Modus. Dafür muss die App **Device Owner**
sein. Ohne Device Owner läuft die App ganz normal (ohne Sperre), z. B. zum Entwickeln.

## 1. Tablet vorbereiten

1. Tablet auf Werkseinstellungen zurücksetzen.
2. Im Einrichtungsassistenten **kein Google-Konto** hinzufügen (Konto überspringen).
   Device Owner kann nur gesetzt werden, solange keine Konten eingerichtet sind.
3. Entwickleroptionen aktivieren (Einstellungen > Über das Tablet > Build-Nummer 7x tippen)
   und **USB-Debugging** einschalten.
4. Tablet per USB mit dem Rechner verbinden und das Debugging am Tablet erlauben.

## 2. App installieren und Device Owner setzen

```
adb install -r kaffee-kiosk-vX.Y.Z.apk   # aus den GitHub-Releases
adb shell dpm set-device-owner coffee.tracker/.kiosk.CoffeeDeviceAdminReceiver
```

Komponentenformat: `<Paket>/<Klasse>`; `.kiosk.CoffeeDeviceAdminReceiver` wird relativ zum
Paket `coffee.tracker` aufgelöst (voll: `coffee.tracker/coffee.tracker.kiosk.CoffeeDeviceAdminReceiver`).
Erfolg: `Success: Device owner set to package ...`.

Danach App einmal starten: Beim ersten Start Admin-PIN festlegen. Die App sperrt sich
(Lock Task), ohne Home-, Übersicht- und Benachrichtigungsleiste, und ist als Standard-Home-App
gesetzt, startet also nach einem Neustart automatisch wieder.

## 3. Kiosk-Modus verlassen

**Lautstärke hoch + runter gleichzeitig 3 Sekunden halten**, dann die 6-stellige Admin-PIN
eingeben. Die App läuft danach normal weiter (Home-Taste usw. funktionieren). Beim nächsten
Start der App (Prozess neu) sperrt sie sich wieder.

## 4. Device Owner entfernen (z. B. zum Deinstallieren)

Ein Device Owner kann nicht normal deinstalliert werden.

- Aus der App: Admin-Modus > **Gerät** > **Device Owner entfernen**. Das beendet den Kiosk und
  entfernt die Device-Owner-Rechte, danach lässt sich die App normal deinstallieren.
- `adb shell dpm remove-active-admin coffee.tracker/.kiosk.CoffeeDeviceAdminReceiver`
  funktioniert **nicht**: Es verlangt `android:testOnly="true"` im Manifest.
- Sonst bleibt nur Zurücksetzen auf Werkseinstellungen.

## 5. Hinweise

- Auf dem echten Gerät prüfen: USB-OTG mit USB-Stick. Für die Ordnerauswahl im Admin-Modus
  verlässt die App kurz den Lock-Task-Modus und sperrt sich danach wieder.
- App hat bewusst keine INTERNET-Berechtigung.
- Bildschirm bleibt an (FLAG_KEEP_SCREEN_ON); Ausrichtung: Querformat.
