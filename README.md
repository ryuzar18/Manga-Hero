# Manga Hero 1.11.5

Manga Hero is an offline-only CBZ library and reader for Android. It reads the
manga you already own as CBZ files from folders you choose on your own device,
keeps them in a local Library, and lets you read them on your phone or mirrored
to a TV. It is a personal app, built for one reader and their own collection —
there is no account, no store, no download service, and no online feature.

- Application ID: `com.ishar.mangahero`
- Version: 1.11.5 (version code 41)
- Minimum Android: API 26; target SDK 35
- No `INTERNET` permission. The app never goes online.

## How it works

**Library.** Choose a source folder on Home, then press **Refresh**. The app
recursively scans that folder for CBZ files and imports them as durable copies
into its own Library, with title, chapter, category, and reading-progress
metadata stored locally (Room). Startup shows the saved Library from its
checksummed snapshot first and validates it in the background; it does not
open CBZ archives or scan the source folder on its own. Daily automatic source
scans are disabled — a scan only happens when you press Refresh.

A source CBZ is deleted only after a successful, durable Library import with
committed metadata. A failed source gets up to three attempts in the current
scan; after the third failure only that failed CBZ is deleted, and the app
reports it. Removing a title or chapter from the Library deletes only the
app-owned Library copy and its saved progress — your original/source CBZ files
and folders are never touched. There is no Recycle Bin.

**Reader.** Horizontal (page-by-page) or continuous Vertical reading, per
title, with LTR/RTL direction, per-title settings, and resume from the exact
saved page. Horizontal mode offers Auto-scroll or Auto-swipe (1–30 second
interval, 5 seconds by default); Vertical mode offers Auto-scroll. In 1.11.2,
manual horizontal reading on the phone prefetches one page ahead so the next
page is ready when you turn it. In 1.11.3, while zoomed the reader shows a
small pan pad (Up / Down / Left / Right, one tap jumps to that edge), and the
zoom and Previous / Next page buttons stay visible even when the control bars
are hidden. In 1.11.5, those controls are spread out instead of piled in one
corner (pan buttons on the four screen edges, zoom top-right, Previous / Next
in the bottom corners), zoom carries over to the next page instead of
resetting, and the Recent imports rail has a "Lihat semua" button opening a
full page of all recent imports, newest first. The reader keeps the screen on while
auto-scrolling, auto-swiping, or mirroring.

**TV mirroring.** When Android exposes a presentation-capable external
display, the reader mirrors to it: the TV gets its own page layout computed
from the TV's dimensions, independent of the phone layout, in Horizontal,
Absolute Vertical, or Rotate 90° mode. While mirroring, an optional gentle
background music track can be turned on from the reader; it is off by default
and stops when mirroring ends, the reader closes, or the app leaves the
foreground.

**Search and organisation.** Home and Library search, categories (Manga,
Manhwa, Doujin, Pornhwa, plus legacy assignments), a Missing Chapters view
based only on chapters already in the Library, and an optional Hide NSFW
categories filter that only hides titles from view — it never deletes or
changes anything. Reading statistics and storage tools live in Local Tools.

Archive safety limits apply to imports: 200 MiB input, 80 MiB individual ZIP
entry, 300 MiB expanded content, 12,000 entries. Unsupported, encrypted,
malformed, or oversized archives can still fail to import.

## Build and test

Requires JDK 17, Android SDK platform 35, and the included Gradle wrapper.
Set `ANDROID_HOME` or an untracked `local.properties`, then run:

```sh
./gradlew --offline --no-daemon --max-workers=1 \
  testDebugUnitTest testReleaseUnitTest lintDebug lintRelease assembleRelease
```

The release build is arm64-v8a only and is signed with the project's own
release keystore (`signing/mangahero-release.jks`, credentials in the untracked
`key.properties` at the project root). The private key is not in this
repository. Install updates over the existing app; do not uninstall or clear
app storage if you want to keep your Library.

## Lisensi

**Source code — all rights reserved.** The source code in this repository is
the work of Ishar. There is no `LICENSE` file in this repository and no
open-source license is granted: the code is not licensed for copying,
modification, or redistribution. Copyright belongs to Ishar.

**Third-party libraries — none vendored.** No third-party code is bundled in
this source tree: there is no `app/libs` directory and no `.jar` or `.aar`
files are included. The build fetches these dependencies from Maven at build
time (see `app/build.gradle.kts`): AndroidX (core-ktx, activity-compose,
documentfile, profileinstaller), Jetpack Compose (BOM, material3,
material-icons-extended), Room, Coil 3 (covers only, no network artifact),
and Kotlin coroutines, plus JUnit, Robolectric, and Compose test libraries
for tests. Their license texts are not included in this repository; the
licenses that apply to each dependency are the ones published by their
respective authors.

**Bundled audio — source known, license unknown.** One audio file is bundled in this
repository: `app/src/main/res/raw/mirror_classical.ogg`, a ~2-minute classical
instrumental track used only as the optional background music while mirroring.
It was supplied with the original MangaShelf code by the AI agent (Cue) that
built the app for Ishar. No composer, source, or license information for this
file was supplied with it, so no rights claim is made about it here. Do not
treat it as verified public-domain or freely licensed material.

## Konten

**No manga content is bundled in this repository.** No manga pages, chapters,
videos, or manga files of any kind are included, and the app downloads
nothing. The app only reads CBZ files that you already own, from folders you
choose yourself on your own device. Any manga in your Library is your own
content, and you are responsible for holding the rights to read the files you
import.

One audio file is bundled: `app/src/main/res/raw/mirror_classical.ogg` (see
Lisensi above). No video files are bundled. No other media files are bundled.
