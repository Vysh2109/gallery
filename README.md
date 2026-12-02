# Gallery

A fast, Material You photo and video gallery for Android 11 and newer. Built for the
Motorola Signature, works on any modern Android phone. No ads, no account, nothing uploaded.

## Download

**[Download Gallery.apk](https://github.com/Vysh2109/gallery/releases/latest/download/Gallery.apk)**

Open it on your phone and tap **Install**. If Android asks, allow installs from your browser
or file manager. New versions install over old ones.

## Features

**Browse**
- Photos grouped by day, pinch to change the grid size, fast-scroll by month
- Sort by date taken, date modified, name or size; show photos only or videos only
- Collections: albums (pin or hide them), Favorites, Videos, Trash, Places, Locked folder
- "On this day" memories
- Search by date ("june 2025", "last week"), color ("blue"), type ("screenshots", "videos")
  or any file or album name

**Select like Google Photos**
- Long-press to select, long-press and drag to select a range, tap a day to select it all
- Share, favorite, delete (with undo), move or copy to an album, rename, slideshow,
  share without location, move to the Locked folder

**Viewer**
- Swipe between photos, pinch or double-tap to zoom, swipe down to close
- Built-in video player, motion photo playback, HDR for Ultra HDR photos and HDR video
- Details with camera settings and location
- Opens photos and videos from other apps ("Open with Gallery")

**Editor**
- Crop with aspect ratios, rotate, flip, straighten
- Exposure, brightness, contrast, highlights, shadows, saturation, warmth, tint, vignette
- 13 filters with live previews
- Pen, highlighter and text markup
- Hold to compare with the original; always saves a copy
- Trim videos and save any frame as a photo

**Cleanup**
- Swipe Cleanup: swipe right to keep, left to trash
- Duplicates, similar shots (keeps the sharpest), blurry photos, old screenshots,
  large videos and a storage breakdown, all analyzed on the phone

**Privacy**
- Locked folder protected by fingerprint or screen lock
- Share without location strips GPS data from the copy you send

**Extras**
- Home screen widget with a random photo
- Light, dark and Material You themes

## Build it yourself

Open the project in Android Studio, or run `./gradlew assembleRelease`. Without the
release signing key the APK is signed with your debug key.

Each push to `main` builds a signed APK on GitHub Actions and publishes it as a release.
The signing key lives in the repository's Actions secrets (`KEYSTORE_BASE64`,
`KEYSTORE_PASSWORD`), never in the code.
