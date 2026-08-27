# openVideo international Play Store readiness

Generated for package `com.openvideo.app` using the 86 store-listing locales
currently documented by Google Play.

## Ready

- Canonical localized manifest: `listings.json`
- Per-locale review files: `localizations/<locale>.json`
- Final icon: `icon-final.png`
- International feature graphic: `feature-graphic-international.png`
- International English fallback screenshots: `screenshots/phone-en/`
- German feature graphic and screenshot override: `feature-graphic-v5.png` and
  `screenshots/phone-de-v2/`
- Automated validation: `validate-listings.mjs`
- Reproducible localization generator: `generate-localizations.mjs`

## Quality status

- `en-US` and `de-DE`: reviewed source copy
- Six additional English locales: regional source copies
- 77 locales: machine-translated drafts
- Romansh (`rm`): manual draft

All 86 titles, short descriptions, full descriptions, and release notes pass
Google Play's character limits. All referenced images exist at the required
dimensions.

## Before production publication

Machine and manual draft translations should be reviewed by native speakers,
especially the highest-value markets. The Android app interface itself still
contains hard-coded German labels; this report covers the Play Store listing,
not complete in-app localization.
