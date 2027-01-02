# FrogTick - workplan

Design approved by the owner on 2026-12-26 (`docs/DESIGN.md`). "[x]" means written and checked on the build PC, not tried on a phone.

## 0. Design
- [x] Brainstorm with the owner (2026-12-26)
- [x] Design doc and screen mock-ups (2026-12-26)
- [x] Owner review (2026-12-26)

## 1. Shared library `pond-kit`
- [x] Create the library: groups, storage client with stricter folder guard, sign-in, group management (with tests)
- [ ] Check it against a real Murena server (owner, checklist ft6)
- [ ] HopMap moves onto the library; HopMap beta; owner tests upgrade and groups (g1-g11)

## 2. FrogTick solo
- [x] Project, theme, icon, English and French
- [x] Local store: categories, items, templates, lists
- [x] Screens: lists, list with ticking, new list, templates, items
- [x] Built-in templates; export/import

## 3. FrogTick groups
- [x] Group create, invite, join, verify
- [x] Share a list or template; files and merge rules (with tests)

## 4. First beta
- [x] GitHub repositories for frogtick and pond-kit
- [x] CI release signing with a dedicated key; pre-release installable with Obtainium
- [ ] Owner tests on two phones

## 5. Plain export (owner, 2026-12-27)
Lists, templates and items are not sensitive: the full export is a plain file, with no passphrase.
- [x] Export everything as readable JSON, in one step; nothing about the account or the groups in it
- [x] Import it in one step, checked first: a wrong or damaged file changes nothing
- [x] Exports of beta1 to beta6 can still be imported, with their passphrase
- [x] An imported list does not hide or change the one a group shares
- [x] Words (English, French), guided tour, documents, tests

## 6. Pull down to refresh (owner, 2026-12-27)
Pulling any screen down from its top gets what the groups changed, as usual on Android. Not in the guided tour nor the sign-in page.
- [x] The gesture in the shared page helper, so on every screen; on Groups it also looks for invitations
- [x] The spinner lasts as long as the round it asked for, even while others are asked for; it stops when the screen is left
- [x] Not signed in, or no group: a short message, no network
- [x] A redraw keeps the scroll position, the search being typed and Undo
- [x] Words (English, French), documents, tests
- [x] The same in pond-kit's page helper and sync, for the shared Groups screen

## 7. Account and groups shared with HopMap (owner, 2026-12-27)
One code for both apps, in pond-kit 0.2.0, based on FrogTick's. HopMap's groups will be created again, not converted.
- [x] Move sign-in, account, group storage and background work from FrogTick to pond-kit
- [x] Move the sign-in and groups screens, their words (English, French), colours and animals
- [x] Hooks for the app: own rows in a group, own files and folders, joined, admitted, gone, signed out
- [x] Invite your own account (second phone); remember confirmed safety numbers and warn when one changes
- [x] A network failure while admitting or excluding loses nothing: what is left to send is kept and sent again, in order
- [x] Group messages that can never apply are downloaded once, not at every sync
- [x] Data of beta6 is read as it is (test)
- [x] Files under the account's user id, asked once: it can differ from the sign-in name
- [x] Beta7 (plain export, pull down to refresh) brought into this branch
- [x] Tag pond-kit v0.2.0 before the next FrogTick release (after merging)
- [x] HopMap moves onto it (in HopMap's workplan)

## 8. Signing out keeps the groups (owner's phone test, 2026-12-27)
Signing out and in again lost the groups for good. Signing out now pauses them; only leaving or deleting gives one up.
- [x] pond-kit 0.2.1: the groups stay on the phone, bound to the server and the account; the same account gets them back, another one neither sees nor touches them
- [x] Lists stay in their group while signed out, are marked as paused, and merge afterwards like offline changes
- [x] A server that shows nothing of the account is not taken for a deleted group
- [x] Data of beta8 is read as it is (test)
- [x] Words (English, French), documents, tests
- [x] Tag pond-kit v0.2.1 before the release (after merging)

## 9. Menu, simpler Settings, status icons, backup in Murena (owner, 2026-12-27)
Version 0.1.0-beta10. HopMap's main screen and settings are the model.
- [x] Three-dot menu with the guided tour and About (version and licence)
- [x] Settings: export and restore templates; everything else under "advanced"
- [x] Export templates: one Markdown file for each template chosen, never one for several; nothing overwritten, failures told
- [x] Status icons: signed in or not, in a group or not
- [x] Guided tour: one list per shop, what an account changes, who could read what
- [x] Backup in the user's own Murena: lists, templates and items, with a copy of the shared ones, stored like ordinary Murena files (owner's decision). A new phone gets them back
- [x] It merges like the groups, never replaces what it cannot read, and is written only if nobody changed it meanwhile
- [x] A notice before the first upload for those already signed in; a question before another account gets the lists
- [x] pond-kit 0.2.2: sync without a group, conditional writes, a check that a folder is the user's own and shared with nobody
- [x] Words (English, French), documents, tests
- [x] Also for the lists shared by another phone of the account: shown as a marked copy, replaced by the group's when the phone joins
- [x] Tag pond-kit v0.2.2 before the release (after merging)

