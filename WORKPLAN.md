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
- [ ] GitHub repositories for frogtick and pond-kit (owner, ft7)
- [ ] CI release signing with a dedicated key; pre-release installable with Obtainium
- [ ] Owner tests on two phones
