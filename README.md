# spool

Android game launcher with per-game performance boosting. Android 8+ (game mode needs 12+, resolution/FPS need 13+).

## Get the APK
1. Put the contents of this folder at the root of a new GitHub repo (include the hidden `.github` folder).
2. Open the **Actions** tab, wait for "Build Spool APK" to finish.
3. Download the `spool-debug-apk` artifact, unzip it and install `app-debug.apk`.

Or open the folder in Android Studio and press Run.

## First run
Open the **Setup** tab. Install [Shizuku](https://shizuku.rikka.app/) for deep boost.
Long-press a game (or tap TUNE) for its resolution and FPS settings.

## What it can and can't do
| Feature | How | Needs |
|---|---|---|
| Silence calls and notifications | Do Not Disturb | permission |
| Reject calls | Call screening role | Android 10+ |
| Pause sync | master sync toggle | - |
| Battery saver off | `settings put global low_power 0` | Shizuku |
| Max refresh rate | peak/min refresh settings (some OEMs ignore these) | Shizuku |
| Clear cached apps | `am kill-all` | Shizuku |
| Performance mode, render scale, FPS cap | `cmd game` | Shizuku, Android 12/13+ |
| Stop scanning (ping spikes) | global scan settings | Shizuku |

Not possible without root: overclocking, raising a game's built-in FPS limit, improving your network's actual latency.
Thermal throttling is deliberately left alone, to protect the phone and battery.
Settings are saved before a boost and restored afterwards. If Shizuku stopped (e.g. reboot), start it and open spool to finish restoring.
