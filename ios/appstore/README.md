# App Store release 1.0 (14)

App: openVideo — `com.openvideo.ios` — Apple ID `6810092391`.

The German listing text is maintained in `de-DE.json`. Review contact details
are entered only in App Store Connect and are deliberately excluded here.

## Verified on 18 October 2026

- Release archive uploaded successfully and Apple processing completed.
- Build 14 attached to the version 1.0 draft; the bundled app icon was visually
  checked in App Store Connect.
- German description, promotional text, keywords, links and review instructions
  saved and verified after revisiting the version page.
- Category: Photo & Video. Subtitle: Dein lokaler Videoeditor.
- Age questionnaire: 9+ globally, with Apple's regional variations. The bundled
  Sintel excerpt contains infrequent fantasy violence and weapons.
- Third-party content rights declared; Sintel attribution is included in the
  app notices and listing.
- Privacy policy linked to the public iOS-aware policy on this branch. The
  “Data Not Collected” privacy label is published.
- Two actual iPhone 17 screenshots (1206 × 2622) uploaded and processed.
  The focused screenshot flow passed on the Release-configured simulator.
- Two actual 13-inch iPad screenshots (2064 × 2752) captured and visually
  reviewed after the focused screenshot/interaction flow passed, then uploaded
  and verified as processed in App Store Connect.
- Free pricing configured for all 175 countries/regions, including future
  territories. Apple Silicon Mac and Apple Vision Pro availability disabled,
  as explicitly requested by the owner.

## Submission

The owner explicitly confirmed submission with the documented validation limits.
Version **1.0 (14)** was submitted on **18 October 2026 at 22:27 Europe/Zurich**.
App Store Connect confirms **Waiting for Review**.
Submission ID: `9a16b414-b321-4e23-a17a-66397fb63d54`.

The app is not yet publicly available. After Apple approval it is configured to
release automatically, free in all 175 countries/regions, for iPhone and iPad.
The broader validation limits remain recorded in `../VALIDATION.md`; submission
does not establish completion of those checks.

The first new iPad screenshot/interaction run failed while trying to pause the
short demo. The test repeatedly queried geometry before tapping; these queries
took long enough for playback to reach its end. The playback helper now uses a
direct accessibility tap after revealing the control, then waits for the desired
state. This changes test code only; the shipping editor is unchanged. This
failure was followed by a successful focused iPad screenshot flow covering the
same pause operation, a preset change and text entry. This is a scoped pass,
not a complete iPad regression. An intervening launch failed for lack of disk
space before test execution; it is not counted as a functional app failure.

## Screenshot attribution

Screenshots show the app using a modified excerpt from Sintel:
© Blender Foundation | durian.blender.org,
[CC BY 3.0](https://creativecommons.org/licenses/by/3.0/).
The video was shortened and re-encoded; in-app editing effects and text may be
visible. The screenshot files are unretouched captures of the shipping editor.
