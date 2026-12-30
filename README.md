# FrogTick

Lists for shopping, travel or sport, alone or shared with a group of Murena users. No Google services, no ads, no trackers. A sibling of [HopMap](https://github.com/vipemee/hopmap).

**Early beta: not yet proven on real phones or a real Murena server. Do not rely on it alone for anything important.**

## Features
- Lists and templates; travel, shopping and sport templates provided, editable and restorable; a template is never required. Quantities are optional, and belong to a list or a template, not to an item.
- Sections (aisles, "just before leaving"…) and a choice of sort order.
- Transfer an item to another list, for what was not found in this shop.
- Removals can be undone; deleted templates and items wait in a trash.
- Ticked items move down; "Untick all" makes a list reusable; any list can become a template.
- Lists to use again and again: "Keep this list" prevents deletion, "Remove all items" empties it.
- Items are remembered per category and suggested while you type; add your own, and tick some to make a list or a template.
- Groups: invite a Murena account, approve, compare safety numbers, exclude. Each list is private or shared with one group. Pull a screen down to get the latest changes.
- Works offline. Once signed in, lists, templates and items are saved in your own Murena space and come back on a new phone. Murena could technically read them there, see below.
- Templates are exported as [Markdown checklists](docs/FORMAT.md), one file each; such lists can be imported.
- Export and import everything as one readable [JSON file](docs/FORMAT.md) (advanced settings).
- English and French, light and dark.

## Install
Android 8 or later. Download the APK from [Releases](https://github.com/vipemee/frogtick/releases), or add `https://github.com/vipemee/frogtick` to [Obtainium](https://github.com/ImranR98/Obtainium) with "Include prereleases" turned on.

## Privacy and security
- Without an account the app makes no network connection.
- The server sees member accounts, who a folder is shared with, addresses, file sizes and times.
- The backup of each signed-in user, in their own Murena space (`FrogTick/backup`), is stored like any Murena file: **Murena could technically read it**. It holds their lists, templates and items, with a copy of the lists shared with a group. Other people never see it. Nothing is saved before the user has been told.
- So a list shared with a group can also be in the readable backup of every member who has 0.1.0-beta10 or later.
- The Murena app password gives technical access to your whole account: Nextcloud cannot limit it to a folder. The app only ever uses its own `FrogTick` folder and the group folders shared with it. This concerns your own phone and account: the members of a group never receive that password and can only reach the folder shared with the group.
- A group member can read and keep everything shared with the group.

Details and limits: [docs/DESIGN.md](docs/DESIGN.md), section 6.

## Build
Needs JDK 17, Android SDK 37 and [pond-kit](https://github.com/vipemee/pond-kit) cloned next to this folder.

    ./gradlew :core:test :app:testDebugUnitTest :app:assembleDebug

## Release
Set the version in `app/build.gradle.kts` and `WHATSNEW.md`, then push a tag such as `v0.1.0-beta1`: CI tests, signs and publishes a pre-release.

## Layout
- `core/`: lists, merging, sync, export (plain Kotlin)
- `app/`: the Android app
- `docs/DESIGN.md`: design

## License
[AGPL-3.0](LICENSE)
