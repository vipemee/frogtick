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

## 5. Account and groups shared with HopMap (owner, 2026-12-27)
One code for both apps, in pond-kit 0.2.0, based on FrogTick's. HopMap's groups will be created again, not converted.
- [x] Move sign-in, account, group storage and background work from FrogTick to pond-kit
- [x] Move the sign-in and groups screens, their words (English, French), colours and animals
- [x] Hooks for the app: own rows in a group, own files and folders, joined, admitted, gone, signed out
- [x] Invite your own account (second phone); remember confirmed safety numbers and warn when one changes
- [x] A network failure while admitting or excluding loses nothing: what is left to send is kept and sent again, in order
- [x] Group messages that can never apply are downloaded once, not at every sync
- [x] Data of beta6 is read as it is (test)
- [ ] Tag pond-kit v0.2.0 before the next FrogTick release (after merging)
- [ ] HopMap moves onto it (in HopMap's workplan)
