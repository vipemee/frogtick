# FrogTick - design (draft of 2026-12-26)

Status: **for owner review**. No app code exists. Lines marked **(proposed)** were not discussed yet.

## 1. Purpose and principles

Lists (shopping, travel, sport, ...) for one person or a group of Murena users. Sibling of HopMap.

- Open source, AGPLv3 (proposed, as HopMap). No Google services. F-Droid compatible dependencies only.
- End-to-end encrypted: the server stores only encrypted content.
- Works offline; the phone's copy is the working copy.
- Same coding rule as HopMap: every threshold, interval or timeout is a user setting, not a constant.

## 2. Decisions taken (owner, 2026-12-26)

| Topic | Decision |
|---|---|
| Name | FrogTick (HopList is used by a grocery app on Google Play) |
| Other Nextcloud files | One Murena account per person; normal sign-in plus folder guard, as HopMap |
| Sharing | Chosen per list or template: private, or shared with one group |
| Code reuse | Shared library with HopMap, from the start |
| First beta | Solo and group modes together |
| Languages | English and French, following the phone |

## 3. Data model

| Object | Fields |
|---|---|
| Category | id, name, icon. Built in: Shopping, Travel, Sport, Other (proposed). Users add more. |
| Item | id, name, category, default quantity. A personal library, never uploaded as a whole. |
| Template | id, name, category, entries (name, quantity), private or group |
| List | id, name, category, entries (id, name, quantity, checked), private or group |

Rules:
- Typing a new name in a list or template creates the item in that category's library.
- Suggestions while typing come from the same category only.
- A list made from a template is a **copy**: later changes to one do not change the other.
- Any list can be saved as a template (the ticks are dropped).
- Entries hold their own name, so a shared list reads correctly for someone who lacks the item.
- Names received in a shared list are added to the receiver's library.
- Names are compared ignoring case, accents and outer spaces.
- Templates are optional everywhere.

### Ticking
- Unticked entries on top, in the list's order. Ticked entries below, most recently ticked first (proposed).
- Unticking puts an entry back at its former place.
- "Untick all" makes a list reusable.

### Built-in templates (English and French)
Travel (socks, pants, ...), Weekly shopping, Sport bag (proposed). They are read-only; editing one makes your own copy (proposed).

## 4. Screens

See `../mockups/screens.html`. Bottom bar: **Lists**, **Templates**, **Items** (proposed). Group icon top right, as HopMap.

## 5. Visual identity

- HopMap's "Pond" colours, light and dark (`values/colors.xml`, `values-night/colors.xml`), 10 dp corners, dark top bar.
- Icon: HopMap's frog on its lily pad, plus a tick.
- Members: HopMap's eight animal looks (`AnimalStyles`), shown beside who added or ticked an entry.
- A small frog hop when an entry is ticked, off when the phone reduces animations (proposed).

## 6. Security

### 6.1 What the server sees
It cannot read list names, entries, categories, the group name. It **can** see: member accounts, which folder is shared with whom, network addresses, random file names, sizes, times and the number of files.

### 6.2 Sign-in and folder guard, the same rule for HopMap and FrogTick
One Murena account per person. Each app signs in (Login Flow v2) and keeps its own app password, which can be revoked alone in Murena's security settings. Each member only receives the shared group folder, which **the server** enforces.

The app password itself opens the **whole** account: Nextcloud cannot limit it to a folder. What keeps the app in its own folder is the app's folder guard. It protects against bugs, **not** against a stolen app password, a compromised phone or a tampered build. The owner accepted this on 2026-12-26, after comparing it with share links (server confinement, but anyone holding the link could delete files) and a second account per person (refused).

The guard is HopMap's, with the root folder as a parameter and one fix: HopMap accepts any 32-hex folder name as a group share; the shared guard accepts only the exact paths recorded for this app's own groups. Also: no redirect to another host or path, `MOVE` destinations checked, shares created only under `/FrogTick/`, a test for every refusal, and no other code making network requests to the account. Listing the shares received (to find invitations) returns the names of all of them: the app keeps only its own and logs none of the others.

