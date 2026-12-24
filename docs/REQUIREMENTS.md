# TrenDoc (pdflite) — Requirements

This document defines screen-by-screen flows for v1. It expands on the feature list in the root `README.md`.

---

## 1. Global / Shared Behavior

### 1.1 File Access
- All file selection uses the Storage Access Framework (SAF) — no raw file path access, no broad storage permission requests.
- Input: `ACTION_OPEN_DOCUMENT` (supports multi-select where relevant — Merge, Image→PDF).
- Output: `ACTION_CREATE_DOCUMENT` for saving results, defaulting to a sensible filename (e.g. `merged.pdf`, `compressed_<original>.pdf`).
- No file ever leaves the device. No network calls related to file content.

### 1.2 Processing State
- All PDF operations (merge/split/compress/convert) run on a background thread/coroutine — never block the UI thread.
- Every operation screen shows a progress indicator (indeterminate unless page-count-based progress is trivial to compute, e.g. compress/split).
- On success: show a result screen with output filename, "Open," "Share," and "Done" (return to Home) actions.
- On failure: show a plain-language error (see 1.4) with a "Try Again" action; never a raw stack trace or exception message.

### 1.3 Navigation
- Bottom-level structure is flat: Home → Tool Screen → Result Screen. No deep nesting.
- Back returns to the previous screen. There is no confirm-cancel prompt during processing.
- A bottom bar (Files, Tools, Recents, Settings) appears on every screen except the introduction.

### 1.4 Error Handling (shared error states)
- **Invalid/corrupted PDF**: "This file couldn't be read. It may be corrupted or password-protected."
- **Password-protected PDF**: detect via PdfBox exception type; explicit message: "This PDF is password-protected. Remove the password and try again." (No password-entry flow in v1.)
- **Storage full / write failure**: "Not enough space to save this file."
- **No file selected**: primary action stays disabled until a valid selection is made (prevents empty-state errors entirely).

### 1.5 Monetization Touchpoints
- One AdMob banner above the bottom bar on every screen except the introduction, hidden during an ad-free window.
- "Remove Ads" is opened from Home.
- No interstitials. A rewarded video plays only when the user chooses it.

---

## 2. Home Screen

**Purpose:** entry point; lets the user pick a tool.

**Layout:**
- Eight tools: View PDF, Merge, Split, Compress, Image→PDF, PDF→Image, Fill Forms, Add Text.
- Home layout, theme and colors are chosen in Settings (Appearance).
- Recent files and ad-free status are shown on Home.

**Other screens:** a first-launch introduction (shown once); **Files** (browse PDFs in a folder the user grants); **Recents** (up to 20 entries, stored on the device).

---

## 3. Merge PDFs

**Flow:**
1. **Select Files screen** — SAF multi-select (`ACTION_OPEN_DOCUMENT` with `EXTRA_ALLOW_MULTIPLE`), filtered to `application/pdf`.
2. Selected files display as a reorderable list (drag handles) showing filename + page count + thumbnail (via `PdfRenderer`).
3. User can remove a file from the list or add more (re-invoke picker).
4. Minimum 2 files required to enable "Merge" action.
5. Tap "Merge" → processing state (§1.2) → PdfBox-Android appends documents in list order → SAF save dialog → Result screen.

**Edge cases:**
- Reordering must update the in-memory list before merge executes.
- If any selected file fails to open (corrupted/password-protected), flag that specific item in the list with an inline error icon and exclude it from merge, rather than failing the whole operation.

---

## 4. Split / Extract Pages

**Flow:**
1. **Select File screen** — SAF single-select, `application/pdf`.
2. **Page Selection screen** — thumbnail grid of all pages (via `PdfRenderer`), each tappable/selectable (checkbox overlay).
3. Two modes, toggled at top of screen:
   - **Extract selected pages** → produces one new PDF containing only checked pages, in original order.
   - **Split into ranges** → text input for page ranges (e.g. `1-3, 5, 7-9`) → produces one PDF per range.
4. Tap "Extract"/"Split" → processing state → PdfBox-Android builds output document(s) → SAF save (single save dialog for extract; a save-location + auto-named files for split-into-multiple).

**Edge cases:**
- Range input validation: reject out-of-bounds or malformed ranges inline before enabling the action button.
- Large page-count documents: render thumbnails lazily (paged/virtualized grid) to avoid memory issues.

---

## 5. Compress PDF

