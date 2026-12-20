# Aegis Device Care (Android)

A privacy-first Android device-care dashboard, implemented as a native Java app. The launcher currently offers a live connectivity-state check and safe links into Android's own storage and security settings. It requests only `ACCESS_NETWORK_STATE`; there is no broad storage, contacts, SMS, call-log, microphone, accessibility, or background-monitoring permission.

## Honest platform boundaries

A normal third-party Android app cannot silently clear another app's private cache, arbitrarily free RAM, scan/remove other apps, inspect or encrypt carrier calls/SMS, or prevent a compromised carrier/network from eavesdropping. Those actions are controlled by Android, the app owner, or the carrier. This app therefore provides settings shortcuts and plain-language guidance rather than presenting fake scans, claiming to find malware, or requesting sweeping access. For private conversations, use reputable end-to-end encrypted calling/messaging; for suspected malware use Android/Play Protect and uninstall only apps you recognize and choose to remove.

## Build

Requires JDK 17, Android SDK platform 34, and Gradle 8.x. From this directory:

```sh
gradle assembleDebug
```

Debug APK: `app/build/outputs/apk/debug/app-debug.apk`.

Release builds must use a privately managed signing key injected via `RELEASE_KEYSTORE_FILE`, `RELEASE_KEYSTORE_PASSWORD`, `RELEASE_KEY_ALIAS`, and `RELEASE_KEY_PASSWORD`; never commit a keystore or signing passwords. No release APK or GitHub release has been published from this workspace. The previous demo signing file has been removed from the build configuration; rotate it before any distribution if it was ever used.

## Project note

This module replaces the former Neon Racer launcher with Aegis Device Care. The unused game implementation remains in the tree but is no longer launched.