### 6.3 Separation from HopMap
Separate app, app password, keys, root folder (`/FrogTick`), link scheme (`frogtick://join`) and MLS groups. Both apps use the same account; the guard keeps each in its own folder, and the other app's files are encrypted with keys it does not have.

### 6.4 On the phone
Database encrypted with an Android Keystore key; `allowBackup=false`; no list content in logs or notifications; no location, contacts or storage permission.

### 6.5 Limits to tell users
- A member can read, copy and keep everything shared with the group. Removing them only protects what is written afterwards.
- A member has write access to the group folder, so can delete or damage files. Phones keep their local copy and can write it again.
- A shared group key proves "written by a member", not by which one, unless each change is signed (see 9).

## 7. Modes and sync

**Solo:** no account, no network. Data is only on the phone, so an encrypted export/import file is needed to change phones (proposed).

**Group:** as HopMap. The creator signs in with their Murena account (Login Flow v2), the group folder is shared to each member's account, the creator approves join requests, and members check safety numbers. The invitation carries no password. Excluding a member removes their share and their key.

Folder layout (proposed):

```
FrogTick/<groupId>/
  config.bin                    group name, members (encrypted)
  keypackages/                  join requests
  mls/                          key agreement messages
  ops/<memberId>/<seq>.bin      changes, written only by that member
  snap/<memberId>.bin           that member's compacted state
```

- Each phone writes only its own files, so uploads never conflict.
- A change carries the object id, the field, a logical counter and the member id. For each field the highest counter wins (member id breaks ties). Deletions are kept as markers so a removed entry does not come back.
- Two people adding the same name to a list get one entry (proposed).
- A newcomer reads the snapshots, re-encrypted for the current key after each membership change.
- Sync when the app opens, every few seconds while a shared list is on screen, and periodically in the background (all settings). No push.

**Sharing and unsharing:** sharing a private list uploads it to the group. Making it private again removes it from the folder and leaves the others their last copy. Leaving a group keeps your copies as private lists (proposed).

## 8. Shared library

Proposed name `pond-kit`, its own repository, included by both apps as a git submodule with a Gradle composite build (works for F-Droid builds).

| Part | From HopMap | Work needed |
|---|---|---|
| MLS | `mls/` engine, models, safety numbers, join authentication | Move; small |
| Group management | `mls/GroupRepository.kt` | Remove location parts; root folder and link scheme as parameters |
| Storage client and guard | `webdav/WebDavClient.kt` | Parameters; stricter guard (6.2) |
| Sign-in | `auth/MurenaClient.kt`, `LoginFlowActivity.kt` | Move; add French |
| Stored account and group data | part of `auth/SecureStore.kt` (about 2,100 lines, mixed with location settings) | Split out; **must read HopMap's existing stored data unchanged** |
| Screens | account and group admin screens | Move with strings and layouts; add French |
| Look | theme, colours, `AnimalStyles` | Move |

Order:
1. Start from HopMap's latest released code.
2. Move one part at a time; HopMap's unit tests stay green.
3. Release a HopMap beta on the library and test sign-in, groups and upgrade on the beta phone, including the group tests g1-g11, never yet run.
4. Only then build FrogTick's group mode on it. Solo screens can be built in parallel.

## 9. To check before coding

1. **Keys for stored files.** MLS message keys are meant to be used once; files that are read again later need a key derived from the group (MLS exporter secret) with AES-256-GCM. Check that `mls-kmp` and HopMap's `MlsEngine` expose it.
2. Whether changes should be signed by their author (6.5).
3. Whether murena.io copes with many small files (speed, the free account's quota); how often to compact.
4. Group creator away: join approvals wait for their phone, as in HopMap.

## 10. Not in the first beta (proposed)

Aisle order, reminders, due dates, prices, photos, barcode scan, desktop viewer.
