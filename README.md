# Courier Allays

Turns allays into couriers that bring you items from your storage. No new blocks, items or menus. For Minecraft 26.3
with Fabric and Fabric API.

1. **Make a courier:** give an allay an empty bundle. Take the bundle back and it's a normal allay again.
2. **Show it your storage:** play a note block near your chests, barrels or shulker boxes while the courier is nearby.
3. **Ask for something:** give it one item. It searches your storage and brings you more, up to one stack.

- The courier doesn't know where things are: it opens containers in a random order until it has enough.
- Put a chest, barrel or shulker box on top of the note block, and it becomes a drop-off. The courier brings leftovers
  and dropped items there, and never takes anything out.
- With [Enhanced Copper Golems](https://github.com/JayWithABeanie/EnhancedCopperGolems), a copper golem can sort a
  copper chest on the note block into your storage.
- `config/courier_allays.json` sets how far from the note block you can be, and how far from it storage is found.

In multiplayer, the server and all players need the mod.

Download it from [CurseForge](https://www.curseforge.com/minecraft/mc-mods/courier-allays).

_In beta:_ please report what goes wrong on the [issues page](https://github.com/JayWithABeanie/CourierAllays/issues).
How it works inside: [docs/README.md](docs/README.md).
