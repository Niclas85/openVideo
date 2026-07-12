# Contributing

Thanks for helping improve openVideo.

The project is still moving quickly, so focused contributions are the most useful.

## Good first contribution areas

- Improve object tracking quality on real phone videos.
- Add or improve instrumented tests for follow, zoom, speed, filters and export.
- Polish the mobile editor UI.
- Improve Play Store screenshots, demo video material and documentation.
- Test device compatibility and report exact Android version, device model and sample behavior.

## Build

```powershell
.\gradlew assembleDebug
```

## Test

```powershell
.\gradlew test
.\gradlew lint
```

For device behavior, install and test on a connected Android device:

```powershell
.\gradlew :app:installDebug
```

## Pull request checklist

- Keep changes focused.
- Explain the user-facing change.
- Mention which device or emulator was used for testing.
- Add tests when changing tracking, export, effects or timeline behavior.
- Do not add network, analytics, advertising or cloud dependencies without an explicit privacy discussion.

## Coding style

- Follow the existing Kotlin and Compose style.
- Prefer small, readable functions over broad rewrites.
- Keep UI labels simple and mobile-friendly.
- Avoid unrelated refactors in feature pull requests.
