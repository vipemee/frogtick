# FrogTick - what's new

## 0.1.0-beta21 (2027-01-02)
- "Rename group", under "Account and groups": whoever made a group can change its name. The others get it at their next sync, whatever their version.

## 0.1.0-beta20 (2026-12-30)
- Inside a list, a tap anywhere on an item ticks or unticks it. Only a long press opens it, to change it, remove it or transfer it to another list. The Items page already worked this way.
- Inside a template there is nothing to tick: a tap does nothing, a long press changes the item.
- "Share with…" and "Stop sharing" are now in the long press on a list or a template, with rename and delete. They are gone from the menu inside it.
- The guided tour says so.
- Tested with unit and Robolectric tests only, never on a phone.

## 0.1.0-beta19 (2026-12-30)
- Lists you use again and again, such as one for each shop: "Keep this list", in the menu of a list, prevents its deletion until you untick it. The list is marked "kept".
- "Remove all items", in the same menu, empties a list in one go. Its name and its sharing stay, and Undo brings the items back.
- In a group, a list is kept for everyone, and any member can untick it. **Members who still have beta18 or older can still delete it**: update all phones.
- After you accept an invitation, the app no longer says that the group's creator has to approve you: nobody has anything to approve. It says "Joining the group…".
- The shared content comes sooner. While someone is invited, the creator's phone looks for their answer by itself: every 10 seconds with the app open, every minute or so with it closed, less often as time goes by (Android may delay this on a phone at rest). It then sends the content at once, and the new member's phone looks for it the same way.
- The creator's phone still has to be on and connected. Both phones need this version.
- Lists and templates: a long press on one renames or deletes it, as for the notes in LilyPad Notes. Both are gone from the menu inside a list or a template. The guided tour says so.
- Items: the search field also adds. Type a name: if it is not found, "+" beside the field (or the keyboard's Done key) adds it. Only the category and the subcategory are asked. The separate "Add an item" button is gone.
- Groups: on the Murena account of someone who was invited, the folder of the group is now in `FrogTick/`, no longer at the top of their files under a name like `1c90173f…`. Folders already there are moved at the next sync. If it is moved by hand, the app finds it again.
- Groups: each group has its own colour, and the group icon on lists and templates now has the colour of the group it is shared with. "Account and groups" shows the colour of each group; tap it to choose another of the eight.
- The colour is yours: it is kept on this phone, so another member may see another one.
- Leaving a group takes its folder out of your files at once.
- Two phones on the same Murena account: update both. One left on an earlier version no longer finds the folder and forgets the group.
- Tested with unit and Robolectric tests and a server in memory only, never on a phone nor on a real Murena account.

## 0.1.0-beta18 (2026-12-30)
- "Account and groups": under each group, "Shared with this group" names its lists and templates. A tap opens one.
- Someone who leaves a group no longer stays among its members. The others first see "has left the group" next to the name; the name goes, and the access with it, once the phone of the group's creator has synced. Every phone of the group needs this version; someone who left with an earlier one is removed by the creator with "Exclude".
- Leaving needs a network now, so that the others are told.
- Someone invited appears in the group at once, with what became of it: being sent, waiting for their answer, or why the server refused. "Cancel" takes the invitation back. An invitation no longer waits for a sync to end, and is not lost when the app is closed.
- The sign-in text and the guided tour say it plainly: the members of a group only reach the folder shared with that group, never the rest of your Murena account.
- Tested with unit and Robolectric tests only, never on a phone.

## 0.1.0-beta17 (2026-12-29)
- Items: while you type a search, the screen keeps the search and what it finds. The bottom bar and the signs at the top hide, and the buttons for the ticked items become a single one; they come back when the keyboard closes.
- Items: one "Add an item" button, just under the search, instead of one under each category. You choose the category and the subcategory there. After a search, the name is already filled in.
- Tested with unit and Robolectric tests only, never on a phone.

## 0.1.0-beta16 (2026-12-29)
- Lists and templates: what is shared with a group has the same group icon as in LilyPad Notes, instead of "shared with…".
- Lists: a badge shows how many items are left to tick, instead of "x of y ticked".
- Items have no quantity any more. You give it in a list or a template, also when making a template from ticked items. Usual quantities given to items before are dropped; those in lists and templates stay.
- "Import templates and items" is now in the main settings, no longer in the advanced ones.
- Tested with unit and Robolectric tests only, never on a phone.

## 0.1.0-beta15 (2026-12-28)
- "Account and groups" is the same screen as in HopMap and LilyPad Notes: the account first, with sign in and sign out (which moved up from the bottom), then the groups.
- Tested with unit and Robolectric tests only, never on a phone.

## 0.1.0-beta14 (2026-12-28)
- The account and group signs on the main screen have the size of HopMap's, and sit just under the title bar.
- Tested with unit and Robolectric tests only, never on a phone.

## 0.1.0-beta13 (2026-12-27)
- Shared text: a final "s" no longer makes a second entry ("oeuf" and "oeufs", "egg" and "eggs"). The entry already on the list keeps its name, and the quantities add up.
- Only that "s" is set aside: "pomme de terre" and "pommes de terre" are still two entries.
- Tested with unit and Robolectric tests only, never on a phone.

## 0.1.0-beta12 (2026-12-27)
- Share text to FrogTick from another app (such as a recipe's ingredients from LilyPad Notes): one line per entry, on an existing list or a new one.
- Quantities ("200 g", "3", "1 pincée") go in the quantity field. What is already on the list is not written twice: still to pick, the quantities add up; already ticked, it is wanted again in the new quantity.
- Nothing goes through a server.
- Tested with unit and Robolectric tests only, never on a phone.

## 0.1.0-beta11 (2026-12-27)
- Guided tour: shorter. The page about Android's permissions is gone, and the pages about privacy, groups and exports are simpler.
- Shorter texts at sign-in, at sign-out, before the first backup and in Settings.
- Only texts change: groups, backup, export and import work as before.

## 0.1.0-beta10 (2026-12-27)
- **Backup.** Once you are signed in to Murena, your lists, templates and items are saved in your own Murena space, with or without a group, and come back when you sign in on another phone. Two phones signed in to the same account hold the same private lists.
- **This backup is stored like your ordinary Murena files**: Murena could technically read it, including the copy it holds of the lists shared with a group. Other people never see your backup. Nothing is saved before the app has told you: when you sign in, or with a notice if you already were.
- **To members who still have beta9 or older:** your app says that Murena cannot read shared lists. Once another member has beta10, their own backup also holds a copy of the lists you share with them.
- On a phone that is not in the group, a shared list appears as "copy of a shared list". Changes made to it stay private.
- Two signs on the main screen, as in HopMap: signed in or not, in a group or not. Tap them to know more.
- Three-dot menu: guided tour and About.
- Settings: "Export templates" and "Restore templates"; the rest is under "Show advanced settings".
- "Export templates" writes one Markdown file for each template you choose, in a folder you choose, and never replaces a file. Items are no longer in it; earlier exports can still be imported, several files at once.
- Guided tour brought up to date.
- After leaving a group and joining it again, its lists are shown again.

## 0.1.0-beta9 (2026-12-27)
- Fixed: signing out lost your groups for good. They are now paused: sign in again to the same account on this phone and they come back, with their members, their lists and what changed meanwhile.
- While signed out, group lists stay usable and are marked "shared, paused". Your changes reach the group once you are back.
- Signing in to another account neither shows nor touches the groups of the first one.
- To leave a group for good, leave it (or delete it) before signing out. The keys of your groups stay on the phone while you are signed out.
- Fixed: a server that no longer shows your account's files is no longer taken for a deleted group.
- Groups already lost by signing out of beta8 or earlier cannot be recovered: create them again.

## 0.1.0-beta8 (2026-12-27)
- The account and groups screens now come from pond-kit 0.2.0, the library HopMap uses too. Your account, groups and lists are kept.
- Groups: you can invite your own account, to use a group on a second phone.
- Groups: after comparing the safety numbers, press "The numbers match": the members are marked verified, and you are warned if a number changes later.
- Fixed: a network failure while admitting or excluding someone could leave the group's phones unable to read each other. What could not be sent is now kept and sent again.
- Fixed: some group files were downloaded again at every sync.
- The invitation of a group you left is no longer offered; a new one is.
- An account whose sign-in name is not its user id on the server (an e-mail address, for example) can now use groups.
- Fixed: after signing in again without signing out, the former password was used until the app restarted.
- Signing out tells you when the server could not be reached to cancel the app password.

## 0.1.0-beta7 (2026-12-27)
- "Export everything" writes all your lists, templates and items to one readable file (JSON), in one step, without a passphrase. "Import everything" reads it in one step too.
- The exports of beta1 to beta6 can still be imported, with their passphrase.
- A wrong or damaged file is refused and changes nothing.
- Fixed: a list imported from a file could never be received from a group afterwards. Importing no longer changes lists shared with a group.
- The Markdown buttons for templates and items now say so.
- Pull any screen down from its top to get the latest changes of your groups. On the Groups screen it also looks for invitations.
- Items: the keyboard no longer closes when changes arrive while you search.

## 0.1.0-beta6 (2026-12-27)
- Fixed: invitations to a group never appeared on the invited phone.
- Groups: shows who is invited and has not accepted yet, and when no invitation was received.
- Settings: a journal for diagnosing problems, to save as a file or send to your own Murena (FrogTick/logs).
- Lists and templates: a more compact line to add an item, with a tag icon for the subcategory and a + button.
- The menu button at the top of a list is now visible on the dark bar.

## 0.1.0-beta5 (2026-12-26)
- Transfer an item from a list to another one, or to a new one (tap the item): for what was not found in this shop.

## 0.1.0-beta4 (2026-12-26)
- Items: long press to edit the name, subcategory, quantity and categories (an item can be in several).
- Items: search by name; add the ticked items to an existing list, without duplicates.
- Lists and templates: a subcategory can be given next to the item and quantity.
- "Section" is now called "Subcategory".

## 0.1.0-beta3 (2026-12-26)
- A guided tour at the first start (and from Settings): what the app does, the Murena account, privacy, sharing and export, and what each permission is for.
- Sections in a list or template (aisles such as Bakery, or "Just before leaving"), filled in for the provided templates and remembered per item.
- Choose how each list or template is sorted: by section, by section then A to Z, order added, or A to Z.
- Deleted templates and items go to a trash, from where they can be restored (button at the bottom of Templates and Items).
- Every removal can be undone for a few seconds (6 by default, see Settings).

## 0.1.0-beta2 (2026-12-26)
- The provided templates (travel, weekly shopping, sport bag) can now be edited, renamed and deleted.
- Settings, "Restore the provided templates" brings the originals back.
- Export and import templates and items as Markdown checklists, to exchange with other apps.
- Items: add items to any category, and tick some to make a list or a template from them.
- Optional quantities: next to "Add an item", and when creating a list from a template or from items.
- New icon: a frog peeking over a ticked list.
- They are written in the phone's language when first created; restoring rewrites them in the current one.

## 0.1.0-beta1 (2026-12-26, first beta)
- Lists and templates, with or without a starting template; travel, shopping and sport templates provided.
- Ticked items move down; "Untick all" makes a list reusable; any list can be saved as a template.
- Items are remembered per category and suggested while typing.
- Groups of Murena users: invite, approve, verify, exclude; share a list or template with one group.
- Export and import. English and French, light and dark.

Early test version: not yet tried on a real phone or a real Murena server.
