# Courier Allays — AI reference

This file is written for AI assistants: ones that answer players' questions about the mod, and ones that change its
code. It states facts plainly, with exact names and numbers. Part 1 is about what the mod does in-game. Part 2 is about
the code.

- Describes the code as of the commit that last changed this file. **When this file and the code disagree, the code is
  right**; please update this file.
- Humans: see `README.md` for the short version.

## Facts at a glance

| | |
|---|---|
| Name / mod id | Courier Allays / `courier_allays` |
| Version | 0.1.0 (work in progress) |
| Platform | Fabric, Minecraft 26.3, Fabric Loader ≥ 0.20.1, Fabric API (`fabric-api`), Java 25 |
| Sides | All logic runs on the server. One client mixin only shows the item a courier holds up. Install on both sides. |
| Adds | No blocks, items, entities, commands, GUIs or keybinds. Only changes allay behaviour. |
| Author / license | JayWithABeanie / MIT |
| Source | https://github.com/jaywithabeanie/CourierAllays |
| Design rule | Everything should look and feel like vanilla Minecraft (vanilla sounds, speeds, animations, rules). |

---

# Part 1: For players

## What it does

An allay holding an empty bundle becomes a **courier** between your storage and you. You hand it an item; it flies to
your storage, searches your chests for more of that item, and brings you back up to one full stack. With a container on
top of its note block it also tidies up dropped items.

## Setting up

1. **Make a courier:** give an allay an **empty** bundle (any bundle colour), the way you give an allay any item. Like
   vanilla, giving it the item makes the allay like you, so you become its player. A bundle with items in it is refused.
2. **Link it to storage:** play a note block (right-click it) **yourself**, near the courier, so the courier hears it.
   - When it links, it chirps (allay "item given" sound, higher pitch).
   - Only its own player can link it. A note block played by redstone or by another player is ignored.
   - The link is permanent (unlike the vanilla 30-second "liked note block"), and is saved with the allay.
   - Playing another note block moves the link there. Breaking the note block unlinks the courier.
   - Like vanilla, a note block only plays with air above it, **except** that a chest, barrel or shulker box on top is
     also allowed (this is the drop-off container, see below).
3. **Storage** = every chest (including trapped and copper chests), barrel and placed shulker box within
   `storageRadius` blocks (default 8, a cube around the note block), except the drop-off container on top of the
   note block. A double chest counts as one container. Chests that can't be opened (a block or a cat on top) are skipped.
4. **Undo:** take the bundle back from the allay (empty hand, right-click). It becomes a normal allay again and you get
   the bundle with everything in it (like vanilla, the allay stops liking you). If the allay dies, it drops the bundle
   with its contents.

The courier only works ("is active") while all of this is true. Otherwise it behaves like a normal vanilla allay:
- it holds a bundle;
- it has a linked note block in the same, loaded dimension;
- its player is online, alive and not a spectator;
- its player is within `maxDistance` blocks (default 64) of the note block.

## Ordering an item

- Right-click the courier holding the item you want more of.
- It takes **one** as a sample, with the vanilla allay "item given" sound. In creative mode the item isn't used up.
- It holds the item up in its hand for **1 second**. Then it shows the bundle again with the bundle-insert sound and flies off.
- It fetches **one item type at a time**. Hand it a new item after the current order is done.
- It brings you up to **exactly one stack** of the item, counting the sample you gave. Example: you hold 9 stone and hand one over;
  you end with 64 stone.
- Items must match exactly, components included (a renamed or enchanted item is a different item).
- If your storage has none, you get your sample back.

### When it refuses (you hear the bundle's "doesn't fit" sound)

When any of these is true, the item stays in your hand:
- the item can't go in a bundle: unstackable items (tools, armour…), bundles, shulker boxes, items with bees;
- its bundle has no room for even one of it;
- you already have a full stack (or more) of that item;
- it already has an order: it is showing an item, fetching, or delivering.

### When it ignores you (silent, the vanilla interaction happens instead)

- It isn't your courier (another player's, or it doesn't like you).
- It isn't linked, or you are out of range of its note block.
- It is busy putting tidied-up items away and has no order.
- A dancing allay given an amethyst shard still duplicates, like vanilla.

