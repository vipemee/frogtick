# FrogTick

Lists for shopping, travel or sport, alone or shared with a group of Murena users, end-to-end encrypted. No Google services, no ads, no trackers. A sibling of [HopMap](https://github.com/vipemee/hopmap).

**Early beta: not yet proven on real phones or a real Murena server. Do not rely on it alone for anything important.**

## Features
- Lists and templates; travel, shopping and sport templates provided, editable and restorable; a template is never required. Quantities are optional.
- Sections (aisles, "just before leaving"…) and a choice of sort order.
- Transfer an item to another list, for what was not found in this shop.
- Removals can be undone; deleted templates and items wait in a trash.
- Ticked items move down; "Untick all" makes a list reusable; any list can become a template.
- Items are remembered per category and suggested while you type; add your own, and tick some to make a list or a template.
- Groups: invite a Murena account, approve, compare safety numbers, exclude. Each list is private or shared with one group. Pull a screen down to get the latest changes.
- Works offline. Export and import everything as one readable [JSON file](docs/FORMAT.md), not encrypted.
- Templates and items can also be exchanged as [Markdown checklists](docs/FORMAT.md).
- English and French, light and dark.

## Install
Android 8 or later. Download the APK from [Releases](https://github.com/vipemee/frogtick/releases), or add `https://github.com/vipemee/frogtick` to [Obtainium](https://github.com/ImranR98/Obtainium) with "Include prereleases" turned on.

## Privacy and security
- Without an account the app makes no network connection.
- The server only stores encrypted content. It still sees member accounts, who a folder is shared with, addresses, file sizes and times.
- The Murena app password gives technical access to your whole account: Nextcloud cannot limit it to a folder. The app only ever uses its own `FrogTick` folder and the group folders shared with it.
- A group member can read and keep everything shared with the group.

Details and limits: [docs/DESIGN.md](docs/DESIGN.md), section 6.

## Build
Needs JDK 17, Android SDK 37 and [pond-kit](https://github.com/vipemee/pond-kit) cloned next to this folder.

    ./gradlew :core:test :app:testDebugUnitTest :app:assembleDebug

## Release
Set the version in `app/build.gradle.kts` and `WHATSNEW.md`, then push a tag such as `v0.1.0-beta1`: CI tests, signs and publishes a pre-release.

## Layout
- `core/`: lists, merging, encrypted sync, export (plain Kotlin)
- `app/`: the Android app
- `docs/DESIGN.md`: design

## License
[AGPL-3.0](LICENSE)
