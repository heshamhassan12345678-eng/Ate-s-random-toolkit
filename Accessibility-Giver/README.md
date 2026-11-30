# Accessibility Giver

Gives apps accessibility permission in one click using Shizuku

what this tool does
- shows every installed app that has an accessibility service: app icon, app name and a round checkbox
- tap the checkbox to turn accessibility on or off for that app in one click
- batch select: long press an app (or tap Select), pick apps or tap All, then Grant or Revoke them all at once
- three tabs at the top: All apps, System apps and User apps
- asks before turning accessibility on or off for an app (you can turn this prompt off in Settings)
- every action is saved in the Actions tab and you can undo any of them, or tap Undo right after a change
- works for sideloaded apps too (skips Android's "Restricted setting" block)
- after Shizuku connects once, it keeps working even when Shizuku is stopped (it gives itself WRITE_SECURE_SETTINGS)

how to use
1. install and start Shizuku (wireless debugging or root)
2. open Accessibility Giver and tap Allow
3. tap the circles

no Shizuku? run this once from a computer instead:
```
adb shell pm grant com.accessibilitygiver android.permission.WRITE_SECURE_SETTINGS
```

version 1.1, needs Android 8.0+ and Shizuku 11+

## download

[AccessibilityGiver-v1.1.apk](https://github.com/heshamhassan12345678-eng/Ate-s-random-toolkit/releases/download/accessibility-giver-v1.1/AccessibilityGiver-v1.1.apk), or see the [Releases page](https://github.com/heshamhassan12345678-eng/Ate-s-random-toolkit/releases)

## how it works

Android keeps the turned-on accessibility services in two secure settings, `enabled_accessibility_services` and
`accessibility_enabled`. Normal apps can't change them, but the shell user can, and Shizuku lets this app run as the shell user.

1. when Shizuku connects, the app runs `pm grant com.accessibilitygiver android.permission.WRITE_SECURE_SETTINGS` once
2. after that it writes the settings itself, so toggles are instant and keep working even after Shizuku stops
3. if that grant fails, it runs `settings put secure ...` through Shizuku every time instead

## building from source

the code is in [`source/`](source/). open it in Android Studio, or run `./gradlew assembleRelease` in that folder.
the APK ends up in `app/build/outputs/apk/release/`. GitHub Actions builds it automatically when the source changes

| file | what it does |
| --- | --- |
| `UserService.kt` + `IUserService.aidl` | runs inside Shizuku with shell/root rights and runs `pm` / `settings` |
| `ShizukuManager.kt` | Shizuku status, asking for permission, connecting to the user service |
| `AccessibilityController.kt` | lists apps with accessibility services, reads and writes the secure settings |
| `MainViewModel.kt` | state, one-tap toggle, batch selection |
| `ui/AccessibilityGiverScreen.kt` | the screen: dark background, rounded cards, icon, name and round checkbox |
