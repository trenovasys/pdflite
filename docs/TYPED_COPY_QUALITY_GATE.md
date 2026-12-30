# Typed-copy page quality gate

## Purpose

A generated page is accepted only when it is at least as good as its corresponding page in the supplied typed-book reference. Scores are evaluated per page. A strong average must never hide a failed page.

## Benchmark set

Use the six source-page/target-page pairs from the current proof set:

| Source spread | Side | Target PDF page |
|---:|---:|---:|
| 2 | left | 3 |
| 2 | right | 4 |
| 3 | left | 5 |
| 3 | right | 6 |
| 7 | left | 11 |
| 7 | right | 12 |

The source and target PDFs are user-provided copyrighted test material. Keep them outside the repository and provide them locally to the benchmark runner.

## Required measurements

Record the following for every page:

1. **Text** — normalize whitespace only, then calculate word error rate and character error rate against the corresponding target page's extracted text. Preserve punctuation and spelling in the report. Manual review is required for columns, hyphenation, equations, and tables because PDF extraction order can be misleading.
2. **Completeness** — manually verify every printed heading, paragraph, list item, table cell, caption, and page number is present. Do not count handwriting as required content.
3. **Images** — compare each illustration/diagram against the source and target. Confirm no missing, duplicated, clipped, or incorrectly cropped image.
4. **Layout** — inspect headings, paragraph grouping, reading order, columns, tables, coloured panels, captions, and image placement.
5. **Rendering** — inspect the complete page at 100% zoom for overlap, clipping, unreadable text, and unexpected blank regions.
6. **Performance** — record device model, Android version, input resolution, per-page processing time, peak memory if available, and output PDF size.

## Pass criteria (all required on every page)

- Word accuracy is at least 98% against the reference text, with no missing complete sentence or content block.
- No invented text. Unreadable source words must be flagged for user review, not guessed.
- Every meaningful source illustration is retained and legible.
- No overlapping, clipped, or off-page content.
- Reading order and page structure are at least as clear as the reference.
- Each page is individually marked PASS. Any FAIL means the six-page benchmark fails.

Word accuracy alone is not sufficient: a page with 98% text accuracy can still fail because of a missing picture, broken table, or overlapping content.

## Execution sequence

1. Build the app from the candidate branch and install it on a physical Android device. ML Kit recognition must run on-device with network disabled.
2. Import the original source PDF and generate the typed copy using the feature under test.
3. Export the generated PDF and record its SHA-256, page count, elapsed time, and device details.
4. Align each generated page to its target page and produce side-by-side rendered comparisons.
5. Extract generated and target text, calculate WER/CER, and complete the manual content/layout checklist.
6. Repeat any failed page after a code change. Re-run all six pages after changes to shared OCR, segmentation, or layout logic.
7. Expand to the remaining source/target pages only after all six pass.

## Current verification status

- Repository source inspection: completed.
- Existing ML Kit, spread splitting, picture finding, and typed layout components: confirmed present.
- PC Tesseract diagnostic: completed earlier, but it is not an ML Kit measurement and does not establish Android feature quality.
- Android ML Kit benchmark: not run; requires an Android build/runtime and the supplied PDFs on a device.
- Full-page target comparison: not yet passed.
- Release/feature acceptance: blocked until all six pages pass the criteria above.

Do not claim the 98% requirement is met until the actual generated PDF has been measured and visually reviewed page by page.
