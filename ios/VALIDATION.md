# iOS validation scope — 18 October 2026

The final development candidate was0.1.2(13). The App Store candidate1.0(14) retains its editor logic; version metadata and attribution are changed for distribution.

- Build12:14 targeted physical native renderer/export/storage tests, plus the export-name collision boundary, passed.
- Build13:5 affected native playback/project tests passed, including corrupt-record recovery and8 rapid saved-project switches remaining paused.
- Normal frozen Release13: filter/manual/reset,5preset and playback/frame/original/background UI cases passed. Only a playback case blocked before launch by a device connection failure was retried.
- All16 filter and5preset frame pairs were visually compared with actual Android captures. RGB mean absolute error in the fixed image region is0.36–1.19/255, previously0.77–6.65. Native controls and borders are excluded; pixel identity is not claimed.
- Prior builds retain their original identities: native31 and UI18 functional scenarios, Photos permission/import/export byte checks, real headphone-disconnect pause and timer/background interruption were checked historically. They were not repeated without a related change.
- Android paused/end-frame renewal,6continuous manual drags and pixel-identical reset were validated on the final Android candidate; unrelated successful tests were not repeated.

## Remaining boundaries

The complete inventory-wide1:1/release gate remains open. Real-camera HDR color fidelity, real incoming-call interruption, full paired analysis/follow/stabilization motion-path review, and remaining inventory-wide edge-state/accessibility gates are not established by this targeted run. Synthetic HEVC/HLG/VFR tests are not substitutes for real-camera HDR fidelity.

Raw device logs, project copies, screenshots and signed packages are retained locally outside Git. Test data is isolated from personal projects. No store-publication status is implied by this report.