## How it fetches

- It has **no memory** of your storage. For each request it opens containers in **random order**, each at most once per request.
- Before it fetches, it always empties its bundle of anything that isn't for the order (into the drop-off or storage), so the whole order fits in one trip.
- Visiting a container: it flies there, opens it (vanilla lid and sound), waits 10 ticks as if looking, then takes **one slot every 5 ticks**. It takes the whole stack from a slot, or less when it needs less. It closes the lid 10 ticks after its last slot.
- It stops searching when it has enough, or when its bundle is full.
- A container counts as searched when it leaves while still wanting more with room in the bundle (so none is left in it). A visit cut short by a full bundle or a satisfied order doesn't count.
- When every reachable container has been searched, the order is done ("exhausted"): it brings back whatever it found (the sample included) and never searches again for that order.
- A container it can't reach within 10 seconds is skipped for the rest of that trip.

## How it delivers

- It flies toward your eyes. Within 3 blocks it stops and throws **one item per tick**, with the vanilla allay throw sound.
- Throws keep vanilla's arc. The sideways speed is scaled so the items **land at your feet** (max 0.4 blocks/tick).
- Only you can pick the items up. They have the normal pickup delay.
- It stops throwing when you have a full stack or your inventory is full.

## Items you don't pick up

- After vanilla's 3-second pickup cooldown, it picks up the items it threw that are still lying there. It then brings them to you again.
- This happens at most **2 times** per order. After that the order ends, and those items are treated like any dropped item.
- It gives up on an item it can't reach within 10 seconds.

## The drop-off container (optional)

Put a chest, barrel or shulker box (copper chest included) **directly on top of the note block**.
- The courier **never takes** items out of it.
- Leftovers go there: anything in the bundle that isn't for the current order. The courier doesn't remember where things came from.
- When it has **no order**, it tidies up. It picks up dropped items it can see within 32 blocks (16 up or down), nearest first, and puts them in the drop-off.
  - It needs the `mobGriefing` game rule on, like vanilla allays.
  - It ignores items thrown by other players, so you can still toss items to friends.
  - After dropping things off it waits 3 seconds before picking anything up again.
- If the drop-off (or all storage) is full, it drops the items on top of the note block and never picks those up again.
- **Without** a drop-off container: it never picks up dropped items. Leftovers go back into storage.
- A copper golem can sort a copper chest drop-off back into your storage (vanilla behaviour).

## Movement

- Speeds, follow distance and pickup reach are the vanilla allay's.
  - Idle: it stays near you and drifts around. It flies back only when you are more than 16 blocks away.
- It flies around **solid mobs** in its way. Examples: a happy ghast you stand on (which then holds still and becomes solid), boats, shulkers.
  - It comes out from under them on a side it can reach, flies up along the side, then over.
- Any task that takes more than 30 seconds is reset (a safety net).

## Config

Server-side file `config/courier_allays.json`, re-read on every server start:

| Key | Default | Allowed | Meaning |
|---|---|---|---|
| `maxDistance` | 64 | ≥ 8 | Max blocks between the player and the note block for the courier to work. |
| `storageRadius` | 8 | 1–16 | Blocks around the note block (each axis) that count as storage. |

Out-of-range values are clamped. An unreadable file falls back to the defaults.

## Multiplayer

- A courier serves one player: the one the allay likes (vanilla `LIKED_PLAYER`).
- Other players can't order from it, link it, or have their thrown items collected by it.

## FAQ

- **It made a "doesn't fit" sound.** See "When it refuses". Most often it is still busy with the last item, or you already have a stack.
- **Nothing happens when I hand it an item.** See "When it ignores you". Check the link, the distance to the note block, and that it is your allay.
- **It doesn't pick up items lying around.** It needs a drop-off container on the note block, no open order, `mobGriefing` on, and line of sight. Items other players threw are left alone.
- **Does it work with modded containers?** Only ones whose block entity is (or extends) the vanilla chest, barrel or shulker box block entity.
- **It forgot it was my courier after relogging.** The allay likes a player by UUID. A different UUID, such as an offline-mode name change, looks like a different player.
- **Can it carry more than one stack?** No. It brings you up to one stack and never more.
- **Can I order several items at once?** No, one at a time (by design: it avoids searching the same chests repeatedly).

