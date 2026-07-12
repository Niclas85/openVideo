# Privacy

openVideo is designed as a local Android video editor.

## Current behavior

- The app currently does not request the Android `INTERNET` permission.
- The source code does not include analytics, advertising, crash reporting or cloud upload SDKs.
- Imported videos are processed on the device.
- Object detection uses MediaPipe Tasks Vision locally on the device.
- Exported videos and frames are saved locally and can be shared only when the user chooses to share them.

## Media access

openVideo needs access to selected videos, images or audio so the editor can import media and export results. The app should only use media that the user selects or that is needed for the current editing workflow.

## No account requirement

The app does not require a user account for editing.

## Future changes

If future versions add optional network features, telemetry or cloud processing, those changes should be documented here before release and should be opt-in whenever possible.

## Contact

Please open a GitHub issue for privacy questions that are not security-sensitive. For security-sensitive reports, use the process in [SECURITY.md](SECURITY.md).
