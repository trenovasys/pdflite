# TrenDoc Smart Capture: assessment and integration plan

Status: approved. All eight steps of section 6 are built, plus PDF export of captures as an exact or a typed copy. Test results and gaps are in [SMART_CAPTURE_REPORT.md](SMART_CAPTURE_REPORT.md).

## 1. Existing application

| Area | Today |
|---|---|
| Language and UI | Kotlin 2.3.21, Jetpack Compose, MVVM, Navigation Compose |
| Android | minSdk 24, target and compile SDK 36 |
| PDF | PdfBox-Android 2.0.27.0 (read and write), `PdfRenderer` (display) |
| Storage | User-chosen locations through the Storage Access Framework; DataStore for recents and settings; no database |
| Other | AdMob with UMP consent, Play Billing |

Features to preserve: View PDF, Merge, Split and Extract, Compress, Image to PDF, PDF to Image, Fill Forms, Add Text, Scan Document, Files, Recents, Appearance settings, ad-free rewards and donations.

Baseline: debug APK 30.9 MB. A release APK or AAB has not been measured because the release build requires real AdMob IDs. Performance has no recorded baseline yet.

## 2. Reuse

| Existing piece | Use in Smart Capture |
|---|---|
| `ScanScreen`, `ScanViewModel` | Multi-page session, camera capture, page count |
| `PhotoPages`, `CropEditor`, `CropGeometry`, `Brightness` | Orientation, perspective correction, manual corners, brightness |
| `ImageToPdfViewModel` | Image import and EXIF handling |
| `DragReorder` | Page reordering |
| `ViewPdfViewModel` page rendering | Turning scanned PDFs into page images |
| `ZoomPanBox` | Viewing the original beside the text |
| `RuledLineFinder` | Starting point for ruled table detection |
| Theme, `ToolUiParts`, `ErrorCard` | Matching look and behaviour |

New parts: an OCR engine behind an interface, layout reconstruction, a document store, and library, review and editor screens.

## 3. Findings that affect the design

1. **The Google document scanner is not good enough as the input.** On the test phone (Galaxy A32) its pages were about 800 to 1000 pixels on the long side. It also downloads its module through Google Play services before first use, which breaks the first-use offline requirement. It stays as an optional quick scan; Smart Capture uses the full-resolution camera path.
2. **Edge detection is missing from that path.** Corners are dragged by hand. Options: a small detector written in Kotlin with manual corners as the fallback (no added size, less reliable), or OpenCV (more capable, a large addition). Start with the first and measure.
3. **Android backup is on.** Documents stored inside the app would be included in cloud backup by default. Exclude them from cloud backup and keep device-to-device transfer.
4. **Documents stored in the app are deleted on uninstall.** Users need to be told, and an export or backup option is worth adding later.
5. **Bold and italic** are out of scope until an engine reports them reliably.
6. **Tables and columns** will be best effort.
7. **HEIC** depends on the Android version; accept it where the device can decode it.

## 4. OCR comparison

| | ML Kit, bundled Latin model | Tesseract (Tesseract4Android) |
|---|---|---|
| Works offline from install | Yes | Yes, with the model shipped in the app |
| Added size per device (measured) | About 5.7 MB | About 5.2 MB |
| Minimum Android | API 23 | API 21 |
| Licence | Google ML Kit terms (proprietary) | Apache 2.0 |
| Data sent out | Input stays on device; usage and performance metrics go to Google | None expected |
| Positions and confidence | Block, line, word and character boxes with confidence | Box and confidence data through TSV and hOCR output (to confirm in the trial) |
| Other languages | Chinese, Devanagari, Japanese, Korean; no Urdu script | Many, as separate model files |
| Accuracy on phone photos | Higher in the trial below | Lower in the trial below |

Recommendation: ML Kit bundled, unless the metrics it sends are unacceptable. Before committing, run both on the same sample pages and compare errors, speed and size. An `OcrEngine` interface keeps the choice replaceable.

If "nothing leaves the device" must include library metrics, choose Tesseract. ML Kit's terms also require telling users about the metrics. Ads and billing already use the network and should be disclosed separately.

### Trial results (2026-12-26)

Both engines ran on the Galaxy A32 in a separate trial app with the internet permission removed, on the same 21 pages taken from two earlier scans (680 to 1280 pixels wide). Tesseract was Tesseract4Android 4.9.0 with the `tessdata_fast` English model and automatic page segmentation. No image cleanup was applied.

