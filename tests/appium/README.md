# openVideo Appium Smoke Tests

Minimaler End-to-End-Test auf einem realen Gerät oder Emulator.

## Voraussetzungen

- Node.js (getestet mit 20.x)
- Appium 2.x (`npm install -g appium`)
- UiAutomator2-Treiber (`appium driver install uiautomator2`)
- Ein verbundenes Gerät / Emulator mit aktiviertem USB-Debugging
- Die Debug-APK muss installiert sein: `gradlew :app:installDebug`

## Ausführen

```powershell
# 1. Appium-Server in einem separaten Terminal starten
appium

# 2. Im tests/appium-Ordner
npm install
npm run smoke
```

## Was der Test prüft

1. App startet mit dem korrekten Package
2. Editor-Hinweistext „Tippe ein Objekt an…" ist sichtbar
3. Ein Tap in die Vorschaufläche öffnet das Kontextmenü
4. Erfolgs-Screenshot wird als `smoke-screenshot.png` gespeichert
