# openVideo Play Store media

Generated brand and store assets for openVideo.

## Google Play assets

| File | Use | Size |
| --- | --- | --- |
| `icon-final.png` | Final folded-film Google Play app icon (24-bit PNG, no alpha) | 512x512 |
| `feature-graphic-v5.png` | Final branded feature graphic with the folded-film logo (24-bit PNG, no alpha) | 1024x500 |
| `feature-graphic-international.png` | Language-neutral international feature graphic and default fallback | 1024x500 |
| `screenshots/phone-de/01-timeline.png` | German phone screenshot: editor timeline | 1080x1920 |
| `screenshots/phone-de/02-curves.png` | German phone screenshot: curves | 1080x1920 |
| `screenshots/phone-de/03-tools.png` | German phone screenshot: tools | 1080x1920 |
| `screenshots/phone-de/04-export.png` | German phone screenshot: named export | 1080x1920 |
| `screenshots/phone-de-v2/01-object-follow.png` | Marketing screenshot: local object follow | 1080x1920 |
| `screenshots/phone-de-v2/02-smooth-curves.png` | Marketing screenshot: smooth curves | 1080x1920 |
| `screenshots/phone-de-v2/03-creator-tools.png` | Marketing screenshot: creator workflow | 1080x1920 |
| `screenshots/phone-de-v2/04-local-export.png` | Marketing screenshot: local export | 1080x1920 |
| `screenshots/phone-en/01-subject-follow.png` | International screenshot: on-device subject follow | 1080x1920 |
| `screenshots/phone-en/02-smooth-curves.png` | International screenshot: smooth zoom and speed curves | 1080x1920 |
| `screenshots/phone-en/03-creator-tools.png` | International screenshot: creator workflow | 1080x1920 |
| `screenshots/phone-en/04-private-export.png` | International screenshot: local private export | 1080x1920 |

## International listings

`listings.json` is the canonical upload-ready text manifest for all 86 Google
Play store locales. Individual review files are stored in `localizations/`.

- Default locale: `en-US`
- Reviewed source locales: `en-US`, `de-DE`
- English regional source copies: 6
- Machine translation drafts requiring native-speaker review: 77
- Manual Romansh draft requiring native-speaker review: 1
- Default media: language-neutral feature graphic and English screenshots
- German media override: German feature graphic and German screenshots

Run `node playstore/validate-listings.mjs` before every upload. Regenerate only
when translation-service rate limits permit: `node playstore/generate-localizations.mjs`.
The official supported-locale source is:
`https://support.google.com/googleplay/android-developer/answer/9844778`.

## Reusable brand media

| File | Use | Size |
| --- | --- | --- |
| `media/app-icon-512-final.png` | Final high-resolution app icon | 512x512 |
| `media/logo-square-1024.png` | Square logo for profiles and press kits | 1024x1024 |
| `media/logo-horizontal-1200x400.png` | Horizontal logo/header | 1200x400 |
| `media/social-preview-1200x630.png` | Social preview / website card | 1200x630 |
| `media/feature-graphic-1024x500-v5.png` | Source copy of the final Play feature graphic | 1024x500 |
| `media/feature-background-v5.png` | Text-free ImageGen background used by the final feature graphic | 1024x500 |
| `media/demo-object-follow.gif` | GitHub / social demo of object follow | 480x854 |
| `media/demo-object-follow-cover.png` | Static cover frame for the demo GIF | 480x854 |
| `media/demo-screenrecord.mp4` | Real Android device screen recording | 720x1600 |
| `media/demo-screenrecord-cover.png` | Static cover frame for the screen recording | 720x1600 |

## Store listing draft

See [../MARKETING.md](../MARKETING.md) for positioning, launch channels and localized copy.

German short description:

```text
Objekte verfolgen, sanft zoomen und Videos lokal bearbeiten – ohne Cloud.
```

Full description:

```text
openVideo ist ein Open-Source Videoeditor für Android. Tippe ein Objekt an, erstelle automatische Follow- und Zoom-Kurven und exportiere ruhige Clips, ohne deine Videos in eine Cloud hochzuladen.

Funktionen:
- Lokales Objekt-Follow für Personen, Fahrzeuge und ausgewählte Objekte
- Sanfte Zoom- und Geschwindigkeitskurven
- Filter, Format- und Zuschnittwerkzeuge
- Trimmen, Einzelbild-Export und benannter Videoexport
- Projektdateien speichern und wieder laden
- Lokale Bearbeitung ohne Konto und ohne Cloud-Upload
- Open-Source unter der Apache-2.0-Lizenz

openVideo wird aktiv weiterentwickelt. Tracking und Exportqualität werden fortlaufend auf echten Android-Geräten verbessert.
```

Release notes (`0.1.0`):

```text
Erste Testversion mit lokalem Objekt-Follow, Zoom- und Geschwindigkeitskurven, Projektdateien sowie Video- und Einzelbildexport.
```

## Screenshot plan

The current German phone set was captured from the real app UI and prepared at the recommended 9:16 resolution.

Recommended order:

1. Video preview after import.
2. Object selected for follow tracking.
3. Timeline showing colored zoom and speed curves.
4. Bottom editing tools with filters, format and export.
5. Export name dialog.
6. Finished export/share state.

## Preview video plan

Recommended length: 20 to 30 seconds.

Current short GIF demo:

```text
media/demo-object-follow.gif
```

Current real device screen recording:

```text
media/demo-screenrecord.mp4
```

Story:

1. Show original clip for 2 seconds.
2. Tap an object to follow.
3. Show progress while follow is calculated.
4. Show timeline curve.
5. Export.
6. Show final before/after result.

## Alt text

- `openVideo-Editor mit importiertem Ski-Video und farbiger Zeitleiste`
- `Ausgewähltes Motiv mit sichtbaren Zoom- und Geschwindigkeitskurven`
- `Werkzeugbereich unter Video-Vorschau und Zeitleiste`
- `Export-Schaltfläche für Videos mit eigenem Dateinamen`
