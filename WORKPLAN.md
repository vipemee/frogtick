# FrogTick - workplan

Design approved by the owner on 2026-12-26 (`docs/DESIGN.md`). "[x]" means written and checked on the build PC, not tried on a phone.

## 0. Design
- [x] Brainstorm with the owner (2026-12-26)
- [x] Design doc and screen mock-ups (2026-12-26)
- [x] Owner review (2026-12-26)

## 1. Shared library `pond-kit`
- [x] Create the library: MLS, storage client with stricter folder guard, sign-in, group management (with tests)
- [ ] Check it against a real Murena server (owner, checklist ft6)
- [ ] HopMap moves onto the library; HopMap beta; owner tests upgrade and groups (g1-g11)

## 2. FrogTick solo
- [x] Project, theme, icon, English and French
- [x] Encrypted local store: categories, items, templates, lists
- [x] Screens: lists, list with ticking, new list, templates, items
- [x] Built-in templates; encrypted export/import

## 3. FrogTick groups
- [x] Group create, invite, join, verify
- [x] Share a list or template; encrypted files and merge rules (with tests)

## 4. First beta
- [x] GitHub repositories for frogtick and pond-kit
- [x] CI release signing with a dedicated key; pre-release installable with Obtainium
- [ ] Owner tests on two phones

## 5. Export without encryption (owner, 2026-12-27)
Lists, templates and items are not sensitive: the full export is a plain file, with no passphrase.
- [x] Export everything as readable JSON, in one step; nothing about the account or the groups in it
- [x] Import it in one step, checked first: a wrong or damaged file changes nothing
- [x] Encrypted exports of beta1 to beta6 can still be imported, with their passphrase
- [x] An imported list does not hide or change the one a group shares
- [x] Words (English, French), guided tour, documents, tests

## 6. Pull down to refresh (owner, 2026-12-27)
Pulling any screen down from its top gets what the groups changed, as usual on Android. Not in the guided tour nor the sign-in page.
- [x] The gesture in the shared page helper, so on every screen; on Groups it also looks for invitations
- [x] The spinner lasts as long as the round it asked for, even while others are asked for; it stops when the screen is left
- [x] Not signed in, or no group: a short message, no network
- [x] A redraw keeps the scroll position, the search being typed and Undo
- [x] Words (English, French), documents, tests
- [ ] The same in pond-kit's page helper and sync, for the shared Groups screen
