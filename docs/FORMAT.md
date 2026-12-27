# File formats

Two files can be exported from Settings. **Neither is encrypted.**

| | Everything (JSON) | Templates and items (Markdown) |
|---|---|---|
| For | A copy, another phone, another FrogTick user | Notes and list apps |
| Holds | Lists with their ticks, templates, items, categories, trash | Templates and items |

# Everything (JSON)

A UTF-8 `.json` file: `"format": "FrogTick export"`, `"v": 1`, then `docs` (lists and templates), `items`, `itemTrash`, `purged` and `categories`.

- Each field of a list is `[value, time, phone]`: when it was last changed (milliseconds) and by which phone (a random number, made by FrogTick). This is what lets two copies merge: the latest change wins.
- Deleted lists and removed entries are in the file, marked as such, so that they do not come back when merging.
- Nothing about the Murena account, the groups or their keys, nor which lists are shared.

Import adds what is missing and merges what is on both sides. A list shared with a group on this phone is left as it is. The file is checked before anything is changed: format, version, ids, times, and size (32 MB by default, see Settings).

Up to 0.1.0-beta6 this export was encrypted (`.ftx`, starting with `FROGTICK1`). Such a file can still be imported, with its passphrase.

# Templates and items (Markdown)

A UTF-8 Markdown file (`.md`), made of checklists.

```markdown
# Travel

Category: Travel

- [ ] Socks × 3
- [ ] Passport

# Items: Shopping

Category: Shopping
Type: items

- Milk × 1 l
- Bread
```

- One `#` heading per template.
- A `##` heading under it is a section; lines before the first `##` have none.
- `Category:` is Shopping, Travel, Sport, Other or your own name (`Catégorie:` and the French names are read too). Without it: Other.
- A quantity follows ` × ` (space, multiplication sign, space).
- `Type: items` marks a section that fills the item library instead of making a template.

## Reading files from other apps

- Any bullet (`-`, `*`, `+`, `•`), numbered or checkbox list is read; ticks are ignored.
- A file without any list is read as one item per line.
- Without a heading, the template takes the file name.
- Each first-level heading that has entries becomes its own template; its sub-headings become sections.
- A file that only has lower-level headings gives one template per heading.
- When a file has lists, other text is ignored.

## What import does

It only adds. A private template with the same name and category receives the entries it lacks; nothing is removed or changed.
