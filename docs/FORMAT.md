# Exchange format: templates and items

A UTF-8 Markdown file (`.md`), made of checklists. It is **not encrypted**. For a protected copy of everything, use the encrypted export.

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
