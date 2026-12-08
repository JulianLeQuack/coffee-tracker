# Einrichtung des Kaffee-Kiosk-Tablets

Der Kiosk-Modus nutzt den Android-Lock-Task-Modus. Dafuer muss die App **Device Owner**
sein. Ohne Device Owner laeuft die App ganz normal (ohne Sperre), z. B. zum Entwickeln.

## 1. Tablet vorbereiten

1. Tablet auf Werkseinstellungen zuruecksetzen.
2. Im Einrichtungsassistenten **kein Google-Konto** hinzufuegen (Konto ueberspringen).
   Device Owner kann nur gesetzt werden, solange keine Konten eingerichtet sind.
3. Entwickleroptionen aktivieren (Einstellungen > Ueber das Tablet > Build-Nummer 7x tippen)
   und **USB-Debugging** einschalten.
4. Tablet per USB mit dem Rechner verbinden und das Debugging am Tablet erlauben.

## 2. App installieren und Device Owner setzen

```
adb install -r app-release.apk
adb shell dpm set-device-owner coffee.tracker/.kiosk.CoffeeDeviceAdminReceiver
```

Komponentenformat: `<Paket>/<Klasse>`; `.kiosk.CoffeeDeviceAdminReceiver` wird relativ zum
Paket `coffee.tracker` aufgeloest (voll: `coffee.tracker/coffee.tracker.kiosk.CoffeeDeviceAdminReceiver`).
Erfolg: `Success: Device owner set to package ...`.

Danach App einmal starten: Beim ersten Start Admin-PIN festlegen. Die App sperrt sich
(Lock Task), ohne Home-, Uebersicht- und Benachrichtigungsleiste, und ist als Standard-Home-App
gesetzt, startet also nach einem Neustart automatisch wieder.

## 3. Kiosk-Modus verlassen

**Lautstaerke hoch + runter gleichzeitig 3 Sekunden halten**, dann die 6-stellige Admin-PIN
eingeben. Die App laeuft danach normal weiter (Home-Taste usw. funktionieren). Beim naechsten
Start der App (Prozess neu) sperrt sie sich wieder.

## 4. Device Owner entfernen (z. B. zum Deinstallieren)

Ein Device Owner kann nicht normal deinstalliert werden.

- Aus der App: `KioskController.releaseDeviceOwner()` ruft `clearDeviceOwnerApp` auf
  (verlaesst Kiosk, entfernt Device-Owner-Rechte). Dies sollte der Admin-Bereich ueber
  einen Button ausloesen.
- `adb shell dpm remove-active-admin coffee.tracker/.kiosk.CoffeeDeviceAdminReceiver`
  funktioniert bei Release-Builds **nicht**: Es verlangt `android:testOnly="true"` im Manifest.
- Sonst bleibt nur Zuruecksetzen auf Werkseinstellungen.

## 5. Hinweise

- Auf dem echten Geraet pruefen: USB-OTG mit USB-Stick (Export/Wiederherstellung per
  Ordnerauswahl) funktioniert im Kiosk-Modus.
- App hat bewusst keine INTERNET-Berechtigung.
- Bildschirm bleibt an (FLAG_KEEP_SCREEN_ON); Ausrichtung: Querformat.
