# Google-Play-Angaben für openVideo

Diese Antworten basieren auf dem Manifest und dem Quellcode von `com.openvideo.app`
in Version `0.1.0` (`versionCode 1`). Sie müssen bei jeder Änderung an Berechtigungen,
SDKs, Netzwerkfunktionen oder Monetarisierung erneut geprüft werden.

## App-Inhalte

- Datenschutzerklärung: `https://github.com/Niclas85/openVideo/blob/codex/app-improvements/PRIVACY.md`
- Anmeldedaten / App-Zugriff: **Nein**, kein Bereich ist zugangsbeschränkt.
- Werbung: **Nein**, die App enthält keine Werbung.
- Behörden-App: **Nein**.
- Finanzfunktionen: **Meine App bietet keine Finanzfunktionen**.
- Gesundheitsfunktionen: **Meine App hat keine Gesundheitsfunktionen**.
- Datensicherheit: **Nein**, es werden keine erforderlichen Nutzerdaten erhoben oder geteilt.
- Zielgruppe: **13–15, 16–17 und 18+**; die App ist nicht speziell für Kinder gestaltet.
- News-App: **Nein**.
- IARC-Kategorie: **Alle anderen App-Typen**.
- Inhaltseinstufung: Videoeditor/Tool ohne integrierte Gewalt-, Sexual-, Glücksspiel-,
  Kommunikations- oder Kauf-Inhalte. Lokal ausgewählte Medien werden nicht von der
  App veröffentlicht oder an einen Dienst übertragen.

## Store-Einstellungen

- App-Typ: **App**.
- Kategorie: **Videoplayer & Editors** / **Video Players & Editors**.
- Empfohlene Tags: **Video Editing**, **Video**, **Tools** (nur verfügbare, passende Tags auswählen).
- Website: `https://github.com/Niclas85/openVideo`
- Externes Marketing: aktiviert lassen.
- Support-E-Mail: `info@haenggi.vip` (vom Inhaber für den öffentlichen Store-Eintrag bestätigt).

## Geschlossener Test

- Track: geschlossener Test, neuer Release auf Basis des signierten AAB
  `playstore/release/openvideo-0.1.0-1.aab`.
- Testerzugang: E-Mail-Liste oder Google Group mit mindestens 12 tatsächlich teilnehmenden
  Testern. Der 14-Tage-Zeitraum beginnt erst, wenn mindestens 12 Tester dauerhaft angemeldet sind.
- Feedback-Kanal: Support-E-Mail oder GitHub-Issues.
- Versionshinweise: siehe `listing-de-DE.txt` und `listing-en-US.txt`.

## Technische Begründung der Datenschutzangaben

- Das Manifest enthält keine `INTERNET`-Berechtigung.
- Es sind keine Werbe-, Analyse-, Crash-Reporting- oder Cloud-Upload-SDKs eingebunden.
- Importierte Medien, Objekterkennung und Export bleiben auf dem Gerät.
- Die App benötigt kein Nutzerkonto und bietet keine In-App-Käufe.
