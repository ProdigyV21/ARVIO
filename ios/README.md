# ARVIO for iPhone and iPad

The same app as on Android phones and tablets, from the same sources. The Kotlin code in `app/src/main` and
`app/src/sideload` is compiled for iOS with Kotlin/Native and Compose Multiplatform; there is no second copy of the
screens, the data layer or the texts. A change to the Android app is a change to this one.

## How it fits together

| Folder | What it is |
|---|---|
| `compat/` | The Android, Java, OkHttp, Gson, Hilt, Media3 and other names the app uses, made for iOS |
| `tools/prepare.py` | Makes the Android sources ready: Gson models, Retrofit services, the Hilt graph, `R` and `BuildConfig`, texts and pictures |
| `tools/patches.py` | The few places where an Android line has to read differently |
| `tools/exclude.txt` | Android files that have no use on iOS, with the reason |
| `overrides/` | Files that replace the Android one with the same path |
| `core/` | The app itself: what `prepare.py` made |
| `shell/` | The small part that Swift sees: start, links, foreground and background |
| `app/` | The Xcode project (made by XcodeGen) and the engines in Swift: mpv, FFmpeg, TDLib, sherpa-onnx, picture in picture |
| `ci/` | Build and test scripts |

Three rules keep both apps the same:

1. Fix things in the Android sources when the fix is right for both.
2. A missing Android or library name goes in `compat/`, with the behaviour it has on Android.
3. An override or patch is the last resort; the reason goes next to it.

## Build

On a Mac with Xcode, JDK 21, Gradle 8.14, and `brew install xcodegen`:

```bash
cd ios
bash ci/player.sh                                   # once: mpv and FFmpeg
gradle :shell:linkReleaseFrameworkIosArm64
bash ci/app.sh iphoneos iosArm64/releaseFramework Release    # build/out/ARVIO.ipa
```

Without a Mac, the workflow *iPhone and iPad app* does it on branches `ios/**`. The commit message picks the work:

- nothing: compile the sources
- `[app]`: the app for device (`ARVIO.ipa`) and simulator, and a walk through the simulator app with pictures
- `[device]`: only the app for device
- `[sim]`: only the simulator, with the same walk; `[walk]`: only the walk, through the newest simulator build
- `[test]`: the unit tests of the Android app, run on iOS

After a merge to `main`, *iPhone and iPad app still compiles* (`ios-main.yml`) tells when an Android change doesn't compile here.

## Install

The IPA is not signed. It goes on an iPhone or iPad (iOS 16 or newer) with SideStore, AltStore or Sideloadly and your
own Apple account. With a free Apple account the app has to be refreshed every 7 days; SideStore and AltStore do that by
themselves. Both also install and update ARVIO from one address:
`https://raw.githubusercontent.com/ProdigyV21/ARVIO/main/ios/source.json`.

## Release

1. Push the release commit to a branch `ios/release` with `[device]` in its message and take `ARVIO.ipa` from the artifact
   `arvio-device`. Only that build holds the keys for the account, TMDB, Trakt and MDBList.
2. Put it in the same GitHub release as the APK, named `ARVIO-v<version>.ipa`. The app looks there for its updates.
3. `python3 ios/tools/source.py ARVIO.ipa v<version> ARVIO-v<version>.ipa`, and commit `ios/source.json`.

## What iOS does not allow

- Android extensions in `.cs3` form and installing APK files; "External player" opens Infuse, VLC or VidHub
- Notifications that stay while something runs; progress shows in the app instead
- Work in the background for as long as Android allows it: iOS decides when an app that isn't playing may go on
