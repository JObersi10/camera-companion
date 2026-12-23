# Contributing

This project is in **Phase 0 (research)** as of this writing — see
[ROADMAP.md](ROADMAP.md) and [TECHNICAL_RESEARCH.md](TECHNICAL_RESEARCH.md)
before sending a pull request, so your contribution lines up with where the
project actually is rather than where the long-term vision describes.

## Ground rules

1. **No fabricated support.** If a camera command, file format, or background
   behavior hasn't been verified against real Sony documentation, a real
   device, or a real file, don't write code or docs that claim it works.
   Document the limitation instead. This project would rather say "untested"
   than silently hope.
2. **Phases are real gates.** Don't start Phase *N+1* work in a PR until
   Phase *N*'s exit criteria (see ROADMAP.md) are met and documented. A
   connectivity feature with no device test is not done.
3. **Keep every brand in its own module** (`camera-sony`, `camera-gopro`). Nothing outside `core-camera`'s
   interfaces and `camera-sony`'s implementation should know Sony-specific
   details (command IDs, BLE UUIDs, JSON shapes). This is what lets a second
   camera vendor be added later without a rewrite.
4. **License hygiene before any new dependency.** Before adding a library —
   especially anything touching camera protocols or RAW/HEIF decoding —
   check its license against GPL-3.0 compatibility, check it's still
   maintained, and add it to `THIRD_PARTY_LICENSES.md` in the same PR. See
   "Third-party code and licensing" below.
5. **No proprietary Sony material.** Don't copy code, assets, strings, or
   icons from Sony's Creators' App, Imaging Edge Mobile, or any Sony SDK.
   Protocol *understanding* gained by observing network/BLE traffic or
   reading a decompiled APK is fine to use for a clean-room reimplementation;
   copying the decompiled code itself is not.

## Third-party code and licensing

This project ships under **GPL-3.0-only**. Before integrating any external
repository or library:

1. Identify its exact license (read the LICENSE file, not just the README
   badge).
2. Check GPL-3.0 compatibility. LGPL and MIT/BSD/Apache-2.0 dependencies are
   fine when used as intended by their license (e.g., LGPL as a dynamically
   or statically linked library with the LGPL's linking exception honored).
   A dependency with no LICENSE file at all is **all-rights-reserved by
   default** — do not vendor or adapt its code without asking the author.
3. Check maintenance status (last commit/release) and Android compatibility.
4. Check for known security issues.
5. Record the decision — library, license, where it's used, any
   modifications — in `THIRD_PARTY_LICENSES.md`.

## Development setup

Not yet applicable — no Android module tree exists yet (Phase 0 is docs
only). Once Phase 1 starts, this section will cover Gradle setup, the
`camera-sony` module's test harness, and how to run against the simulator
vs. a real α6700.

## Testing expectations

- A feature is not "done" because its UI exists. Per the project brief,
  it must be tested against real hardware or an explicitly documented test
  environment (see `CAMERA_COMPATIBILITY.md`).
- Camera-facing code should be written against the `core-camera` interfaces
  with a fake/simulated implementation so logic can be unit-tested without
  hardware; the real `camera-sony` implementation then gets device-tested
  separately.
- Don't mark a Sony protocol detail as confirmed in documentation based on a
  single reverse-engineered source if it can be cross-checked against a
  second independent source (another open-source project, a packet capture,
  or Sony's own documentation).

## Commit / PR style

- Keep commits scoped to one logical change.
- PRs that touch camera protocol behavior should state what was tested
  (simulator only / real A6700 firmware version / etc.) in the description.
- Don't open PRs that jump ahead of the current roadmap phase without
  discussion first — see point 2 above.