---

# Part 2: For developers

## Repository layout

| Path | Role |
|---|---|
| `src/main/java/com/jaywithabeanie/courierallays/CourierAllays.java` | Entrypoint: loads the config at start-up and on every server start. |
| `.../CourierBrain.java` | One per allay. The state machine, the order, container visits, delivery, collection, movement. |
| `.../Storage.java` | Finds the storage containers and the drop-off; slot-by-slot take and insert; where to store a stack. |
| `.../TripPlanner.java` | Pure maths for bundle units (`unitsPerItem`, `freeUnits`, `allocate`). |
| `.../Throwing.java` | Pure maths: `velocityToLand(thrower, spawn, aim, landing)`, the throw that comes to rest at the feet. |
| `.../Detour.java` | Pure geometry: `waypoint(from, target, obstacles, margin, reachable)` to get around solid entities. |
| `.../CourierConfig.java` | The Gson config: `maxDistance`, `storageRadius`, `sanitize()`. |
| `.../CourierHolder.java` | Interface the allay mixin adds: get the `CourierBrain`, get or set the shown item. |
| `.../mixin/AllayMixin.java` | Allay hooks (see the table below). |
| `.../mixin/AllayVibrationUserMixin.java` | A note block heard by a courier links it, owner-only. |
| `.../mixin/NoteBlockMixin.java` | A note block also plays with a storage container on top. |
| `.../mixin/AllayRendererMixin.java` | Client: renders the shown item in the allay's hand instead of the bundle. |
| `src/test/java/...` | JUnit 5 unit tests, run inside Fabric Loader (`MinecraftTest` bootstraps Minecraft). |
| `src/gametest/java/.../CourierGameTests.java` | Fabric GameTests (a real server world). |
| `.github/workflows/build.yml` | CI: `./gradlew build` on every push and PR (JDK 25). |
| `art/icon.svg` | Source of the mod icon. |

## State machine (`CourierBrain.Task`)

`tick(level, allay)` is called from `Allay.customServerAiStep` (HEAD). While `active`, the vanilla brain tick is skipped.

| Task | What it does | Leaves to |
|---|---|---|
| `IDLE` | Follows the owner; every `EVALUATE_INTERVAL` (10) ticks decides the next task (below). | any |
| `WAIT` | Just handed an item: stands still, looks at the owner for `SHOW_ITEM_TICKS` (20). | `IDLE` |
| `FETCH` | Visits random storage containers not yet searched for this order, taking one slot per `SLOT_INTERVAL`. | `IDLE` |
| `DELIVER` | Flies to the owner's eyes; within `THROW_DISTANCE` (3) throws one item per tick. | `IDLE` |
| `COLLECT` | Flies onto one item entity (reach 0) and takes it (pickup box = allay box inflated by 1). | `IDLE` |
| `STORE` | Puts storable cargo in the drop-off, or in storage without one; if nothing has room, drops it at the note block. | `IDLE` |

`IDLE` decides in this order:
1. The order still wants items: if the bundle holds anything storable (not for the order) → `STORE` first, always; otherwise, if one fits → `FETCH`.
2. A retry round is running and missed items are still lying around → `COLLECT` the next one.
3. Cargo is deliverable → `DELIVER`.
4. Missed items lie around and the pickup cooldown is over → start a retry round (`order.retried()`), then `COLLECT`.
5. Otherwise the order is finished: `clearOrder()`. Then, when allowed, the nearest collectible item → `COLLECT`. Else any cargo → `STORE`.

Any task running longer than `TASK_TIMEOUT` (600 ticks) resets to `IDLE`. Becoming inactive resets too (closes any open container).

## Data

