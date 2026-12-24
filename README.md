# DuoShell

iOS and your Android apps on one phone. DuoShell runs iOS inside an ordinary
Android app, without root, and can be the phone's default home screen.

DuoShell is a modified version of [iDroid](https://github.com/tiann/iDroid) (beta build b0020f9) by the iDroid
authors, changed in December 2026. The iDroid project did not make, test or endorse it.

![DuoShell Home](https://raw.githubusercontent.com/syedhaqanali1-star/Ios-android/screens/home-only-colour.png)

## Just the home screen

**DuoShell Home** (`DuoShell-Home-*.apk` in the [latest release](https://github.com/syedhaqanali1-star/Ios-android/releases/latest))
is the glass home screen without iOS. Nothing to set up or download, and it has no Internet permission.
It has a lock screen as well, which lies over the phone's own: a swipe up asks Android to unlock, with the PIN or
the finger as ever. Notifications show on it once they are allowed in Options > Lock screen.
After the last page is the App Library. Swipe down for the search, down on the right for the controls. The DuoShell
tile has the settings: icon styles (color, dark, clear, tinted), wallpapers or a photo, cards, the lock screen.
**DuoShell Desktop**, a second icon, is for Samsung DeX and other big screens: a bar on top, a dock that rises under
the pointer, all apps with a search. It opens by itself when DeX starts, where DuoShell Home
is the default home app, and lies over DeX's own desktop, which no app can replace.
Its source is in `home/`; `scripts/build-home.sh` builds it.

## Install DuoShell with iOS

1. Check that the phone can run it: Android 11 or later, 6 GB of memory (8 GB is better), 50 GB free,
   and a supported processor and GPU ([details](KNOWN-ISSUES.md)).
2. Download the APK from the [latest release](https://github.com/syedhaqanali1-star/Ios-android/releases/latest) and install it.
3. Open DuoShell and follow its setup. It downloads iOS (about 11 GB) from Apple's servers.
4. In Android's settings, choose DuoShell as the default home app.

## How it works

- **iOS** has its own Lock Screen, Home Screen, Control Center, notifications and Settings. Swipe inside
  the picture, not from the black strips at the top and bottom: those are Android's.
- **Home** always shows your Android apps, from an app and from iOS. **Options > Open iOS** opens iOS.
- **To keep the phone cool**, iOS sleeps when you leave it and shuts down after 3 minutes, and it draws
  60 frames a second. Options and Settings change both.
- **Leaving iOS or turning the screen off** locks it. Its Lock Screen has no passcode; Android's lock is the protection.
- Calls, texts and notifications of Android apps stay in Android.
- **Options** has the settings, the wallpaper, and a way back to your old home app.

## What was changed from iDroid

- The name, icon, startup animation, accent colour and Android package (`app.duoshell.run`).
- A home screen, `app/src/app/duoshell/run/HomeActivity.java`.
- iOS's Lock Screen and the strips for Android's gestures are on by default, and only the
  screen going off locks iOS.
- Updates are looked for in this repository.
- `scripts/build-duoshell.sh` and `.github/workflows/duoshell.yml` build it. The native parts come
  unchanged from that iDroid build; their source is in this repository.
- iDroid's own website, logo and workflows were removed. Its README is [here](docs/UPSTREAM-README.md).

## License

GNU GPL, version 3 or later ([LICENSE](LICENSE)). Copyright (C) 2026 the iDroid authors, and the
authors of the changes. No warranty. iOS is Apple's software under Apple's license; none of it is in
this repository. Not affiliated with Apple or Google. The iDroid name and picture belong to that
project ([TRADEMARKS.md](TRADEMARKS.md)).
