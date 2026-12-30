# Status

This is Weft for Minecraft 26.3, made from Paper 26.3 build 278. Each version of Minecraft has a branch of its own, and the [releases](https://github.com/jayden0903/weft/releases) are built from these branches. What was tested with a release is in its notes.

## What is in it

The optimizations of Weft for 1.21.4 and 1.21.11, as far as 26.3 does not do the same by itself, with all repairs that were known on the afternoon of 30 December 2026. The generation of new land was written anew for 26.3.

| Feature | Default |
|---|---|
| The world split into areas that tick on several threads (plugin code stays on the server thread) | always on with 4 or more processors |
| One crowded place shared by several threads | the same |
| Less computing and sending when players crowd into one place | on |
| Generation of new chunks on several threads, with less work for each | on |
| Saving that keeps up when many players leave at once, and no saving of unchanged chunks | on |
| Player files and `level.dat` saved on another thread | on |
| Cheaper mob pathfinding (same results as Paper) | on |
| Less work for the network threads: packets that no plugin acts on go past it, shortcuts for GrimAC 2.3.74, ViaVersion 5.13.2 and ProtocolLib 5.4.0 | on |
| Fixes for slow spots on servers with a lot of Skript (2.17.1 and 2.17.2) | on |
| Compiled Skript triggers (the same releases) | on |
| Less memory in use, and memory given back when nobody is online | on |
| Fewer long ticks when chunks load and when many players join or leave | on |

What is still open is in [Compatibility](compatibility.md#known-and-open).

## Repaired since build 2

`26.3-build.2` (30 December 2026) has these faults, and the first release has them too. They are rare: a plugin has to change something in just the moment in which Weft waits with an event about the same thing or about something beside it. Then the old state could be written back. With `one-thread=true` it did not happen.

- **Blocks that a plugin has taken away could come back:** doors, trap doors, bells, furnaces, brewing stands, pistons and sculk sensors. A nether portal, the trunk of a tree and a sticky piston that goes back could overwrite a block that was just put there. By reading the code the same was found for targets, sculk catalysts and vaults.
- **Items could be there twice** when somebody took them or broke the block in the middle of a move: hoppers, droppers, dispensers, crafters, brewing stands, campfires, composters and bookshelves, also when only a comparator beside them was told. A dispenser that places a shulker box could leave a second one with all that was in it.
- **Mobs that die in the middle of a step:** one that was just turning into another kind did that all the same, after its loot had fallen. A bee was in its hive although it had been killed. Endermen, copper golems, pandas, piglins and dolphins dropped what they had put down or thrown already, or a block that an enderman had taken was lost.
- **Ore that an explosion breaks** dropped twice when somebody broke it in the same moment.
- **Trades of villagers, sculk and the sensors for sounds** could break off with an error when a plugin changed them in the middle. Weft then ran on one thread for a few seconds.
- **With Skript the log could say "a trigger of Skript stays as it is"** when a list or a map of a script was filled in the moment in which its code was read. That part of the script then ran as on Paper, only not faster.

How often it happened in tests that do such things without a break, and that it does not any more, is in [Compatibility](compatibility.md#what-was-checked-with-263).

## Repaired since the first release for 26.3

The first release (`26.3-test.1`, 29 December 2026) has these faults. Whoever runs it should change to a newer one.

- **Chests could lose what was in them, and armor stands, animals and other entities could be gone,** when the server saved a piece of land in the very moment in which it was unloaded: it was written once more when it was empty already. All containers and entities of that chunk were lost then. It was rare: a test had to aim at that moment to see it often.
- **Items and blocks could be there twice, or be lost,** when two things happened to the same one in the same moment, or when a plugin took it in just the wrong moment: mobs that pick up items, endermen that take a block, cushions, item frames, boats and carts that break, hives and composters that are taken away, falling sand, pressure plates, plants that grow, berries, sponges and suspicious sand.
- **Who was killed or sent away by a plugin** could still pick up the item he stood on, hit somebody or be hit.
- **Players could get stuck** "using an item" until they joined again, when an anticheat changed the same value in the same moment.
- **Players could be thrown out** when a map that a plugin draws on was seen from several places at once, or for flying although they had landed, when the network threads were full.
- **The memory could fill up** while a plugin loaded very many chunks without a break, for example to draw a map of a whole world, or asked for hundreds in each tick: land that nobody needed any more was unloaded too slowly. The server became very slow and could end.
- **Packets could come in the wrong order** when a player was teleported between two ticks.
- **Pistons** could stand still or go back without their block when a plugin changed a block in front of them.
- **TNT cannons** shot too short, because their charges did not go off together.
- **Two villagers** could own the same bed or the same workplace, and several animals on leads at one fence got a knot each.
- **Mobs far away from all players** woke up less often than on Paper when there were many areas.
- **A mob on a lead** in a crowd filled the log with errors.
- **`/random` with a named sequence** gave other numbers than Paper when a function ran it in the middle of a tick.
- The log no longer warns about `sun.misc.Unsafe` after the start, and the start line shows the time of the build.

New since then: the faster ways for Skript 2.17.1 and 2.17.2.

## What is not there yet

- **Measurements.** Nobody knows how much faster than Paper 26.3 it is.
- **Tests with real players** and with real clients, on Windows, and with plugins that had no release for 26.3 at hand, such as Citizens and SkBee. [What was tested](compatibility.md#what-was-checked-with-263)

## What is different from Weft for older versions

- **Java 25** is needed, as for Paper 26.3.
- **New things of 26.3** (sulfur blocks, geysers and the like) work as on Paper. Most of them are not made faster.
- **Shortcuts for plugins** are for exactly the plugin files named above. Other files, also newer ones of the same plugins, are left as they are.

## Other branches

`ver/1.21.4`, `ver/1.21.11`, `ver/26.2`, `ver/26.4.1` and `ver/1.20.1` are Weft for these versions of Minecraft. `next`, `areas`, `team` and `saves` are earlier states of 1.21.4.