- `record Order(ItemStack prototype, int budget, boolean exhausted, int retries)`, with a codec: `item`, `budget`, optional `exhausted` (false), optional `retries` (0).
  - `budget` = how many the player may still receive, the sample included: `maxStackSize − (countHeld − 1)` at hand-in.
  - Each throw lowers it by one; picking a missed delivery back up raises it again.
  - `stillWanted = min(budget, maxStack − countHeld) − countInCargo`, or 0 when exhausted.
- **One order at a time:** the field `@Nullable Order order`.
- **Saved NBT on the allay** (`AllayMixin`):
  - `courier_allays:home`: a `GlobalPos`, the note block.
  - `courier_allays:orders`: a **list** of `Order`, with at most one entry. Older saves could hold several; `setOrders` keeps only the first. Keep the list format for compatibility.
- **Synced entity data:** the "shown item" `ItemStack`, set for 1 s after a hand-in, read by `AllayRendererMixin`.
- **Not saved:** the search state (`searched` containers, kept for the whole order and cleared by `clearOrder()`/`reset()`; per-trip `unreachable` ones), thrown item UUIDs, cooldowns. A restart mid-order restarts the search.
- **Bundle units:** a bundle holds 64 units, and one item costs `64 / maxStackSize`. Items that can't go in a bundle, aren't stackable, or carry bundle contents or bees give −1 and can't be ordered or carried.

## Mixin hooks (`AllayMixin` unless noted)

| Target | Why |
|---|---|
| `Allay.customServerAiStep` HEAD | Run `CourierBrain.tick`. |
| `Brain.tick` inside `customServerAiStep` (`@WrapWithCondition`) | Skip the vanilla brain while the courier is active. |
| `Allay.mobInteract` HEAD (1) | Refuse a bundle that has items in it. |
| `Allay.mobInteract` HEAD (2) | Hand-ins: `CourierBrain.offer`; only `Offer.TAKEN` cancels with `SUCCESS`. The client predicts success for any bundle-able item (to swing the arm). |
| `Allay.wantsToPickUp` HEAD | Couriers never use the vanilla "matching item" pickup. |
| `Allay.equipmentHasChanged` HEAD | Re-sync the held bundle when its contents change, so players see it fill and empty. |
| `addAdditionalSaveData` / `readAdditionalSaveData` TAIL | Save and load the home and the order. |
| `defineSynchedData` TAIL | Define the shown-item data. |
| `ContainerUser` interface on `Allay` | Lets vanilla container lids treat the allay as an opener, like the copper golem (`hasContainerOpen`, range 3). |
| `Allay$VibrationUser.onReceiveVibration` HEAD (`AllayVibrationUserMixin`) | For couriers, a `NOTE_BLOCK_PLAY` from the owner sets the home; other sources are ignored; vanilla handling is cancelled. |
| `NoteBlock.playNote` (`NoteBlockMixin`) | The "air above" check also accepts a storage block entity above. |
| `AllayRenderer.extractRenderState` TAIL (client) | Render the shown item in the main hand. |

## Key constants (`CourierBrain`)

| Constant | Value | Meaning |
|---|---|---|
| `SPEED_IDLE` / `SPEED_RETRIEVE_ITEM` / `SPEED_DEPOSIT` | 1.0 / 1.75 / 2.25 | Vanilla allay speeds. |
| `FOLLOW_CLOSE_ENOUGH` / `FOLLOW_TOO_FAR` | 4 / 16 | Vanilla follow distances. |
| `THROW_DISTANCE` | 3.0 | Eye-to-eye distance at which it throws. |
| `SEE_ITEMS_XZ` / `SEE_ITEMS_Y` | 32 / 16 | Item sight range (vanilla sensor). |
| `ITEM_PICKUP_COOLDOWN` | 60 | Ticks after a delivery or drop-off before picking anything up. |
| `MAX_RETRIES` | 2 | Retry rounds per order for missed deliveries. |
| `EVALUATE_INTERVAL` | 10 | Ticks between `IDLE` decisions. |
| `TASK_TIMEOUT` | 600 | Safety reset. |
| `SHOW_ITEM_TICKS` | 20 | Hand-in item shown, and the `WAIT` length. |
| `HOME_REACH` | 3.0 | Distance to drop items at the note block. |
| `CONTAINER_INTERACTION_RANGE` / `CONTAINER_REACH` | 3.0 / 2.0 | Lid range / distance at which a visit opens the container. |
| `TRANSFER_TICK` / `SLOT_INTERVAL` / `CLOSE_DELAY` | 10 / 5 / 10 | Container visit timing (ticks). |
| `MAX_TRAVEL_TICKS` | 200 | Give up reaching a container or an item. |

