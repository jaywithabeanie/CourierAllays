# Courier Allays

A Fabric mod for Minecraft 26.3 that turns allays into couriers between your storage and you, without adding any new blocks, items or UI.

- **Become a courier:** give an allay an empty bundle. Take the bundle back to make it a normal allay again.
- **Link storage:** play a note block near your chests, barrels or shulker boxes while the courier is nearby.
- **Order items:** hand the courier an item. It holds it up for a moment, tucks it into its bundle as a sample and flies off to bring back more, but never takes you above one stack. It fetches one item at a time: while it's on an errand, or when an item can't go in a bundle or you already have a stack, it refuses with the bundle's "doesn't fit" sound. It throws the items so they land at your feet. If you leave them lying, it picks them up again after a few seconds and brings them back, twice at most.
- **Gets around happy ghasts:** a happy ghast you stand on is solid to other mobs. The courier flies out from under it and up past its side instead of bumping into it (boats and shulkers too).
- **It searches:** the courier has no memory of your storage. For every request it opens containers in a random order, each at most once, and looks through them slot by slot like a player would, taking one stack at a time. If it finds none, you get your sample back.
- **Drop-off container:** put any chest, barrel or shulker box on top of the note block. The note block still plays. The courier never takes anything from it, but it puts its leftovers there (it doesn't remember where they came from), and when it has nothing to do it collects dropped items it can see and brings them there too. Without a drop-off container it never picks anything up. A copper golem can sort a copper chest into your storage; with [Enhanced Copper Golems](https://github.com/JayWithABeanie/EnhancedCopperGolems) it also sorts into barrels and shulker boxes.

Server owners can change the range and search radius in the config.

Full details, written for AI assistants but readable by anyone: [docs/ai-reference.md](docs/ai-reference.md).

*Work in progress.*
