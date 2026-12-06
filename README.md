# Courier Allays

A Fabric mod for Minecraft 26.3 that turns allays into couriers between your storage and you, without adding any new blocks, items or UI.

- **Become a courier:** give an allay an empty bundle. Take the bundle back to make it a normal allay again.
- **Link storage:** play a note block near your chests, barrels or shulker boxes while the courier is nearby.
- **Order items:** hand the courier an item. It holds it up for a moment, then tucks it into its bundle as a sample, and waits a few seconds so you can hand it more items. Then it flies off and brings back more of each, but never takes you above one stack. If you leave the items it throws you lying, it picks them up again after a few seconds and brings them back, twice at most.
- **It searches:** the courier has no memory of your storage. On every trip it opens containers in a random order, each at most once, and looks through them slot by slot like a player would, taking one stack at a time. If it finds none, you get your sample back.
- **Drop-off container:** put any chest, barrel or shulker box on top of the note block. The note block still plays. The courier never takes anything from it, but it puts its leftovers there (it doesn't remember where they came from), and when it has nothing to do it collects dropped items it can see and brings them there too. Without a drop-off container it never picks anything up. A copper golem can sort a copper chest into your storage.

Server owners can change the range, search radius and wait time in the config.

*Work in progress.*
