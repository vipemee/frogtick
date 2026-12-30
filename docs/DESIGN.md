# FrogTick - design (2026-12-26)

Status: **approved by the owner on 2026-12-26** and written in 0.1.0-beta1-dev1; not yet tried on a phone or a real Murena server. Lines marked (proposed) were approved with the rest.

## 1. Purpose and principles

Lists (shopping, travel, sport, ...) for one person or a group of Murena users. Sibling of HopMap.

- Open source, AGPLv3 (proposed, as HopMap). No Google services. F-Droid compatible dependencies only.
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
| Item | id, name, category, usual subcategory. No quantity (owner, 2026-12-29). A personal library, never shared with a group as a whole. |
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

### Keeping a list (owner, 2026-12-28)
- "Keep this list" protects a list from deletion until it is switched off. Lists only: deleted templates wait in the trash.
- It is a field of the list like its name, so it holds for the whole group, and any member can switch it off. It guards against mistakes, not against a member: versions before 0.1.0-beta15 ignore it, and a deletion made before a phone learns of it still applies.
- It does not prevent making the list private again, nor deleting the copy of a list shared by another phone of the account.
- "Remove all items" empties a list, ticked or not. What someone else adds meanwhile stays.

### Built-in templates (English and French)
Travel, Weekly shopping, Sport bag. Ordinary templates, created on first start in the phone's language: they can be edited, renamed and deleted, and Settings restores the originals (owner, 2026-12-26). Sharing one shares a copy, so restoring never changes what a group sees.

## 4. Screens

Items (owner, 2026-12-26): long press to edit (several categories = the same name in each), search by name, add ticked items to an existing list without duplicates. Since beta17 (owner, 2026-12-29): an item is added once, with its category and subcategory, instead of under each category (owner, 2026-12-30: from the search field itself, with "+" or Done, no other name field); while the keyboard is open only the search and its results stay, with one line for the ticked items.

Lists and templates (owner, 2026-12-30): a long press shares (or stops sharing), renames or deletes one; the menu of an open one holds none of these. On an item, a tap ticks or unticks, and only a long press edits (in a template, a tap does nothing).

Added on 2026-12-26 (owner): sections inside a list or template with a choice of sort order (per phone); a trash for templates and items, and Undo after every removal (delay in Settings); a guided tour at the first start, as HopMap.

Since beta10 (owner, 2026-12-27): under the bar, two signs as in HopMap, signed in or not, in a group or not; a tap says it in words. The three-dot menu holds the guided tour and About. Settings show the templates, with the import of Markdown lists (since beta16); the rest is under "advanced".

Since beta16 (owner, 2026-12-29): a card shows the group sign of LilyPad Notes when it is shared, and on a list a badge with the number of entries left to tick.

See `../mockups/screens.html`. Bottom bar: **Lists**, **Templates**, **Items** (proposed). Group icon top right, as HopMap.

## 5. Visual identity

- HopMap's "Pond" colours, light and dark (`values/colors.xml`, `values-night/colors.xml`), 10 dp corners, dark top bar.
- Icon: its own frog, peeking over a ticked list, lime on blue-teal: the same family as HopMap, not to be confused with it (owner, 2026-12-26).
- Members: HopMap's eight animal looks (`AnimalStyles`), shown beside who added or ticked an entry.
- A small frog hop when an entry is ticked, off when the phone reduces animations (proposed).

## 6. Security

### 6.1 What the server sees
In the backup (7.1) it could read the lists, templates and items of each signed-in user, **including their copy of the lists shared with a group**. It also sees: member accounts, which folder is shared with whom, network addresses, random file names, sizes, times and the number of files.

### 6.2 Sign-in and folder guard, the same rule for HopMap and FrogTick
One Murena account per person. Each app signs in (Login Flow v2) and keeps its own app password, which can be revoked alone in Murena's security settings. Each member only receives the shared group folder, which **the server** enforces.

The app password itself opens the **whole** account: Nextcloud cannot limit it to a folder. What keeps the app in its own folder is the app's folder guard. It protects against bugs, **not** against a stolen app password, a compromised phone or a tampered build. The owner accepted this on 2026-12-26, after comparing it with share links (server confinement, but anyone holding the link could delete files) and a second account per person (refused).

The guard is HopMap's, with the root folder as a parameter and one fix: HopMap accepts any 32-hex folder name as a group share; the shared guard accepts only the exact paths recorded for this app's own groups. Also: no redirect to another host or path, `MOVE` destinations checked, shares created only under `/FrogTick/`, a test for every refusal, and no other code making network requests to the account. Listing the shares received (to find invitations) returns the names of all of them: the app keeps only its own and logs none of the others.

### 6.3 Separation from HopMap
Separate app, app password, keys, root folder (`/FrogTick`), link scheme (`frogtick://join`) and groups. Both apps use the same account; the guard keeps each in its own folder.

### 6.4 On the phone
`allowBackup=false`; no list content in logs or notifications; no location, contacts or storage permission. The full export (section 7) holds no account, app password, group name, group id or key.

The backup in Murena (7.1) holds none of these either.

**After signing out, the keys of the groups stay on the phone**, with the server and the account they belong to. The app password is revoked and deleted, so nothing of the group can be fetched until the same account signs in again. Someone who can open the unlocked phone sees the group lists it already had, as before. Leaving a group, or removing the app, deletes its keys.

### 6.5 Limits to tell users
- A member can read, copy and keep everything shared with the group. Removing them only protects what is written afterwards.
- A member has write access to the group folder, so can delete or damage files. Phones keep their local copy and can write it again.
- Each member's own backup holds a readable copy of the shared lists. Members who still have beta9 or older were not told so by their app.
- A shared group key proves "written by a member", not by which one, unless each change is signed (see 9).

