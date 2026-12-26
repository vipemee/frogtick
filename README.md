# FrogTick

Shared lists (shopping, travel, sport) for Murena users. Sibling of HopMap: open source, no Google services, end-to-end encrypted. Early test version.

## Build
Needs JDK 17, Android SDK 37 and the `pond-kit` library checked out next to this folder.

    ./gradlew :core:test :app:testDebugUnitTest :app:assembleDebug

The screen tests run on a simulated Android.

## Layout
- `core/`: lists, merging, encrypted sync and export (plain Kotlin, tested)
- `app/`: the Android app
- `docs/DESIGN.md`: design and security limits
