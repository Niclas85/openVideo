# openVideo for iPhone and iPad

App Store candidate: **1.0 (14)**. Native editor behavior is unchanged from the physically tested 0.1.2 (13); this candidate updates release versioning and bundled attribution. Distribution processing and App Review remain separate gates.

The `ios` folder contains a native SwiftUI port of the Android reference application. It targets iOS 17 or newer and uses only Apple frameworks:

- AVFoundation for playback, trimming, speed remapping, frame extraction and local export;
- Core Image for zoom/crop and the matching filter profiles;
- Vision for human/salient-object discovery and object tracking;
- SwiftUI and PhotosUI for the editor and native video picker.

No account, analytics SDK, ad SDK or network permission is used. Imported videos are copied into the app sandbox so saved projects and relaunch recovery do not depend on an expiring picker URL.

## Open and build

`OpenVideoIOS.xcodeproj` is checked in for convenience and can be regenerated from the readable XcodeGen specification:

```bash
cd ios
xcodegen generate --spec project.yml
open OpenVideoIOS.xcodeproj
```

Choose the `OpenVideoIOS` scheme and an iPhone simulator or a signing-enabled physical iPhone. The app bundle identifier is `com.openvideo.ios`.

Command-line build and tests:

```bash
xcodebuild build \
  -project OpenVideoIOS.xcodeproj \
  -scheme OpenVideoIOS \
  -destination 'platform=iOS Simulator,name=iPhone SE (3rd generation)'

xcodebuild test \
  -project OpenVideoIOS.xcodeproj \
  -scheme OpenVideoIOS \
  -destination 'platform=iOS Simulator,name=iPhone SE (3rd generation)'
```

## Native platform equivalents

The Android Photo Picker maps to PhotosUI. Android FileProvider/chooser export maps to a sandbox export URL and the iOS activity sheet. Object discovery uses Apple Vision instead of the Android MediaPipe model, while selection, follow-path generation, smoothing and subject-centering remain the same user contract.

See [VALIDATION.md](VALIDATION.md) for the validation scope and remaining release boundaries. Raw device evidence stays local and is not published.

## Current port corrections (2026-10-14)

Trim markers now clamp to the Android half-second minimum (or the full duration of a shorter video), instead of rejecting the marker. Playback evaluates speed keyframes at the current source time. Export samples changing speed curves every 1/30 second instead of replacing a whole ramp with its midpoint speed. Videos without audio no longer create an empty composition audio track. Failed or cancelled video exports remove their incomplete output, and report 100% only after successful completion.

The unit suite includes a real AVFoundation export check for trimmed duration, speed, square dimensions and removed audio, plus trim/undo regression coverage. See [VALIDATION.md](VALIDATION.md) for current results and outstanding checks.

For installation on a physical iPhone, open the Xcode project, select the `OpenVideoIOS` target, choose your Apple development team under Signing & Capabilities, and select the connected iPhone. Simulator builds do not require an Apple developer account. The current physical checks cover the core editor and export fixtures. Full Android/iOS parity and release validation remain open.

## Model and storage checks without a simulator

From the repository root on macOS:

```bash
xcrun swiftc -module-cache-path /private/tmp/openvideo-model-module-cache \
  ios/OpenVideoIOS/Models/EditorModels.swift \
  ios/OpenVideoIOS/Engine/ProjectStorage.swift \
  ios/OpenVideoIOS/Engine/MediaAnalysisRules.swift \
  tests/ios-model-smoke.swift -o /private/tmp/openvideo-model-smoke
/private/tmp/openvideo-model-smoke
```

This checks every persisted edit field, reopen recovery, Unicode, imported bytes, keyframe interpolation, output dimensions, export-name collisions, malformed JSON and missing media using the production sources and disposable temporary files. It does not exercise iPhone playback, rendering, Photos or touch controls.
