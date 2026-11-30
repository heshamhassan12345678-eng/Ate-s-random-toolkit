# Image Overlay

Put any image from your phone on top of other apps, so you can use it as a drawing or tracing reference.

## Download

[ImageOverlay-Android-v1.5.1.apk](https://github.com/heshamhassan12345678-eng/Ate-s-random-toolkit/releases/download/image-overlay-android-v1.5.1/ImageOverlay-Android-v1.5.1.apk) (under 1 MB).
The source code is in [`source/`](source/).

## Features

**Overlay**
- Shows a picture from your device above any app
- Drag the image to move it, pinch to resize it
- Opacity slider to make the image see-through
- The toolbar stays the same size when you resize the image

**Drawing mode (touch-through)**
- The toolbar hides after 2 seconds without touching it
- After that, touches pass through the image, so you can draw in the app underneath
- A small corner grip stays on the image. Double-tap it to bring the toolbar back

**Image history**
- Every image you open is saved on the home screen, newest first
- Tap an image in the list to open it again

**Other**
- Follows your phone's light or dark theme
- A notification shows while the overlay is open, with a **Close preview** button

## Toolbar

| Button | What it does |
| --- | --- |
| `IMG` | Drag to move the whole overlay |
| `◐` + slider | Change the image opacity (0–100%) |
| `×` | Close the overlay |
| `↗` (corner grip) | Double-tap to show the toolbar again |

## How to use

1. Open **Image Overlay** and tap **+**
2. Pick an image
3. When Android asks, allow **Display over other apps**, then go back to the app
4. Move and resize the image where you want it
5. Wait 2 seconds and start drawing. Touches now go to the app under the image
6. To move or change the image again, double-tap the corner grip

## Requirements

- Android 8.0 or newer
- Permissions: **display over other apps**, and **notifications** for the "overlay is active" notification

## Good to know

- On Android 12 and newer, Android only lets touches pass through overlays that are under 80% opacity. Set the slider below 100% for drawing mode to work there (anything under 100% keeps the window at 79%)
- The corner grip still catches touches in its small area
- Some phones or secure apps (like banking apps) may still block overlays

## Building from source

1. Open the [`source`](source/) folder (the one with `settings.gradle.kts`) in Android Studio or Code on the Go
2. Run `./gradlew assembleRelease` (or `gradle :app:assembleDebug` in Code on the Go)
3. The APK is in `app/build/outputs/apk/release/` (or `debug/`)

Built with Android Gradle Plugin 9.5.0, Gradle 9.6.1, compile SDK 36.
GitHub Actions builds it automatically when the source changes.