## 10. Shorter guided tour and texts (owner, 2026-12-27)
Version 0.1.0-beta11. Texts only: groups, storage, backup, export and import do not change.
- [x] Guided tour: the page about Android's permissions and the second paragraph of "With your group" removed
- [x] No text of the app nor document says how data is protected; what a developer needs is in comments next to the code
- [x] Still said before anything is saved: the backup is stored like ordinary Murena files, and Murena could technically read it
- [x] A test on the words of the app, in both languages

## 11. Receive shared text (owner, 2026-12-27)
A recipe's ingredients sent from LilyPad Notes, or any text shared to FrogTick.
- [ ] Android share target (text/plain): one line per entry, quantities in the quantity field, existing or new list, no server
- [ ] What is already on the list is merged, not written twice (tests)
- [ ] A final "s" does not make another item when matching shared lines; the existing item keeps its name (owner, 2026-12-27) (built in 0.1.0-beta13)


## 12. Header signs exactly as in HopMap, closer to the title bar (owner, 2026-12-28)
The account and group signs and their rounded rectangle looked bigger than HopMap's. Version 0.1.0-beta14.
- [x] HopMap's sizes: pill 34 dp tall and 88 dp wide, radius 20 dp; dots of 22 dp, glyphs of 16 dp, 6 dp on each side of a sign
- [x] 4 dp between the title bar and the pill (owner's choice); account then group, no location sign
- [x] The place to tap stays larger than the drawing: 34 x 42 dp for each sign
- [x] Test on the measured sizes; owner device test (ft38)

## 13. One "Account and groups" screen for the three apps (owner, 2026-12-28)
Version 0.1.0-beta15, with pond-kit 0.5.0.
- [ ] The shared screen of pond-kit: account (sign in/out) first, then groups; its name comes from pond-kit (owner test ft39)
- [x] Tag pond-kit v0.5.0 before the release (after merging)

## 14. Cards of the lists, items without quantity, import in Settings (owner, 2026-12-29)
Version 0.1.0-beta16. Pond-kit does not change.
- [x] LilyPad Notes' group sign on what is shared, instead of "shared with"; the group's name is still read aloud
- [x] A badge with the number of entries left, instead of "x of y ticked"
- [x] No quantity on items; asked when making a list or a template. Files stay readable by older versions
- [x] "Import templates and items" in the main settings only
- [ ] Owner device test (ft42)

## 15. Items: room for the search results, one button to add (owner, 2026-12-29)
Version 0.1.0-beta17. Pond-kit does not change.
- [x] Keyboard open in Items: bottom bar, signs and explanation hidden, the ticked items on one line
- [x] "Add an item" once, under the search, with category (or a new one) and subcategory; filled in with the text searched
- [ ] Owner device test (ft43)

## Who reaches what (owner, 2026-12-29)
- [x] Sign-in text (pond-kit 0.5.1), guided tour and README: the members of a group only reach the folder shared with the group (branch `group-access-text`, on top of `list-cards`)

## 16. Groups: what is shared, and who left (owner, 2026-12-30)
Version 0.1.0-beta18, with pond-kit 0.6.0.
- [x] "Shared with this group": its lists and templates by name, a tap opens one
- [x] A member who leaves tells the others; the creator's phone takes the access away
- [ ] Owner device tests (ft44, ft45)

## 17. Joining a group without waiting (owner, 2026-12-30)
Version 0.1.0-beta19, with pond-kit 0.7.0, which contains 0.6.1 (branch `fast-join`).
The owner chose to keep the way keys are passed on (by the creator's phone, never through the server) and to make it faster.
- [x] No more "its creator has to approve you"
- [x] Both phones look for each other while someone is expected, also with the app closed; the lists are sent at once
- [x] Tag pond-kit v0.6.1 before the release
- [ ] Owner device test (ft49)

## 18. Items: add from the search field (owner, 2026-12-30)
Version 0.1.0-beta19 (branch `search-adds`).
- [x] "+" beside the search and the Done key add what is typed; no separate button, no second name field
- [ ] Owner device test (ft50)

## 19. Lists and templates: rename and delete by a long press (owner, 2026-12-30)
Version 0.1.0-beta19 (branch `long-press`).
- [x] A long press on a list or a template: rename, delete, as for the notes of LilyPad Notes; same questions and Undo as before
- [x] Both removed from the menu of an open list or template; guided tour updated in both languages; tests
- [ ] Owner device test (ft47)

## 20. Group folders out of the top of the files (owner, 2026-12-30)
Version 0.1.0-beta19, with pond-kit 0.7.0 (branch `tidy-group-folders`).
- [x] A member's group folder is moved into the app's folder, groups already joined included; found again when it was moved
- [x] Leaving a group gives the share back; the files of the group are never deleted by it
- [x] Tag pond-kit v0.7.0 before the release
- [ ] Owner device test (ft52)

## 21. Lists to keep and reuse (owner, 2026-12-28)
A shopping list for one shop is used again and again, without sharing or naming it anew. Version 0.1.0-beta19 (branch `keep-lists`).
- [x] "Keep this list" in the menu of a list: it cannot be deleted until this is switched off
- [ ] It travels with a shared list: kept for everyone in the group, and anyone in it can switch it off (built; to be confirmed by the owner)
- [x] "Remove all items" in the same menu: the list, its name and its sharing stay; asked first, and can be undone
- [x] Data, groups and backups of beta14 are read as they are; nothing is uploaded again just because of the update (tests)
- [x] Words (English, French), guided tour, documents, tests

## 22. Colour of each group (owner, 2026-12-30)
Version 0.1.0-beta19, with pond-kit 0.7.0 (branch `group-colors`).
- [x] Each group has its own colour on the phone, given automatically and changed under "Account and groups"
- [x] The group icon on lists and templates has the colour of the group that reaches them; read aloud, it names the group
- [x] pond-kit v0.7.0 tagged, `POND_KIT_REF` set
- [ ] Owner device test (ft48)

## 23. Tap to tick, long press for the rest (owner, 2026-12-30)
Version 0.1.0-beta20 (branch `tap-ticks`).
- [x] A tap anywhere on an item ticks or unticks it; only a long press edits it (in a template, a tap does nothing)
- [x] "Share with…" and "Stop sharing" in the long press on a list or a template, removed from the menu
- [x] Guided tour (English, French), documents, tests
- [ ] Owner device test (ft53)

## 24. Rename a group (owner, 2027-01-02)
With pond-kit 0.8.0 (branch `rename-group`), the same in HopMap and LilyPad Notes.
- [x] "Rename group" on the "Account and groups" screen, for the creator of the group; the name reaches every member, encrypted
- [x] pond-kit v0.8.0 tagged, for 0.1.0-beta21
- [ ] Owner device test (ft54)
