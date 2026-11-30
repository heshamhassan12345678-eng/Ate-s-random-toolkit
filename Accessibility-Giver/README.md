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

the APK in this folder is built automatically by GitHub Actions from the source zip
