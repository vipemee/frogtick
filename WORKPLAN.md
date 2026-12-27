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
- [x] pond-kit 0.2.1: the groups stay on the phone, encrypted, bound to the server and the account; the same account gets them back, another one neither sees nor touches them
- [x] Lists stay in their group while signed out, are marked as paused, and merge afterwards like offline changes
- [x] A server that shows nothing of the account is not taken for a deleted group
- [x] Data of beta8 is read as it is (test)
- [x] Words (English, French), documents, tests
- [ ] Tag pond-kit v0.2.1 before the release (after merging)