| | ML Kit | Tesseract |
|---|---|---|
| Words found, four hand-checked pages (449 words) | 408 (90.9%) | 385 (85.7%) |
| Time per page, average / slowest | 370 to 627 ms / 1451 ms | 835 ms / 2427 ms |
| Compressed libraries and model, arm64 (without Java code) | about 5.7 MB | about 5.2 MB |
| Works with no network | yes | yes |

The two ML Kit times are two runs of the same pages.

- Book covers: Tesseract read little or nothing on several; ML Kit read most of the lettering.
- Two small table pages: ML Kit returned no text at all at original size. Enlarged two times it returned 391 and 191 words (not scored against hand-typed text). Tesseract returned 88 and 130 words at original size.
- ML Kit returns text in blocks by column, so labels and page numbers come apart. Reading-order reconstruction is required.

Recommendation: ML Kit, enlarging small pages before recognition and retrying when a page comes back empty. The hand-typed text was prepared by reading the page images and has not been checked by a second person.

## 5. Architecture

```
ui/capture/    session, preview, progress, review, editor, library
ocr/           OcrEngine, engine implementation
layout/        reading order, headings, paragraphs, lists, columns, tables
documents/     repository, models, storage
```

Storage: one app-private folder per document holding the original page images, the corrected images and a `document.json` of blocks, positions and confidence. This needs no new dependency and no migration. Move to Room only if searching many documents proves slow.

Processing: one page at a time, resumable, cancellable, with each finished page written to disk. Add WorkManager only when background processing is built.

### Library versions

New dependencies use the latest stable release at the time they are added. Android and library APIs only; this does not allow cloud or external AI services.

The existing libraries and build tools were upgraded on 2026-12-26, before any Smart Capture work. The project stays on compile SDK 36, so these are held back:

| Library | Used | Latest | Reason |
|---|---|---|---|
| Compose BOM | 2026.06.01 | 2026.12.00 | Latest needs SDK 37 |
| core-ktx | 1.18.0 | 1.20.0 | Latest needs SDK 37 |
| Lifecycle | 2.10.0 | 2.11.1 | Latest needs SDK 37 |
| Navigation Compose | 2.9.8 | 2.10.2 | Latest needs SDK 37 |

For new dependencies, the latest stable releases on 2026-12-26 were ML Kit text recognition 16.0.1, WorkManager 2.12.0, Room 2.8.5 and CameraX 1.7.0. Each must also build against SDK 36.

## 6. Delivery steps

Each step ends with unit tests, a check on the phone and a regression pass over the existing tools.

| Step | Delivers |
|---|---|
| 1 | OCR trial on sample pages, engine choice, size and speed baseline |
| 2 | Smart Capture entry, session with camera and image import, reorder, retake, saved documents |
| 3 | OCR with progress and cancel; text view beside the original; search and copy |
| 4 | Editing, low-confidence highlighting, rename, delete, document search |
| 5 | Headings, paragraphs, lists and reading order |
| 6 | PDF import, automatic edge detection, image enhancement (grayscale, contrast, sharpening) |
| 7 | Columns and basic tables |
| 8 | Background processing, low-memory and storage tests, accuracy and offline reports, documentation |

Folders and collections follow after step 4 if still wanted.

This replaces the earlier five-step smart features plan: text recognition and search are inside steps 3 and 4. Smart file naming and the sensitive detail finder come after Smart Capture.

## 7. Testing

- Accuracy: a fixed set of pages with hand-checked text; report character and word error rates. Keep the images out of the repository.
- Offline: fresh install, airplane mode, full capture to search.
- Conditions: poor light, tilt, blur, many pages, large PDFs, interrupted and cancelled processing, low storage.
- Devices: the Galaxy A32 and an API 24 emulator for the minimum version.

## 8. Decisions needed

1. Are ML Kit's usage metrics acceptable?
2. Should captured documents be excluded from cloud backup (recommended)?
3. Should the existing Scan Document tool stay as its own tile, with Smart Capture separate (recommended for now), or be merged into Smart Capture?

## Sources

- https://developers.google.com/ml-kit/vision/text-recognition/v2/android
- https://developers.google.com/ml-kit/terms
- https://github.com/adaptech-cz/Tesseract4Android
- https://github.com/tesseract-ocr/tessdata_fast
