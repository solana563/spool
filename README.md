# spool

An Android game launcher that prepares your phone for each game and restores your settings afterwards.

## Features

**Launcher**
- Detects installed games; other apps can be added by hand
- Play streak, hours played and last played for each game

**Boost**
- Per-game profiles: Competitive, Balanced, Battery Saver
- Render resolution and FPS cap overrides
- Do Not Disturb, call rejection, paused account sync
- Battery saver off, maximum refresh rate, cached apps cleared
- Wi-Fi and Bluetooth location scanning stopped
- Background apps blocked from the internet, with your own exceptions

**Network**
- Live ping, jitter and packet loss, with a 60 second history
- Router and internet latency shown separately, and Wi-Fi health
- DNS benchmark and Private DNS switching: Cloudflare, Google, Quad9, AdGuard or custom

## Requirements

| | Minimum |
|---|---|
| spool | Android 8 |
| Call rejection | Android 10 |
| Game performance modes | Android 12 and [Shizuku](https://shizuku.rikka.app/) |
| Resolution and FPS overrides | Android 13 and Shizuku |
| Background blocking with the system firewall | Android 13 and Shizuku |
| Background blocking with the local VPN | Android 8 |

No root is needed.

## Install

1. Open the **Actions** tab and select the latest **Build Spool APK** run.
2. Download the `spool-debug-apk` artifact and unzip it.
3. Install `app-debug.apk` on your phone.

## Setup

1. Open the **Setup** tab and grant the permissions you want.
2. For deep boost, install Shizuku, start it through Wireless debugging, then allow spool. Shizuku has to be started again after each reboot.
3. Long-press a game, or tap **TUNE**, to set its profile.
4. Optional: turn on **Block background internet** on the Boost tab.

## Build

Requires JDK 17, the Android SDK (API 35) and Gradle 8.9.

```sh
gradle testDebugUnitTest assembleDebug
```

## Permissions

| Permission | Used for |
|---|---|
| Internet, network and Wi-Fi state | Network monitor and DNS benchmark |
| Do Not Disturb access | Silencing notifications and calls |
| Call screening role, contacts | Rejecting calls (optional) |
| Usage access | Hours played (optional) |
| VPN | Blocking fallback (optional) |
| Notifications, foreground service | The active session and its End button |

spool has no analytics or accounts. The VPN is local: blocked traffic is dropped on the phone.

## Limitations

- spool cannot overclock the phone or raise a game's built-in FPS limit.
- DNS switching does not lower in-match ping.
- Android allows one VPN at a time, so the fallback stays off while another VPN is connected.
- Thermal throttling is left in place.
- If Shizuku stops during a session, start it and open spool to finish restoring. A reboot also clears firewall blocks.