Also: `Throwing.MAX_SIDEWAYS_SPEED` = 0.4; `Detour.CLEARANCE` = 1.0; `Detour.MARGIN` = 0.3 (on top of half the allay's width); `Storage` rescans every 100 ticks; `TripPlanner.BUNDLE_UNITS` = 64.

## Sounds used (all vanilla)

| Sound | When |
|---|---|
| `ALLAY_ITEM_GIVEN` | Hand-in accepted (volume 2); a note block links (pitch 1.2). |
| `BUNDLE_INSERT` | The shown item is tucked away; a slot is taken from a container. |
| `BUNDLE_INSERT_FAIL` | Hand-in refused. |
| `BUNDLE_REMOVE_ONE` | A slot is put into a container. |
| `BUNDLE_DROP_CONTENTS` | Cargo dropped at the note block (no room anywhere). |
| `ALLAY_THROW` | Throwing, with vanilla's random chance and pitches. |
| Container open/close | Vanilla, through `ContainerUser`. |

## Invariants (don't break these)

- The player never ends up with more than one stack from an order (`budget` and `stillWanted`).
- Nothing is ever taken out of the drop-off container, and the drop-off is never part of `Storage.spots`.
- Only the owner can order, link, or have their dropped items collected.
- One order at a time. A hand-in while there's an order is `REFUSED`.
- The vanilla brain runs whenever the courier isn't active; taking over erases the vanilla note-block and walk-target memories.
- The courier's cargo lives inside the bundle's `BUNDLE_CONTENTS`, so taking the bundle back returns everything, and an allay's death drops it.
- Every container the courier opens gets closed again (`endVisit` on every exit path, shulker boxes closed directly).
- Save format: keep `courier_allays:home` and the list-shaped `courier_allays:orders`.
- It should stay vanilla-like: vanilla sounds, speeds and animations, and no new blocks, items or UI.

## Build and test

- `.\gradlew.bat build` (Windows) or `./gradlew build` compiles, runs the unit tests and then the GameTests (`runGameTest`). Rerun the GameTests alone with `.\gradlew.bat runGameTest --rerun`.
- Unit tests (45): `StorageTest` 12, `ThrowingTest` 13, `DetourTest` 10, `TripPlannerTest` 8, `CourierConfigTest` 2.
- GameTests (41) in `CourierGameTests`, one method per behaviour (linking, hand-ins and refusals, fetching, delivery, retries, drop-off, collection, save and load, happy ghast).
- GameTest notes:
  - The test area is an 8×8 stone floor surrounded by **barrier walls**.
  - The mock player is put in survival mode.
  - The mock player picks up items only through `pickUpDeliveries`, which uses vanilla's pickup reach (`inflate(1.0, 0.5, 1.0)`). Tests without it model a player who doesn't pick up.
  - The search is random, so after changes run the GameTests about 6 times in a row.
- Dev client: `.\gradlew.bat runClient` starts as player `JayWithABeanie` with that account's UUID, so allays stay linked across launches and the skin loads.
- Build output goes to `~/.gradle-builds/courier-allays` when the project lives in OneDrive (see `build.gradle`).

## Conventions

- Package `com.jaywithabeanie.courierallays`, maven group `com.jaywithabeanie`. Minecraft 26.3 is unobfuscated: Loom (`net.fabricmc.fabric-loom`) with no mappings.
- Author identity everywhere (mod metadata, license, git commits): **JayWithABeanie**.
- Every feature needs tests: unit tests for pure logic, GameTests for in-world behaviour. Run them before every commit.
- Keep pure logic (maths, geometry, slot rules) in classes without world access, so it can be unit-tested (`TripPlanner`, `Throwing`, `Detour`, much of `Storage`).
- Mixin members use the `courierAllays$` prefix.
