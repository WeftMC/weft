# Status

This is Weft for Minecraft 1.21.11, made from Paper 1.21.11 build 133. Each version of Minecraft has a branch of its own, and the [releases](https://github.com/jayden0903/weft/releases) are built from these branches. What was tested with a release is in its notes.

## What is in it

The optimizations of Weft for 1.21.4, as far as 1.21.11 does not do the same by itself, with all repairs that were known on 30 December 2026.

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
| Fixes for slow spots on servers with a lot of Skript (27 releases, 2.10.0 to 2.17.2) | on |
| Compiled Skript triggers (the same 27 releases) | on |
| Fix for Skript sometimes failing to load its aliases | on |
| Less memory in use, and memory given back when nobody is online | on |
| Fewer long ticks when chunks load and when many players join or leave | on |

What is still open is in [Compatibility](compatibility.md#known-and-open).

## Repaired since build 1

When a plugin breaks, empties or kills something in the middle of an event about something else, far away, several threads could write back what they had read before the event. This was rare with normal plugins, but it could double items. Repaired:

- **Blocks that came back:** doors, trap doors, bells, furnaces, brewing stands, composters, sculk sensors, sculk catalysts and vaults. Trees that grow by bone meal, nether portals that are being lit and turtles that lay eggs were written over what had just been put there. Pistons that go back look again as well.
- **Items that were there twice, or lost:** in hoppers, droppers, dispensers, crafters, composters, bookshelves, campfires and brewing stands, and with pandas, piglins, dolphins, foxes, copper golems, endermen and armor stands that are killed or broken in that moment. A player who dies lets go of his things in one step.
- **Mobs:** one that is killed while it turns into another one no longer drops its loot and turns all the same, a bee that is killed on its way into the hive is not in the hive too, and a player who dies while he is healed stays dead.
- **Villagers and sculk:** a plugin that gives a villager other trades while he restocks, or kills something beside a sculk catalyst that spreads, no longer causes an exception.

[What was tested](compatibility.md#what-was-checked-with-12111)

## What is not there yet

- **Measurements.** Nobody knows how much faster than Paper 1.21.11 it is.
- **Tests with real players** and with real clients, on Windows, and with plugins that had no release for 1.21.11 at hand, such as Citizens. [What was tested](compatibility.md#what-was-checked-with-12111)
- **SkBee together with Skript 2.15 or later.** No version of SkBee that was tried works with them on 1.21.11, on Paper either.

## What is different from Weft for 1.21.4

- **Skript 2.17.0 to 2.17.2** are known here too.
- **New things since 1.21.5** (happy ghast, copper golem, nautilus, shelves and the like) work as on Paper. Most of them are not made faster.
- **The locator bar,** which 1.21.4 does not have, is brought up to date once in a tick and not after each step of a move.
- **Shortcuts for plugins** are for exactly the plugin files named above. Other files, also newer ones of the same plugins, are left as they are.

## Other branches

`ver/1.21.4`, `ver/1.20.1`, `ver/26.2`, `ver/26.3` and `ver/26.4.1` are Weft for these versions of Minecraft. `next`, `areas`, `team` and `saves` are earlier states of 1.21.4.