## 7. Modes and sync

**Without an account:** no network. Data is only on the phone, so a full export file is needed to change phones. It is plain JSON, without a passphrase: lists, templates and items are not sensitive and are meant to be passed on (owner, 2026-12-27). See `FORMAT.md`.

**Group:** as HopMap. The creator signs in with their Murena account (Login Flow v2), the group folder is shared to each member's account, the creator approves join requests, and members check safety numbers. The invitation carries no password. Excluding a member removes their share and their key.

Folder layout:

```
FrogTick/<groupId>/
  config.bin                       group name, members
  keypackages/                     join requests
  objects/<docId>/<memberId>.bin   one member's version of one list or template
```

- Each phone writes only its own files, so uploads never conflict. A file holds the whole list, so there is no change log to compact.
- The full layout of the folder and of its files is described in the code (`core/ListSync.kt`).
- Every field carries the time and the phone of its last change; the latest wins. Removed entries are kept as markers so they do not come back.
- Two people adding the same name to a list get one entry.
- After a membership change each phone writes its files again with the new key.
- Sync when the app opens, while a shared list is on screen, and periodically in the background (all settings). Pulling any screen down syncs at once (owner, 2026-12-27), except the guided tour and the sign-in page. No push.

**Sharing and unsharing:** sharing a private list uploads it to the group. Making it private again leaves the others their last copy (the files stay, marked as withdrawn). Deleting a shared list deletes it for everyone. Leaving a group keeps your copies as private lists.

**Signing out:** pauses the groups, does not leave them (owner, 2026-12-27). Their lists stay usable and keep their group; when the same account signs in again, both sides merge as after a time without network. The account is recognised by its server and its user id, not only by the name typed. A list of a paused group never goes to the groups of another account.

**Importing and groups:** an import never changes a list shared with a group on this phone. An imported list is private. If a group then shares the same list, the shared one takes its place; a private copy is kept only when it holds something the shared one does not. Sharing an imported list shares a copy with an id of its own, so that the phone it came from can receive it.

### 7.1 Backup in the user's own Murena (owner, 2026-12-27)

`FrogTick/backup/frogtick-backup.json`, once signed in, with or without a group. Stored like any Murena file, so Murena could technically read it, by the owner's decision: a new phone gets everything back with the sign-in alone, no code to keep. Format in `FORMAT.md`; code in `core/Saved.kt` and `MurenaBackup.kt`.

- **Content.** Private lists and templates, items, trash, own categories, and a copy of the lists shared with a group. No account, e-mail address, group, member or key. Times of change carry the random number of the phone that made them, also those of other members in a shared list.
- **When.** A few seconds after a change (a setting), at each sync, when a screen is pulled down. Signed out: nothing. The file is only read when its version changed, only written when something is new.
- **Merging.** As in a group: the latest change of each field wins. Items carry the time of their last change since beta10. So two phones of one account hold the same private lists. A phone reads first, then writes, so a new one never empties the backup. With equal times (the provided templates) each side keeps its own.
- **Never destroyed.** The file is replaced only in the version that was read (`If-Match`, else `If-None-Match: *`); after a conflict it is read again. A damaged file, or one of a newer version, is left alone and the user is told. A server error, or a server that shows nothing of the account, is not an empty backup.
- **The folder.** `backup` can never be a group folder (those are named with 32 hex digits), and the app refuses to share it. Before each read and write the app checks that `FrogTick`, `backup` and the file belong to the user and are shared with nobody: someone could have sent them a folder named `FrogTick`.
- **Deleted for good.** What leaves the trash leaves the file too, words included. Murena keeps earlier versions of files, and its own trash, for a while: a list deleted there can still be readable in them.

**Copies of shared lists.** The group stays the reference. A phone in the group writes the copy and never reads it. A phone of the same account that is not in the group shows it as "copy of a shared list": it follows the group's list, can be changed, and its changes stay private. They are kept apart in the file, so they never pass for the group's. Deleting a copy only concerns that phone.

- *The phone joins the group and gets the list:* it takes the place of the copy. If the copy had been changed, those changes stay as an ordinary private list next to it; nothing goes to the group by itself.
- *Shared by my other phone:* the private list becomes such a copy here, offline changes included.
- *Private again* (withdrawn, group left or deleted, excluded): the phone keeps its list as before, now private; it is one list on all phones of the account, with the changes made to the copies. A phone that stays in the group keeps the group's list.
- *Deleted for the group:* copies go too, unless they were changed.

**Telling the user.** The sign-in text says it. Whoever was already signed in when beta10 arrives gets a notice, and nothing is read or sent before the answer; "Not now" can be changed by tapping the account sign. When the lists were last saved in another account, the app asks before mixing them with those of the new one. Lists of the other account's groups are left out.

## 8. Shared library

`pond-kit`, its own repository next to this one, included as a Gradle composite build. It holds the group engine, join authentication, safety numbers, the storage client with the stricter guard (6.2), Murena sign-in and group management. Since 0.2.0 it also holds what the apps show and keep of them: the account, the groups and their storage, the background work, the sign-in and groups screens with their words, theme, colours and animals.

FrogTick keeps the lists and their sync, which plug into it (`State` in `App.kt`). It replaces a few of the library's sentences by defining the same names in its own `strings.xml`.

HopMap uses it since its version 0.1.0-beta43.

## 9. Open points

1. Changes are not signed by their author: the group key proves "written by a member", not by which one (6.5).
2. Whether murena.io copes with the files (speed, free account quota): to measure in real use.
3. Group creator away: join approvals wait for their phone, as in HopMap.

## 10. Not in the first beta (proposed)

Aisle order, reminders, due dates, prices, photos, barcode scan, desktop viewer.
