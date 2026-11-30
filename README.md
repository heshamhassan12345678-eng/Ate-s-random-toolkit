# Ate's random toolkit

Tools I made for fun, mostly for Android. They're probably too niche for most people, but feel free to try them.

| Tool | What it does | Runs on | Download |
| --- | --- | --- | --- |
| [Image Overlay](Image-Overlay/) | Puts an image on top of your other apps, as a drawing or tracing reference | Android 8+, Windows 10/11, Linux (untested) | [Android](https://github.com/heshamhassan12345678-eng/Ate-s-random-toolkit/releases/download/image-overlay-android-v1.5.1/ImageOverlay-Android-v1.5.1.apk) · [Windows](https://github.com/heshamhassan12345678-eng/Ate-s-random-toolkit/releases/download/image-overlay-desktop-v1.0/ImageOverlay-Windows-v1.0.exe) · [Linux](https://github.com/heshamhassan12345678-eng/Ate-s-random-toolkit/releases/download/image-overlay-desktop-v1.0/ImageOverlay-Linux-v1.0-x86_64.tar.gz) |
| [Accessibility Giver](Accessibility-Giver/) | Turns accessibility on for any app in one tap, using Shizuku | Android 8+ | [APK](https://github.com/heshamhassan12345678-eng/Ate-s-random-toolkit/releases/download/accessibility-giver-v1.1/AccessibilityGiver-v1.1.apk) |
| [Run As Admin](Run-As-Admin/) | "Run as administrator" for Android: a new app gets all its permissions in one popup, using Shizuku. Beta, untested | Android 11+ | [APK](https://github.com/heshamhassan12345678-eng/Ate-s-random-toolkit/releases/download/run-as-admin-v0.1/RunAsAdmin-v0.1.apk) |

Everything is also on the [Releases page](https://github.com/heshamhassan12345678-eng/Ate-s-random-toolkit/releases).
Each tool's folder has a README with how to install and use it.

## Installing the Android apps

The APKs are signed with the same key every time, so a new version installs over the old one.
If you installed one of these apps before December 2026 (from an APK that was in this repo), uninstall it once first.

## What's in this repo

```
Tool-Name/
  README.md     how to install and use it
  source/       the source code
```

Image Overlay has an `Android` folder, and a shared `Desktop-source` folder used by both `Windows` and `Linux`.

GitHub Actions builds each tool when its source changes on `main` and puts the result on the Releases page.
To rebuild everything at once, open **Actions**, pick **Build all** and press **Run workflow**.

## License

[MIT](LICENSE): do what you want with it, just keep the copyright notice.
