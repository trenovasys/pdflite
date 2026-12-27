# TrenDoc (repo: pdflite)

**Offline Android PDF toolkit: view, merge, split, compress, convert, fill forms and add text. No watermarks, no subscriptions.**

## Why this exists

Most free PDF apps on the Play Store bury basic features behind ads, fake trials, and paywalled exports. Research into competitor reviews turned up the same complaints again and again: forced interstitial ads before opening a single document, watermarks on "free" exports, and subscription flows that demand payment info upfront.

TrenDoc is a small, honest alternative: focused PDF tools that run on the device, with every tool free to use.

## Features (v1)

- View PDFs, including from another app's "Open with" menu
- Merge PDFs
- Split / extract pages
- Compress PDF
- Image(s) → PDF, including camera capture, rotate and caption
- PDF → Image(s), as separate files or one ZIP
- Smart Capture: photograph or import pages and PDFs, read their text on the device, edit and search it, and save an
  exact or a typed PDF copy
- Fill PDF forms
- Add text to any page, including scanned forms
- Files and Recents tabs, appearance settings, first-launch introduction

## Positioning

- **Offline-first:** documents are processed on the device and never uploaded. The network is used only for ads, consent and Google Play purchases. The text recognition library also sends usage metrics to Google
- **No watermark** on any output
- **No account or sign-up**
- **One banner ad, shown on every screen** except the introduction. No interstitials
- **Optional time off from ads:** watch a rewarded video for 2 hours, or buy 1 day (24 hours). Not a subscription
- **Optional donations** that unlock nothing

## Tech Stack

| Layer | Choice |
|---|---|
| Language | Kotlin |
| UI | Jetpack Compose (Material 3) |
| Architecture | MVVM — `ViewModel` + `StateFlow`/`Flow` |
| Navigation | Compose Navigation (`androidx.navigation.compose`), single-activity |
| Async | Kotlin Coroutines |
| Build config | Gradle Kotlin DSL + version catalog (`libs.versions.toml`) |
| PDF rendering (previews/thumbnails) | Android `PdfRenderer` (built-in) |
| PDF manipulation (merge/split/compress/create) | [PdfBox-Android](https://github.com/TomRoush/PdfBox-Android) (Apache 2.0) |
| File access | Storage Access Framework (SAF), via a shared `SafFileUtils` wrapper |
| Image handling | Android `BitmapFactory`/`Bitmap` (built-in) |
| Ads | Google AdMob (one banner, plus an optional rewarded video), with UMP consent |
| Payments | Google Play Billing (consumable purchases: 1-day ad removal and donations) |
| Text recognition | ML Kit, bundled in the app so that it works offline |
| Background work | WorkManager, for reading captured pages |
| Testing | JUnit unit tests for the pure logic (`./gradlew testDebugUnitTest`). No Compose UI tests yet. |
| Min SDK | API 24 (Android 7.0) — raised from 21 by the 16 KB-compliant AdMob SDK line |
| IDE | Android Studio (Quail 4 / 2026.1.4 or later stable) |

Full architecture rationale is in [`docs/TECH_STACK.md`](docs/TECH_STACK.md).

## Building

- Debug: `./gradlew assembleDebug` (uses Google's test ad IDs)
- Tests and lint: `./gradlew testDebugUnitTest lint`
- Release: copy `admob.properties.example` to `admob.properties` and `keystore.properties.example` to
  `keystore.properties`, fill in real values, then run `./gradlew bundleRelease`. A release build
  fails on test ad IDs.

Targets API 36; minimum is API 24 (Android 7.0).

## Project Status

Version 1.0.0. The v1 features are built; the app is not yet published.

Still to do before publishing:

- Host the privacy policy at the URL the app links to
- Create the real AdMob units and the GDPR consent message
- Set up release signing
- Set up the Play Console listing, content rating, Data Safety form and the four in-app products
  (`remove_ads`, `donate_small`, `donate_medium`, `donate_large`)
- Test on a low-memory device, with TalkBack, and with Play's pre-launch report

Details: [`docs/PLAY_RELEASE_FIX_PROMPT.md`](docs/PLAY_RELEASE_FIX_PROMPT.md) and
[`store-listing/`](store-listing/README.md). Requirements are in
[`docs/REQUIREMENTS.md`](docs/REQUIREMENTS.md).

### Not built yet

- Smart file naming and a sensitive detail finder (see [`docs/SMART_CAPTURE_PLAN.md`](docs/SMART_CAPTURE_PLAN.md))
- Proposals in [`docs/ON_DEVICE_AI_AND_TIER1_SPEC.md`](docs/ON_DEVICE_AI_AND_TIER1_SPEC.md), such as
  encryption, signatures and redaction

## License

Apache License 2.0 — see [LICENSE](LICENSE)
