# FrogTick - workplan

No code before the owner approves `docs/DESIGN.md`.

## 0. Design
- [x] Brainstorm with the owner (2026-12-26)
- [x] Draft design doc and screen mock-ups (2026-12-26)
- [ ] Owner review (see checklist.md)
- [ ] Checks of DESIGN section 9

## 1. Shared library `pond-kit` (also touches HopMap: copy these items into hopmap/WORKPLAN.md when approved)
- [ ] Create the library; move MLS code
- [ ] Move storage client, stricter folder guard with tests
- [ ] Move sign-in, stored account/group data, group screens, theme, animal looks
- [ ] HopMap beta on the library; owner tests upgrade and groups (g1-g11) on the beta phone

## 2. FrogTick solo
- [ ] Project skeleton, theme, icon, English and French
- [ ] Encrypted local store: categories, items, templates, lists
- [ ] Screens: lists, list with ticking, new list, templates, items
- [ ] Built-in templates; encrypted export/import

## 3. FrogTick groups
- [ ] Group create, invite, join, verify (from the library)
- [ ] Share a list or template; change files, merge rules, snapshots (with tests)

## 4. First beta
- [ ] CI release signing with a dedicated key; pre-release installable with Obtainium
- [ ] Owner tests on two phones
