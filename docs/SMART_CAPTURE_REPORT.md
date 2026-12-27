# Smart Capture: accuracy, offline and robustness report

Measured on 2026-12-27 with the debug build on an Android 14 (API 34) emulator.

## Reading accuracy

One English passage of 504 characters and 96 words, drawn by computer and read by the app. Error rate is the
number of edits needed to match the original, as a share of its length, with line breaks ignored.

| Page | Character errors | Word errors |
|---|---|---|
| Clean, 30 pt | 0.0% | 0.0% |
| Small, 17 pt | 0.4% | 2.1% |
| Tilted 4 degrees | 0.0% | 0.0% |
| Dim and low contrast | 0.0% | 0.0% |
| Blurred | 0.6% | 2.1% |

A two-column page was read column by column, and a ruled table of five rows and three columns was read with every
cell in place.

These pages are far easier than photographs. They have no lens blur, shadows, curved paper or busy backgrounds,
and photographed documents tried during development had visible misreads. Treat the figures as a baseline for
catching regressions, not as the accuracy users will see.

## Offline

Fresh install, airplane mode, network confirmed unreachable.

| Check | Result |
|---|---|
| Import a two-page PDF | Passed |
| Read text | Passed |
| Search, jumping to the page with the match | Passed |
| Save a typed copy | Passed |
| Crashes | None |

Camera capture was not part of this run. ML Kit sends usage metrics to Google when a network is available, which
the privacy policy and the Play Data safety form must state.

## Many pages and interruptions

| Check | Result |
|---|---|
| Import a 40-page PDF | 19 seconds, peak memory 271 MB |
| Read 40 pages | Completed in about 17 minutes, peak memory 355 MB |
| Leave the app while reading | Reading carried on |
| App process killed while reading | Resumed by itself after about 45 seconds and finished |
| Cancel | Stopped, keeping the pages already read |

The emulator ran without a window, so its speed says little about a phone.

## Storage

Adding pages and reading text are refused when less than 100 MB is free. The threshold is covered by unit tests.
It has not been tried on a device that is actually full.

## Not tested

- Android 7.0 (API 24), the minimum version: no system image was installed
- A low-memory device
- Background reading on a physical phone
- Camera capture, password-protected PDFs and cancelling a long import
- Accuracy on a fixed set of photographed pages with hand-checked text
