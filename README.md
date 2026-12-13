# AddEnchats

Admin-only enchantment and armor-trim editor for Paper 1.21.11 / Java 25.

## Build
GitHub Actions builds on every push to `main` or via manual dispatch. Download the `AddEnchats-JAR` artifact.

## Commands
- `/adc` — open admin menu
- `/adc undo` — restore the previous held-item snapshot
- `/adc reload` — reload config
- `/adc help` — command help

Permission: `addenchats.admin` (OP by default).

## Features
- Unsafe enchantments and custom levels (1–1000)
- Enchantment editor and presets
- Full armor enchantment support
- Armor trim pattern/material selector
- Item rename, visual glint toggle, enchantment search and recent history
- One-step undo

Unsafe enchantments can be stored on incompatible items, but Minecraft may not apply every enchantment's gameplay effect to every item type. Undo snapshots are held in memory and reset after a server restart. History log is also written to the plugin data folder.
