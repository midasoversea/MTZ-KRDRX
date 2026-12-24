# MTZ-KRDRX Android

Android client baseline built with Kotlin, Jetpack Compose, minSdk 26, targetSdk 35.

## Current features
- Import local .mtz archives through Android Storage Access Framework.
- Copy imported files into app-private storage.
- Validate ZIP container readability before adding the file.
- List imported themes, show file size, and delete local copies.

## Not enabled yet
- Direct application through MIUI/HyperOS Theme Manager.
- Shizuku permission and shell integration.
- Live catalog connection and remote download.
- MTZ metadata parsing and preview extraction.

The apply action is intentionally informational until supported Theme Manager behavior is verified on physical devices. Shizuku shell access is not equivalent to root or Theme Manager authorization.

## Build
Run `gradle assembleDebug` with JDK 17 and Android SDK installed. GitHub Actions builds the debug APK on pushes to `android-app`.
