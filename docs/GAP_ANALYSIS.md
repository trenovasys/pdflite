# TrenDoc gap analysis: CamScanner and other apps

Date: 2026-12-27. Based on the working tree (including uncommitted work) and web sources.

**How far this was checked.** App features come from reading the code and resources. Unit tests pass (Gradle reported
them up to date). The app was not run for this report; reading accuracy and robustness figures are in
[SMART_CAPTURE_REPORT.md](SMART_CAPTURE_REPORT.md). Competitor features come mostly from store listings and
third-party articles, not from hands-on testing. Free limits and prices differ between sources.

## Summary

TrenDoc is a good PDF utility with an unusually private text reader, but it is not yet a match for a scanner app.
The biggest gap is the capture experience (no in-app camera, auto capture or batch), followed by signing, PDF
passwords and page editing. Before publishing, the privacy and store documents need updating.

## What TrenDoc does today

| Area | Present | Limits |
|---|---|---|
| View | Zoom, page navigator, presentation mode, share, "Open with" | No text search, selection, annotation or password entry |
| Organise | Merge files, split, extract pages | No rotate or reorder of pages inside an existing PDF |
| Compress | Three presets with size estimate | No target size |
| Convert | Images to PDF, PDF to JPG/PNG or ZIP | No Office formats |
| Forms and text | Fill form fields, type onto a page | Signature fields say "sign elsewhere" |
| Scan Document | Google's document scanner, extra high quality photo, save PDF | Needs Play services and internet on first use; PDF is not searchable |
| Smart Capture | Camera or image/PDF import, edge finding, crop, grayscale, contrast, sharpen, reorder, retake, saved library | One photo at a time through the system camera |
| Text reading | Offline OCR, edit, search, copy, low-confidence highlighting, background reading, tables and columns | Latin script only; export is PDF or clipboard |
| Export | Exact copy (searchable), clean scan (splits book spreads), typed copy | Typed copy can contain mistakes |
| Other | Files, Recents, appearance, no watermark, no account | No folders or tags, no backup of captures |

## Comparison

Yes / Partial / No. "Paid" means reported as a premium feature. "?" means not confirmed.

| Feature | TrenDoc | CamScanner | Adobe Scan | Google Drive scanner |
|---|---|---|---|---|
| Auto capture | Partial (Scan Document only) | ? (smart cropping confirmed) | ? | Yes |
| Batch capture | Partial (Scan Document only) | Yes | ? | Yes |
| Auto crop and enhance | Yes | Yes | ? | ? |
| Searchable PDF | Yes (Smart Capture) | Yes, limited free | Yes, limited free | Yes |
| Works offline | Yes | ? | ? (needs Adobe sign-in) | ? |
| ID card mode | No | Yes, paid | Yes | ? |
| Book mode | Partial (at export) | Yes, paid | Yes | ? |
| Whiteboard, business card modes | No | ? | Yes | ? |
| Word / Excel export | No | Paid | Paid | No |
| E-signature | No | Yes | ? | ? |
| PDF password | No | Paid | ? | ? |
| Cloud sync | No (by design) | Yes | Yes | Yes |
| Watermark on free output | No | Reported yes | ? | ? |
| Account needed | No | ? | Yes | Google account |

Other apps:

- **Microsoft Lens** was retired in early 2026. Its users are looking for a replacement, and the suggested
  successor (OneDrive) is reported to save only to the cloud.
- **Xodo** is strong on annotation, signing and forms, with advanced features on subscription.
- **iLovePDF** focuses on convert and organise, with capped free use; one listing says files are processed on its servers.
- **Genius Scan** is the closest standalone scanner. Its features were not checked in detail.

## Gaps, in priority order

Effort: S is days, M is one to two weeks, L is longer. These are rough estimates.

### Before publishing

Update, 2026-12-27: the privacy policy, data safety notes, store description, short description and release notes
were revised after this analysis, so the first four rows below are addressed in the repository. The policy still has
to be published, and the screenshots retaken. The in-app "100% Offline" wording is unchanged.

| Gap | Why it matters | Effort |
|---|---|---|
| Privacy policy says there is no analytics SDK and does not mention ML Kit | ML Kit sends usage metrics to Google; this can fail Play review | S |
| Store description says "No analytics or tracking SDK beyond the ad provider" | Same problem | S |
| Policy and data safety notes do not cover Smart Capture's saved pages or the current camera use | Captured documents stay in the app and are deleted on uninstall | S |
| Store listing and release notes omit Smart Capture and Scan Document | The strongest features are invisible | S |
| "100% Offline" wording, while Scan Document needs a first-time download | A broken promise on first use | S |
| Camera capture, a real phone and API 24 are untested for the latest work | Core path | S to M |
| Latest capture work is uncommitted | Risk of loss | S |

### Parity with scanner apps

| Gap | Note | Effort |
|---|---|---|
| Two overlapping tools: Scan Document and Smart Capture | Merge into one Scan flow, so every scan can be searchable | M |
| In-app camera with live edges, auto capture and batch | Biggest difference users will feel; CameraX | L |
| One-tap filters (black and white, magic colour, shadow removal) | Current filters are three separate switches | M |
| ID card mode (two sides on one page) | Common use, paid in CamScanner | S to M |
| Signature and date stamp | Specified already in ON_DEVICE_AI_AND_TIER1_SPEC.md | M |
| PDF password add and remove | PdfBox supports it | S |
| Page organiser: rotate, delete, reorder | Expected in any PDF app | M |
| Share or save text as TXT; DOCX later | Text currently leaves only by clipboard | S, then M |
| Folders or tags, and backup of captures | Uninstall deletes everything | M |

### Differentiators

| Feature | Why |
|---|---|
| Smart file naming | Already planned, offline |
| Sensitive detail finder and true redaction | Fits the privacy position; no free mainstream rival confirmed |
| Target-size compression | Useful for upload portals |
| More scripts | ML Kit adds Chinese, Devanagari, Japanese and Korean, each adding size. It has no Urdu or Arabic script |

### Leave out

Cloud sync, accounts and cloud AI features would undo the main reason to choose TrenDoc.

## Suggested order

1. Fix the documents, test on a phone, commit, publish.
2. Unify Scan and Smart Capture; add password, signature and text export.
3. In-app camera with auto capture and batch; filters; ID card mode; page organiser.
4. Smart naming, then the detail finder with redaction.

## Position

"Scans and searchable PDFs that never leave your phone, with no watermark, account or subscription." Say it only
after the metrics disclosure is in place, and word it as "your documents never leave your phone".

## Sources

- [CamScanner review](https://www.itechguides.com/products/camscanner/)
- [CamScanner App Store listing](https://apps.apple.com/gb/app/camscanner-scanner-to-scan-pdf/id388627783)
- [Is Adobe Scan free](https://scanwisp.com/blog/is-adobe-scan-free)
- [Adobe Scan release notes](https://www.adobe.com/go/scan-android-release-notes)
- [Google Drive scanning help](https://support.google.com/drive/answer/3145835?hl=en&co=GENIE.Platform%3DAndroid)
- [Microsoft Lens shutdown](https://www.androidpolice.com/microsoft-lens-closes-forever-feb-9/)
- [OneDrive scanner notes](https://techzoom.org/scan-phone-print-pc-office-lens-replacement/)
- [Xodo mobile](https://xodo.com/mobile-apps)