**Flow:**
1. **Select File screen** — SAF single-select, `application/pdf`. Show original file size immediately after selection.
2. **Compression Level screen** — simple choice: Low / Medium / High compression (maps to internal image-downsampling / quality parameters applied via PdfBox-Android when re-encoding embedded images).
3. Tap "Compress" → processing state → SAF save dialog → Result screen shows before/after file size and % reduction.

**Edge cases:**
- If the PDF has no compressible content (e.g. already text-only, no images), show resulting size honestly even if reduction is minimal — never fabricate a reduction percentage.
- Very large files: show a warning if file size exceeds a threshold (e.g. >100MB) that processing may take longer, before starting.

---

## 6. Image(s) ↔ PDF

### 6.1 Image(s) → PDF
1. **Select Images screen** — SAF multi-select, `image/*` (jpg/png).
2. Selected images shown as a reorderable thumbnail list (same drag-to-reorder pattern as Merge).
3. Tap "Create PDF" → processing state → each image placed on its own page (page size fit to image aspect ratio, or a fixed page size — decide default: fit-to-image for v1) → SAF save → Result screen.

### 6.2 PDF → Image(s)
1. **Select File screen** — SAF single-select, `application/pdf`.
2. **Options**: output format (JPG/PNG) and resolution/quality preset (Low/Medium/High), plus optional page range (default: all pages).
3. Tap "Convert" → processing state → renders each selected page via `PdfRenderer` to a bitmap → saves as individual image files to a user-chosen SAF directory → Result screen lists output files with a "Share All" action.

**Edge cases:**
- PDF→Image on multi-page documents needs per-page progress (e.g. "Converting page 3 of 12") since this can take noticeably longer than a single-shot operation.

---

## 7. Monetization (AdMob + Play Billing)

**Ads:**
- One banner (see 1.5) and one rewarded video unit. No interstitials.
- Consent is gathered through Google's UMP SDK before the ads SDK is initialized; a "Privacy options" entry appears in Settings where required.
- Debug builds use Google's test IDs; release builds read real IDs from `admob.properties` and fail without them.

**Removing ads (time-limited):**
- Watch a rewarded video: 2 hours ad-free.
- Buy `remove_ads` (consumable): 24 hours ad-free. The price is fetched live from Play.
- Time stacks if an ad-free window is already running. There is no subscription and no "Restore Purchases".

**Donations:** `donate_small`, `donate_medium`, `donate_large` are consumables that unlock nothing.

**Edge cases:**
- Billing unavailable (no Play Store account, offline): show a plain message; the video option still works.

---

## 8. Out of Scope for v1

- Password removal/addition on PDFs.
- Cloud storage integration (Drive, Dropbox, etc.): SAF covers local and any SAF-exposed provider.
- Editing or reflowing existing page content, freehand markup and watermarking. (Typing new text onto a page is in scope: see section 11.)
- OCR is not being developed now: see section 9 for the planned spec.

---

## 9. OCR / Searchable PDF (Planned — Not Yet Built)

**Status:** Requirements only. No code exists for this feature yet. Do not implement until
explicitly prioritized into the build order in the root `README.md`.

**Purpose:** recognize text in scanned/image-based PDFs and re-embed it as a hidden,
selectable/searchable text layer, so PDFs that are currently just pixels become
searchable and copyable.

**Scope for v1 of this feature (when built): Latin script only.**
- Uses ML Kit Text Recognition v2, **bundled model variant** (`com.google.mlkit:text-recognition`),
  not the unbundled/Play-Services-downloaded variant.
- Covers English and other Latin-alphabet languages (Spanish, French, German, etc.).
- Chinese, Japanese, Korean, and Devanagari are explicitly **not supported** in this scope,
  since ML Kit only offers those as unbundled (Play Services, one-time download) models,
  which would break the "works fully offline from install" guarantee this feature is meant
  to preserve. Multi-script support is a separate, later feature decision — not an
  incremental addition to this one — and must disclose the one-time download requirement
  explicitly if pursued.

