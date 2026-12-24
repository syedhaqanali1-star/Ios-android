# Guest Home

A tiny Android home app that opens [iDroid](https://github.com/tiann/iDroid). Not part of the iDroid project.

- **Home once:** opens iDroid.
- **Home twice within 2 seconds:** shows your Android apps.
- **Long-press an app in the list:** its shortcuts (including iDroid's Settings) and App info.

## Get the APK

Open [the latest release](https://github.com/syedhaqanali1-star/Ios-android/releases/latest) on your phone and download `guest-home.apk`.
GitHub builds a new one each time the code on `main` changes.

Each GitHub build has a new signing key, so uninstall the old version before installing a new one.

## Build it on a computer

With a JDK, `zip` and the Android SDK (platform 35, build-tools 35.0.0): `sh build.sh`

## Turn it on

1. Install and set up iDroid first, and check that iOS boots.
2. Open **Guest Home**, tap **Change home app**, and choose **Guest Home**.

## Undo it

Press Home twice, tap **Change home app**, and pick your old launcher. Uninstalling Guest Home also works.
