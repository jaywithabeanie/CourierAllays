# Courier Allays

Give an allay an empty bundle and it becomes your courier: show it one item, and it brings you more from your storage.

No new blocks, items or menus. It uses vanilla sounds and animations, so it feels like part of the game.

## How to use it

1. **Make a courier.** Give an allay an empty bundle. Take the bundle back and it's a normal allay again.
2. **Show it your storage.** Play a note block near your chests, barrels or shulker boxes while the courier is nearby.
3. **Ask for something.** Give it one item. It searches your storage and brings you more, up to one stack.

## Good to know

- **It has to search.** The courier doesn't know where things are, so it opens containers in a random order until it has enough.
- **It can tidy up.** Put a chest, barrel or shulker box on top of the note block and it becomes a drop-off. The courier brings leftovers and dropped items there, and never takes anything out.
- **It's yours.** Only its own player can link it and order from it.
- **It stays near home.** You have to be close enough to the note block, within 64 blocks unless you change it.
- **What it can't bring:** items that don't stack, such as tools and armour.

## Settings

In `config/courier_allays.json`, read again every time the world or server starts:

| Setting         | What it does                                                  | Default |
| --------------- | ------------------------------------------------------------- | ------- |
| `maxDistance`   | How many blocks you can be from the note block (at least 8)   | 64      |
| `storageRadius` | How far from the note block storage is found (1 to 16 blocks) | 8       |

## What you need

- Minecraft 26.3 with Fabric
- [Fabric API](https://www.curseforge.com/minecraft/mc-mods/fabric-api)
- In multiplayer, the server and all players need the mod.

## Beta

This mod is new, so please report anything that goes wrong on [GitHub](https://github.com/JayWithABeanie/CourierAllays/issues). The source code is there too, under the MIT license.

## Other mods by JayWithABeanie

[![Enhanced Copper Golems](https://raw.githubusercontent.com/JayWithABeanie/EnhancedCopperGolems/main/curseforge/banner.png)](https://www.curseforge.com/minecraft/mc-mods/enhanced-copper-golems)

Works well together: put a copper chest on the note block, and a copper golem sorts what the courier drops off there.
