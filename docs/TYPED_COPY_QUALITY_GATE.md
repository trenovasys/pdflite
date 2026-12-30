# Typed Book quality gate

This is the acceptance gate for the offline SmartScan typed-book pipeline.

## Non-negotiable page-level rule

Every generated page must be at least as good as its corresponding target PDF page in content accuracy, layout, readability, and picture placement. This is a per-page rule: a strong average cannot compensate for one failed page. A benchmark run passes only when every page passes.

## Benchmark set

Use the supplied Grade 4 Science source PDF and its manually prepared typed reference PDF. Include pages with:
- two-page spreads and spine curvature;
- headings, paragraphs, lists, questions and tables;
- coloured panels, captions, diagrams and photographs;
- small or low-contrast print.

Record the exact source-page to target-page mapping before comparing results.

## Pass conditions for each page

1. **Text accuracy:** at least 98% printed-word accuracy against the reference text. Exclude handwriting. Do not silently invent text. Mark genuinely unreadable printed words as `[unclear]`.
2. **Content completeness:** no missing complete sentence, question, heading, table cell, caption or other meaningful printed content block.
3. **Pictures and diagrams:** retain every meaningful illustration, diagram and photograph. Keep it legible, correctly cropped, and positioned with its related text/caption.
4. **Layout and readability:** preserve reading order and distinguish headings, paragraphs, lists, tables and coloured callouts. Text must be readable and must not overlap.
5. **Page geometry:** no clipped text, clipped meaningful images, off-page elements or unintended blank pages.
6. **No regression:** the generated page must be no worse than the corresponding target page in any of the dimensions above.

A page that fails any one condition is **FAIL**. The complete benchmark is **PASS** only when all mapped pages pass independently.

## Required test procedure

1. Build the app from this branch.
2. Run the SmartScan typed-book flow on the original source PDF on an Android device with network access disabled.
3. Export the generated typed PDF and retain the original input, generated output, target PDF and app/device details.
4. Compare every mapped page side by side. Inspect text, images, layout and page boundaries; calculate printed-word accuracy using normalized text.
5. Record per-page PASS/FAIL with evidence and a short reason for every failure.

## Reporting template

| Source page / spread | Target page | Word accuracy | Missing content | Images/layout | Clipping/overlap | Result |
|---|---:|---:|---|---|---|---|
| | | | | | | |

Do not report the feature as meeting the acceptance target until the full mapped benchmark passes. PC OCR engines may be used for diagnostics, but they are not a substitute for testing the actual bundled on-device ML Kit implementation.


## Controlled sharp single-page photo experiment

Run this experiment before changing OCR thresholds or layout heuristics again. It isolates the capture quality and spread-splitting variables.

### Input set

Use 3–5 sharp, full-page photographs from the same textbook, with one printed page per image:
- one ordinary text page with a heading and paragraphs;
- one page with coloured panels and bullets;
- one page with a photograph/diagram and caption;
- one page with a table or structured activity, if available.

Capture straight-on with all four page edges visible, even lighting, no glare and no fingers covering text. Do not use screenshots of the already-OCR'd output. Keep original image files unchanged.

### Controlled run

1. Run the same app build, device and offline ML Kit pipeline used for the spread benchmark.
2. Import/capture each single-page image as its own page. Do not pass it through two-page spread splitting.
3. Save the original image, OCR text/boxes/confidence, generated typed PDF and app/device/build details.
4. Run the same pages through the current two-page spread workflow where a comparable source is available.
5. Compare each output with the corresponding target page using the page-level pass conditions above.

### Diagnostic interpretation

- Sharp single-page OCR passes, spread OCR fails: investigate spread splitting, dewarping, perspective, resolution and gutter handling before replacing the OCR engine.
- Both sharp and spread OCR fail: investigate ML Kit input scaling, focus/blur, preprocessing, language/model coverage and OCR segmentation.
- OCR text passes but typed page fails: investigate layout reconstruction, picture detection, clipping and layout-safety rejection separately.

### Experiment record

| Sample | Input type | Text accuracy | OCR confidence | Content complete | Layout/pictures | Time | Result |
|---|---|---:|---:|---|---|---:|---|
| | Sharp single page | | | | | | |
| | Sharp single page | | | | | | |
| | Sharp single page | | | | | | |
| | Two-page spread | | | | | | |

Do not compare results from different devices, app builds or OCR settings as if they were a controlled pair. Do not count a page as passing merely because it was exported: text accuracy and visual quality must both pass.
