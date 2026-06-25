# openVideo

Open-Source Android-Videoeditor mit **Tap-to-Edit**-UX: Funktionen wie Zoom, Object-Following, Filter, Geschwindigkeit oder Tonspur entfernen werden nicht über Keyframe-Panels, sondern durch direktes Antippen des betroffenen Bildbereichs ausgelöst.

## Stack

| Bereich | Technologie |
|---|---|
| Sprache | Kotlin 2.1 |
| UI | Jetpack Compose (Material 3) + Compose Navigation |
| Build | Gradle 8.10 (Kotlin DSL, Version Catalog) |
| Video | AndroidX Media3 (ExoPlayer, Transformer, Effect) |
| ML / Tracking | MediaPipe Tasks Vision |
| Min/Target SDK | 27 / 35 |
| Lizenz | Apache 2.0 |

## Modul-Struktur

```
openVideo/
├── app/                Entry Point (Compose Host)
├── core/
│   ├── model/          Daten: Project, Track, Clip, Effect, Keyframe (reines Kotlin)
│   └── engine/         Media3-Wrapper: PlaybackController, Exporter, EditorEngine
└── feature/
    └── editor/         Editor-Screen, ViewModel, Tap-to-Edit UI
```

Bearbeitungen sind **non-destruktiv** als Daten im `Project`-Graph gespeichert. Vorschau und Export rendern aus demselben Modell.

## Voraussetzungen

- JDK 17 oder neuer (getestet mit OpenJDK 21)
- Android SDK 35 (`ANDROID_HOME` gesetzt)
- Android Studio Hedgehog+ (empfohlen) **oder** ein installiertes Gradle 8.10

## Erstes Build

```powershell
.\gradlew assembleDebug
```

Beim ersten Lauf lädt der Wrapper Gradle 8.10 automatisch. APK liegt danach in `app/build/outputs/apk/debug/`.

In Android Studio: `File → Open` und den Projekt-Ordner auswählen — die `settings.gradle.kts` wird automatisch erkannt.

## Wichtige Gradle-Kommandos

| Kommando | Zweck |
|---|---|
| `./gradlew tasks` | Alle verfügbaren Tasks anzeigen |
| `./gradlew assembleDebug` | Debug-APK bauen |
| `./gradlew :app:installDebug` | Auf verbundenes Gerät installieren |
| `./gradlew test` | Unit-Tests (alle Module) |
| `./gradlew lint` | Android Lint |

## Roadmap

- **Phase 1 (MVP):** Import, Trim/Split, Export, Tonspur entfernen
- **Phase 2 (Tap-to-Edit-Kern):** Zoom-per-Tap, Filter, Speed
- **Phase 3 (Intelligenz):** Object-Tracking via MediaPipe, Auto-Crop-Follow
- **Phase 4 (Politur):** Text/Sticker, Übergänge, Audio-Mixing, Projekt-Persistenz

## Lizenz

Apache License 2.0 — siehe [`LICENSE`](LICENSE).
