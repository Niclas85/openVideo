# openVideo

Open-source Android and iPhone video editor for local, mobile-first edits: object follow, smooth zoom, speed curves, filters, trim, frame export, optimize and stabilize.

openVideo is built for quick phone editing without cloud upload or account friction. Pick a video, tap the thing you care about, and build an edit where the subject stays in frame.

![openVideo social preview](playstore/media/social-preview-1200x630.png)

![openVideo object follow demo](playstore/media/demo-object-follow.gif)

Real device screen recording: [demo-screenrecord.mp4](playstore/media/demo-screenrecord.mp4)

## Why openVideo

- **Object follow:** tap a person, car or object and generate follow/zoom keyframes.
- **Smooth zoom:** create zoom points and smooth the curve so motion does not jump.
- **Speed curves:** add speed points over time and smooth the transition.
- **Filters and format:** apply color looks, crop/format changes and intensity controls.
- **Trim and export:** cut a section, name the export and render the final video.
- **Frame export:** save a single frame from the current timeline position.
- **Optimize and stabilize:** run heavier processing steps with progress feedback.
- **Local by design:** the app currently has no Internet permission in the Android manifest.
- **Save, load and recovery:** saved projects can be selected in the editor, and the
  last complete edit is restored after an app restart.
- **Deterministic formats:** non-original aspect ratios are exported at even,
  canvas-bounded pixel dimensions suitable for common video encoders.
- **Gallery export:** finished videos and frames are stored in `Movies/openVideo` or
  `Pictures/openVideo` on Android 10 and newer.
- **Open source:** Apache 2.0 license, Kotlin and Jetpack Compose.

## Who it is for

- Creators making Shorts, Reels, TikToks or travel clips on Android.
- People who want object tracking and automatic zoom without manual keyframe work.
- Privacy-conscious users who prefer local editing and transparent source code.
- Developers who want to explore mobile video editing with Media3 and MediaPipe.

## Privacy

Video processing and object detection are designed to run on the device. The current app manifest does not request Internet access, and the project does not include analytics, advertising or cloud upload SDKs.

See [PRIVACY.md](PRIVACY.md) for the detailed privacy note.

## Current status

openVideo is in active development. Core editing features are available, but tracking quality, export behavior and device compatibility are still being improved and tested on real Android devices.

## Tech stack

| Area | Technology |
| --- | --- |
| Android | Kotlin 2.1, Jetpack Compose, Media3, MediaPipe |
| iPhone | Swift, SwiftUI, AVFoundation, Vision, Core Image |
| Build | Gradle 8.10 and Xcode 26/XcodeGen |
| Android min / target SDK | 27 / 36 |
| iOS deployment target | 17.0 |
| License | Apache 2.0 |

## Project structure

```text
openVideo/
├── app/                App entry point and Compose host
├── core/
│   ├── model/          Project, track, clip, effect and keyframe data
│   └── engine/         Playback, export, effects and tracking wrappers
├── feature/
│   └── editor/         Android editor screen, ViewModel and editing UI
└── ios/                Native SwiftUI iPhone/iPad app and Xcode project
```

Edits are stored non-destructively in the `Project` model. Preview and export are rendered from the same editing data.

## Build locally

Requirements:

- JDK 17 or newer
- Android SDK 35
- Android Studio or the included Gradle wrapper

Build a debug APK:

```powershell
.\gradlew assembleDebug
```

Install on a connected device:

```powershell
.\gradlew :app:installDebug
```

Run tests:

```powershell
.\gradlew test
.\gradlew lint
```

On macOS and Linux, use `./gradlew` instead of `.\gradlew`.

Build the native iPhone app on macOS:

```bash
cd ios
xcodegen generate --spec project.yml
xcodebuild -project OpenVideoIOS.xcodeproj \
  -scheme OpenVideoIOS \
  -sdk iphonesimulator \
  -destination 'platform=iOS Simulator,name=iPhone 15 Pro Max' \
  build
```

See [`ios/README.md`](ios/README.md) for simulator tests, architecture, privacy and platform-equivalence notes.

## Open-source marketing checklist

See [MARKETING.md](MARKETING.md) for the full positioning, channel and launch plan.

Recommended GitHub topics:

`android`, `kotlin`, `jetpack-compose`, `video-editor`, `mediapipe`, `object-tracking`, `video-processing`, `privacy`, `offline`, `open-source`

Recommended first screenshots:

1. Import and video preview.
2. Object selection and follow calculation.
3. Timeline with colored zoom and speed curves.
4. Filters, format and export dialog.

Recommended demo video:

1. Show the original clip.
2. Tap an object.
3. Show the generated follow/zoom curve.
4. Export the result.
5. Show before/after side by side.

## Roadmap

- Improve object follow robustness on mobile devices.
- Add more reliable stabilization and optimization presets.
- Add polished demo assets for Play Store, GitHub and social previews.
- Prepare F-Droid / IzzyOnDroid metadata.
- Add more localized store listings and documentation.

## Contributing

Contributions are welcome. Start with [CONTRIBUTING.md](CONTRIBUTING.md), especially if you want to improve tracking, export quality, UI polish or device compatibility.

## Security

Please report security issues through the process in [SECURITY.md](SECURITY.md).

## License

Apache License 2.0. See [LICENSE](LICENSE).
