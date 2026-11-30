# Run As Admin (beta)

"Run as administrator" for Android, using Shizuku

> **⚠️ Untested:** this hasn't been tested on a real phone yet. It builds, and the popup screens below were
> rendered from the app's code, but holding new apps on their first launch and granting permissions
> haven't been tried on a device. It might not work at all on some phones. Use it at your own risk.

the first time you open an app you just installed, it doesn't open straight away. the screen goes grey and you get asked:

![popup](screenshots/popup.png)

- **Yes**: the app gets every permission it asked for in one go
- **No, choose them**: a list of toggles, turn on what you want and press Grant

![choose](screenshots/choose.png)

anything you leave off is denied and marked as "don't ask again", so the app can't keep popping up permission requests. then the app opens.
press Back on the popup to cancel: the app stays closed and asks again next time.

what it can give
- normal permissions: camera, microphone, location (and all the time), notifications, photos and videos, files, contacts, calendar, phone, SMS, nearby devices, sensors...
- special permissions: display over other apps, all files access, install unknown apps, usage access, modify system settings, alarms...
- unrestricted battery, Do Not Disturb access, notification access, accessibility
- ADB-level permissions the app asks for (like WRITE_SECURE_SETTINGS)

how it works
- it hooks app launches the same way `adb shell am monitor` does, so a new app is held **before it runs at all**. it can't ask for anything before you choose
- permissions are given with `pm grant`, `appops` and `pm set-permission-flags`, all through Shizuku
- it only asks about apps installed after you set it up, and only on their first launch. updates don't ask again

it's made to be light
- plain Java, no AndroidX or Compose, the whole APK is about 60 KB
- in the background it only keeps a list of app names in memory and answers "can this app open?" with a lookup, so it uses no CPU between launches
- the popup is only built when it's needed and thrown away after
- if Shizuku stops, it stops too and frees its memory. when Shizuku starts again it turns itself back on

how to use
1. install and start Shizuku (wireless debugging or root). Sui on rooted phones works too
2. open Run As Admin and allow it in the Shizuku popup
3. the bottom of the screen should say "On". that's it, install an app and open it

after a reboot just start Shizuku again, you don't need to open this app

things it can't do
- deny internet access and other "normal" permissions, Android always gives those
- some phones (Xiaomi, OPPO, ...) add their own permission layers on top that shell can't change
- SMS and call log permissions can fail for sideloaded apps (Android restricts them)
- the main screen just says "still in beta, nothing is here" for now

version 0.1 beta (untested), needs Android 11+ and Shizuku 11+

## download

[RunAsAdmin-v0.1.apk](https://github.com/heshamhassan12345678-eng/Ate-s-random-toolkit/releases/download/run-as-admin-v0.1/RunAsAdmin-v0.1.apk) (about 60 KB), or see the [Releases page](https://github.com/heshamhassan12345678-eng/Ate-s-random-toolkit/releases)

## building from source

the code is in [`source/`](source/). open it in Android Studio, or run `./gradlew assembleRelease` in that folder.
the APK ends up in `app/build/outputs/apk/release/`. GitHub Actions builds it automatically when the source changes
