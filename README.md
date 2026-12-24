# DuoShell

iOS and your Android apps on one phone, one Home press apart. DuoShell runs iOS inside an ordinary
Android app, without root, and can be the phone's default home screen.

DuoShell is a modified version of [iDroid](https://github.com/tiann/iDroid) 0.12.0 by the iDroid
authors, changed in December 2026. The iDroid project did not make, test or endorse it.

![The app screen](https://raw.githubusercontent.com/syedhaqanali1-star/Ios-android/screens/home.png)

## Install

1. Check that the phone can run it: Android 11 or later, 6 GB of memory (8 GB is better), 50 GB free,
   and a supported processor and GPU ([details](KNOWN-ISSUES.md)).
2. Download the APK from the [latest release](https://github.com/syedhaqanali1-star/Ios-android/releases/latest) and install it.
3. Open DuoShell and follow its setup. It downloads iOS (about 11 GB) from Apple's servers.
4. In Android's settings, choose DuoShell as the default home app.

## The Home button

- From an Android app or the app screen, Home opens iOS.
- From iOS, Home shows the app screen: clock, search, your Android apps, and a dock.
- After the phone restarts, the first Home opens iOS.
- The ⋮ menu has DuoShell's settings, the wallpaper, and a choice to have Home always show the app screen.

To go back to your old home screen: ⋮ > Change home app.

## What was changed from iDroid

- The name, icon, startup animation, accent colour and Android package (`app.duoshell.run`).
- A home screen, `app/src/app/duoshell/run/HomeActivity.java`.
- Updates are looked for in this repository.
- `scripts/build-duoshell.sh` and `.github/workflows/duoshell.yml` build it. The native parts come
  unchanged from iDroid's 0.12.0 release; their source is in this repository.
- iDroid's own website, logo and workflows were removed. Its README is [here](docs/UPSTREAM-README.md).

## License

GNU GPL, version 3 or later ([LICENSE](LICENSE)). Copyright (C) 2026 the iDroid authors, and the
authors of the changes. No warranty. iOS is Apple's software under Apple's license; none of it is in
this repository. Not affiliated with Apple or Google. The iDroid name and picture belong to that
project ([TRADEMARKS.md](TRADEMARKS.md)).
