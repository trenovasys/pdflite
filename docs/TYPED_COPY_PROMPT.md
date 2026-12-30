# Prompt: offline typed copy of photographed book pages

Copy everything below the line into the AI agent. Attach two or three page photos and, if you have it, the hand-made typed PDF as the target.

---

I have an Android app and need one feature to work much better. Please tell me honestly whether it is possible within my constraints before proposing code.

## The app

- Offline Android PDF toolkit: Kotlin, Jetpack Compose, MVVM, PdfBox-Android, ML Kit bundled Latin text recognition. minSdk 24, targetSdk 36.
- Repository: https://github.com/trenovasys/pdflite
- Target phone: mid-range, for example Samsung Galaxy A32.

## The goal

I photograph the pages of a school textbook (one photo often shows a two-page spread). The app should save a **typed PDF** that looks like a clean soft copy of the book:

- real selectable text, spelled correctly
- headings, bullet points, numbered questions and tables in the right places
- coloured bands and boxes as in the original
- pictures cropped and placed where they belong
- one book page per PDF page, upright, nothing cut off
- handwriting in the book left out

I attached the kind of result I want. It was made by a large cloud AI model that read each photo and typed the page.

## Constraints

- Everything runs **offline on the phone**. No cloud service and no external AI API.
- It has to run on a mid-range phone in reasonable time and app size.
- No paid SDK unless you say what it costs.

## What the app does today

1. Splits a landscape spread at the spine and straightens the page.
2. Cleans the lighting.
3. Reads the text with ML Kit, with word boxes and confidence.
4. Finds pictures and coloured bands with its own image rules.
5. Draws a typed page from the word boxes, colours and pictures.
6. If a page reads too poorly, keeps it as a picture with hidden searchable text.

Relevant code is in `app/src/main/kotlin/com/trendoc/pdflite/export/` (`BookPages.kt`, `CleanScan.kt`, `PictureFinder.kt`, `Bands.kt`, `TypedPage.kt`, `CapturePdf.kt`) and `ocr/`.

## Measured results

Test set: 23 phone photos of a textbook, each only about 1156 x 521 pixels for two pages, dim and slightly curved.

- Typed copy: 41 pages, of which 28 stayed as pictures and 13 were typed. The typed ones had wrong words, overlapping lines and broken boxes.
- ML Kit found about 71% of the words in my reference text; about 73% of the words it produced were in the reference.
- PaddleOCR PP-OCRv5 mobile models on the same images, on a PC: about 41% found, 85% in the reference. The server models were not tried.
- Sharp, high-resolution pages gave near-exact text.

The reference text was itself typed by an AI model, so treat the percentages as a guide.

## What I need from you

1. Can the goal be reached offline on a phone? Answer yes, partly or no, and why.
2. Which parts are limited by photo quality, which by text recognition, and which by layout reconstruction?
3. Name specific offline models or libraries (text recognition, layout and table detection, small vision-language models). For each: Android support, size, memory, speed on a mid-range phone, licence.
4. Say what you have verified and what you are assuming.
5. Propose a small test I can run on a PC with my attached photos to prove your approach before changing the app, with the pass mark.
6. What capture rules should the app enforce (resolution, one page per photo, lighting) and how much would each help?

## Also tell me about other scripts

Some of my books are in Urdu (Nastaliq). Is there any offline option that reads them well enough to type?
