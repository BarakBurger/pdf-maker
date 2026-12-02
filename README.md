# PDF Maker

An Android app that turns photos into a PDF. Pick images from the gallery or shoot
them with the camera, order them, build a one-photo-per-page PDF and share it.

## What it does

- **Gallery**: the system photo picker, multi select. No storage permission is needed,
  because the picker hands back only the images you chose.
- **Camera**: a normal capture intent, so the device camera app does the work. The shot
  is written straight into the app's own storage. No CAMERA permission is needed.
- **Order**: tap a page to move it earlier or later, or remove it. The badge on each
  thumbnail is the page number it will get.
- **Create PDF**: A4 pages (595 x 842 pt), one photo per page, 24 pt margins. Page
  orientation follows the photo, so a landscape shot gets a landscape page. EXIF
  orientation is applied, so photos taken sideways come out upright.
- **Share, Open, Save as**: share through the normal chooser, open in a PDF viewer, or
  save a copy anywhere with the system file picker.

The app asks for **no runtime permissions at all** and declares none in the manifest.

## Requirements

Android 8.0 (API 26) or newer.

## Build

There is no Gradle and there are no third party dependencies. The PDF is produced by
Android's own `android.graphics.pdf.PdfDocument`, and files are handed to other apps by
`FilesProvider`, a small content provider in place of androidx's FileProvider.

```bash
./build.sh                 # build build/pdf-maker.apk
./build.sh <device-serial> # build, install and launch on that device
```

`build.sh` uses the SDK at `$ANDROID_HOME` (default `~/Library/Android/sdk`), build tools
37.0.0 and the debug keystore at `~/.android/debug.keystore`. The pipeline is
aapt2 -> javac -> d8 -> zipalign -> apksigner.

`DEBUGGABLE=1 ./build.sh <serial>` marks the APK debuggable so `adb run-as` can read the
app's private files while testing. Leave it unset for anything you hand over.

## Layout

```
AndroidManifest.xml
build.sh
res/                       layouts, vector icons, colours, theme
src/com/barakburger/pdfmaker/
    MainActivity.java      screen, picking, ordering, sharing
    PdfBuilder.java        photos -> PDF pages
    Images.java            decoding and EXIF orientation
    FilesProvider.java     content:// URIs for other apps
    PageAdapter.java       the thumbnail grid
    Page.java              one queued page
```
