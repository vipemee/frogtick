# File formats

Two kinds of files can be exported from Settings, and one is saved in Murena.

| | Everything (JSON) | Template (Markdown) | Backup in Murena |
|---|---|---|---|
| For | A copy, another FrogTick user | Notes and list apps | A new phone, two phones of one account |
| Holds | Lists with their ticks, templates, items, categories, trash | One template a file | The same as "everything", and what merging needs |

# Everything (JSON)

A UTF-8 `.json` file: `"format": "FrogTick export"`, `"v": 1`, then `docs` (lists and templates), `items`, `itemTrash`, `purged` and `categories`.

- Each field of a list is `[value, time, phone]`: when it was last changed (milliseconds) and by which phone (a random number, made by FrogTick). This is what lets two copies merge: the latest change wins.
- Deleted lists and removed entries are in the file, marked as such, so that they do not come back when merging.
- `kept` is there only for a list that was marked "keep this list" at some time.
- Nothing about the Murena account, the groups or their keys, nor which lists are shared.

Import adds what is missing and merges what is on both sides. A list shared with a group on this phone is left as it is. The file is checked before anything is changed: format, version, ids, times, and size (32 MB by default, see Settings).

The exports of 0.1.0-beta6 and earlier (`.ftx`, starting with `FROGTICK1`) can still be imported, with their passphrase. Their layout is described in `core/Backup.kt`.

# Backup in Murena

`FrogTick/backup/frogtick-backup.json`: `"format": "FrogTick backup"`, `"v": 1`. Written by the app only; fields of a list are as above.

- `private`: each private list or template, with `since`, when it last went into a group or came out of one. `gone` in place of `doc`: deleted for good, at that time. Neither: it went into a group.
- `shared`: the copy of each list shared with a group, with nothing about the group. `gone`: deleted for the group.
- `edits`: what was changed in such a copy on a phone that is not in the group.
- `items`, `itemTrash`: each with the `time` of its last change. `itemsGone`: items deleted for good, by a digest of their name.
- `categories`: the user's own.

A file with another `v` is not touched. To go back to an earlier state, restore an earlier version of the file in Murena; the phones then add what they still have.

# Template (Markdown)

A UTF-8 Markdown file (`.md`), one for each template, named after it. Characters some systems refuse become `-`; a name already taken gets ` (2)`: no file is ever replaced.

```markdown
# Travel

Category: Travel

- [ ] Socks × 3
- [ ] Passport

## Just before leaving

- [ ] Phone charger
```

- The `#` heading is the name of the template.
- A `##` heading under it is a section; lines before the first `##` have none.
- `Category:` is Shopping, Travel, Sport, Other or your own name (`Catégorie:` and the French names are read too). Without it: Other.
- A quantity follows ` × ` (space, multiplication sign, space). Under `Type: items` it is left out: items have no quantity since 0.1.0-beta16. In the JSON files their `quantity` is still written, empty, for older versions, and ignored when read.

Up to 0.1.0-beta9 one file held all templates, then the items under headings with `Type: items`. Such files can still be imported, items included.

## Reading files from other apps

- Any bullet (`-`, `*`, `+`, `•`), numbered or checkbox list is read; ticks are ignored.
- A file without any list is read as one item per line.
- Without a heading, the template takes the file name.
- Each first-level heading that has entries becomes its own template; its sub-headings become sections.
- A file that only has lower-level headings gives one template per heading.
- When a file has lists, other text is ignored.

## What import does

It only adds. A private template with the same name and category receives the entries it lacks; nothing is removed or changed.