**Why bundled, not unbundled:** the bundled model adds ~15–25MB to the APK but requires
zero network access, ever, matching §1.1 ("no file ever leaves the device. No network
calls related to file content") and the root README's "offline-first" claim without
exception. The unbundled model is smaller at install but needs one network call to fetch
the model before first use — inconsistent with the app's own positioning.

**Draft flow (subject to revision when this is actually scoped for a build step):**
1. Entry point: either a new "Scan to searchable PDF" tool card on Home, or an option
   appended to the existing PDF→Image / Compress flows for image-based PDFs — not decided.
2. Run ML Kit's on-device recognizer per page (background thread, per §1.2).
3. Re-embed recognized text as an invisible text layer aligned to bounding boxes, via
   PdfBox-Android (no existing built-in helper for this — custom implementation required).
4. Flag low-confidence pages/results so the user knows recognition may be imperfect,
   rather than silently producing a partially-wrong text layer.

**Known open questions (not yet answered):**
- Where OCR lives in navigation (new tool card vs. bundled into an existing flow).
- Whether per-page confidence scores are surfaced to the user or only used internally.
- Whether this becomes a paid/pro feature or ships free like the rest of v1.

**Explicitly out of scope for this feature, even once built:**
- Any non-Latin script (see above).
- Structured data extraction (e.g. pulling specific fields from invoices) — this is
  recognition only, not document understanding.

---

## 10. Fill Existing PDF Forms (Built)

**Status:** Built — see `app/src/main/kotlin/com/trendoc/pdflite/ui/fillforms/`
(`FillFormsScreen.kt`, `FillFormsViewModel.kt`), wired into `TrenDocNavHost` under
`Routes.FILL_FORMS`. The spec below reflects what was actually implemented.

**Purpose:** let a user open a PDF that already contains interactive form fields (AcroForm) —
e.g. a government form, HR paperwork, an application — fill in the values on-device, and
save a completed copy. This is a different, easier problem than freeform "correct any text
anywhere on the page" editing, which real PDF-editing tools (including Adobe Acrobat) still
handle poorly, because PDF pages aren't structured for arbitrary reflow the way a Word
document is. Scope here is deliberately narrower and realistic: **structured form fields
only, not arbitrary text correction.**

**In scope (when built):**
- Detect whether a picked PDF has an AcroForm (a `PDAcroForm`, readable via PdfBox-Android)
  and, if so, offer this as a distinct flow from the other five tools.
- Render each field type PdfBox-Android exposes as a native Compose input, positioned to
  match the field's location on the page:
  - Text fields → text input
  - Checkboxes → checkbox
  - Radio button groups → radio group
  - Dropdown/choice fields → dropdown
- Write entered values back into the form field dictionary (`PDAcroForm`/`PDField` APIs)
  and save a new PDF via SAF (`ACTION_CREATE_DOCUMENT`), following the same
  processing → save-dialog → Result pattern as every other tool (§1.2).
- All processing stays on-device — no exception to §1.1's offline/no-network guarantee;
  unlike OCR (§9), this feature needs no ML model at all, so it carries no APK size or
  bundled-vs-unbundled tradeoff.

**Explicitly out of scope, even once built:**
- **True in-place text editing/correction** — clicking arbitrary text on a page (not a
  form field) and retyping it, with the surrounding layout reflowing. This requires
  rewriting the PDF's content stream glyph-by-glyph and is a categorically harder problem
  that no library handles cleanly. Not planned at all, for any future version, unless
  explicitly revisited as its own separate decision.
- XFA (dynamic XML-based) forms — PdfBox-Android's AcroForm support does not cover these;
  a PDF using XFA falls back to "unsupported form type," same tone as the existing
  password-protected-PDF error message (§1.4).
- Adding brand-new form fields to a PDF that doesn't already have any (that would be a
  form *creation* feature, not form *filling*).
- Digital/cryptographic signatures — any signing here (if ever added) would be a plain
  drawn/typed signature image dropped onto the page, not a cryptographically verifiable
  e-signature.

**Draft flow (subject to revision when this is actually scoped for a build step):**
1. **Select File screen** — SAF single-select, `application/pdf`.
2. Detect AcroForm presence on load. If none found: plain-language message ("This PDF
   doesn't have any fillable fields.") rather than opening an empty/broken editor.
3. **Fill Fields screen** — page-by-page view (via `PdfRenderer` for the background page
   image, same as existing screens) with native inputs overlaid at each field's position.
4. Tap "Save" → processing state (§1.2) → PdfBox-Android writes field values → SAF save
   dialog → Result screen (shared `ResultScreen`, same as Merge).

**Known open questions (not yet answered):**
- Whether partially-filled forms can be saved as a draft and reopened, or only completed
  in one session.
- How required-vs-optional fields (if the PDF marks them) are surfaced to the user.
- Whether this becomes a paid/pro feature or ships free like the rest of v1.

---

## 11. View PDF and Add Text (Built)

**View PDF:** read a PDF picked in the app or sent from another app's "Open with" menu, with zoom, a page navigator and presentation mode. Quick actions lead to Extract Page, Compress, Fill Forms and Add Text.

**Add Text:** tap a page to type onto it, move and resize the text, and save a new PDF. Works on scanned forms with no fillable fields.
