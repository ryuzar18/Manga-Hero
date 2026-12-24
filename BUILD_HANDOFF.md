# MangaHero 1.11.5 - build handoff (reader navigation round)

Scope: `ui/AdaptiveReaderScreen.kt` (spread controls + zoom carry-over)
plus `ui/MangaHeroApp.kt` (RecentImports "Lihat semua" page), version bump
in `app/build.gradle.kts` (versionCode 39 -> 41, versionName 1.11.3 ->
1.11.5; 40 was the blocked 1.11.4 attempt), README version + feature
lines, and the workflow artifact name updated to 1.11.5.

Changes (reader + homepage only, no new decoder, no animation):
- Spread controls: Pan Up top-center, Pan Down bottom-center, Pan Left
  center-start, Pan Right center-end (zoomed only); Zoom in/out top-right;
  Previous bottom-left, Next bottom-right; auto-play + page counter stacked
  above Next. All still 40dp buttons / 32dp overlay circles. Jump-to-edge
  pan and displayed-size clamp math (`displayedImageSize()` / `maxPanX()` /
  `maxPanY()`) untouched. Persistent copies render only while the reader
  bars are hidden, so no Voice Access label ever appears twice.
- Zoom follows pages: `LaunchedEffect(step, sliceIndex) { resetZoom() }`
  replaced by `LaunchedEffect(key) { resetZoom() }` (key =
  book.file.absolutePath) — zoom scale + offsets carry over page turns and
  screens, re-clamped by the effect now keyed on (viewport, imageViewport,
  zoomScale, bitmap, page). Reset only on book/chapter change or reader
  close. Double-tap reset and zoom-out-to-1x reset unchanged; range 1–4,
  steps 0.5 unchanged.
- "Lihat semua" on the Recent imports rail opens a full page
  (NavigationDestination.RecentImports, stateKey "recent-imports") listing
  ALL recent imports via recentImportPreview(series, limit = series.size),
  newest import first; tapping an item reuses the rail's onOpenSeries
  handler; Back returns to the homepage. Lazy key:
  "recent-imports-${identity}-$index".

Untouched: zoom range/steps, pan clamp math, slice rules, auto-scroll
decode/prefetch, keep-screen-on code, decode limiters, entry caps,
colors/spacing, permissions (no INTERNET), signing.

Review: independent reviewer pass — no Critical, no Important, 3 Minors
(one-frame overshoot on page turn while zoomed at an edge, self-correcting;
Pan Up under the transient folder-scan banner, visual only; 60dp bar
clearance assumes a 52dp top bar, check at large font scale on device).
Pre-delivery audit passed (contrast ratios stand from 1.11.1; 15 lazy lists
audited, all keys identity/path + index). Unit tests were not run (suite
never executed on this machine, open item I-10).

Build: GitHub Actions (no local build per the 2026-12-20 rule). Push the
tree with push_clean_tree_generic.py; the workflow builds release and
uploads MangaHero_v1_11_5.apk. Verify: versionCode 41, versionName
1.11.5, hero signer (SHA-256 e347bbe8...), WAKE_LOCK only, no INTERNET.
