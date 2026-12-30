# Status

This is build 8 for Minecraft 1.21.4. Each version of Minecraft has a branch of its own, and the [releases](https://github.com/jayden0903/weft/releases) are built from these branches. How far the long run on Linux is, is in the notes of the release.

## New since build 7

- **Fewer packets for things that lie on the ground:** 59% fewer than build 6 in a fight of 160 bots, about half with 60 bots, measured on a Mac. [More about it](compatibility.md#changed-since-build-7)
- **What a plugin changes in the middle of a tick stays changed.** With several tick threads a door that was taken away could come back, a broken dispenser could leave a shulker box twice, and a killed mob could turn into another one all the same. [The list](compatibility.md#what-comes-back-or-is-there-twice)
- **A plugin that asks for thousands of chunks in one go,** again and again, no longer fills the memory for a while.
- **Repairs of smaller faults** of pistons, villagers, items that are picked up, and Skript. No new settings. This build has not run on Linux yet.

## New since build 6, in build 7

- **Chests could lose what was in them, and armor stands and other entities could be gone,** when land was saved and unloaded in the same moment. Build 6 and older builds have this fault, so please update. If you started with `-Dweft.areas.saves=false` because of it, you can take that away. [More about it](compatibility.md#changed-in-build-7)
- **A plugin that asks for very many chunks without a break,** for example to draw a map of the whole world, no longer fills the memory. [More about it](compatibility.md#changed-in-build-7)
- Three small repairs, of a chunk that is loaded in just the wrong moment, of the beds and workplaces of villagers, and of things that fly into land that is just unloaded. Nothing else: no new features and no new settings.

## New since beta 5, in build 6

- **TNT cannons** shoot as far as on Paper again, **maps that a plugin draws** no longer kick anybody, and **mobs far from all players** wake up nearly as often as on Paper.
- **Items that two mobs picked up in the same tick,** and blocks that two endermen took, are no longer there twice.
- **Players** no longer get stuck without being able to eat, block or draw a bow, and a landing that waits in a full network thread no longer gets a player kicked for flying, for up to 30 seconds.
- **Repairs of small faults,** most of them of the kind that a block or an item comes back after a plugin has taken it. [The list](compatibility.md#changed-since-beta-5)
- Nothing else: no new features and no new settings.
- What is still open is in [Compatibility](compatibility.md#known-and-open).

## New since beta 4

- **Repairs:** two faults that could stop the server with several tick threads, items that came back or doubled, and more. [The list](compatibility.md#changed-in-beta-5)
- **Skript:** 24 releases are known, from 2.10.0 to 2.16.2. Beta 4 knew two.
- **Several tick threads are always at work** with 4 or more processors. Weft no longer measures and switches them on and off.
- No measurements of speed were made since beta 4. The numbers in [Benchmarks](benchmarks.md) are from beta 4 and older betas.

## What is in it

| Feature | Default |
|---|---|
| Less computing and sending when players crowd into one place | on |
| Fast generation of new chunks on several threads | on |
| Saving that keeps up when many players leave at once, and no saving of unchanged chunks | on |
| Player files and `level.dat` saved on another thread | on |
| Cheaper mob pathfinding (same results as Paper) | on |
| Fixes for slow spots on servers with a lot of Skript (24 releases, 2.10.0 to 2.16.2) and ProtocolLib (5.4.0) | on |
| Loading of Java 25 classes | on |
| Less work for the network threads: packets that no plugin acts on go past it, shortcuts for GrimAC 2.3.74 and ViaVersion 5.13.2 | on |
| Cheap sending in crowds even if a plugin looks at every packet | on |
| Compiled Skript triggers (the same 24 releases) | on |
| Fix for Skript sometimes failing to load its aliases | on |
| Less memory in use, and memory given back when nobody is online | on |
| Fewer long ticks when chunks load and when many players join or leave | on |
| The world split into areas that tick on several threads (plugin code stays on the server thread) | always on with 4 or more processors |
| One crowded place shared by several threads | the same |
| Faster startup, and keeping the clock up on virtual servers | off, see the [options](options.md) |

- New chunks are the same as on stock Paper if they are generated in the same order. In a single run on a Mac, overworld generation went from 30 to 311 chunks per second on 1 thread and from 116 to 897 on 4 threads.
- Several threads help most when players are spread out, a little less in crowds, and not in PvP with many plugins. There ticks get a little longer with them, and `one-thread=true` is faster. [Numbers](benchmarks.md#several-threads)

## Reviews

- **Everything joined together:** each beta got a review of all its changes, and the faults found were fixed. What was checked is in [Compatibility](compatibility.md).
- **Ticking on several threads:** On by default since beta 4, after a review of its own. Two more reviews, for Weft 1.20.1 and 1.21.11, found most of the faults that beta 5 and build 6 repair. The test fight that ended differently on 6 threads is explained: the test plugin decided by how many ticks a player had been standing there, and that depends on how fast land loads. One thread differs from itself in the same way. With repeatable decisions, 1, 3, 4 and 6 threads end the same.
- **Not done yet:** servers with real players, servers with 16 or more processors, Windows, and processors with two threads per core (only simulated).

## In progress

- PvP with 200 fighters on 4 vCPUs: held in 11 of 16 runs with beta 4
- Other Minecraft versions. 1.20.1, 1.21.11, 26.2, 26.3 and 26.4.1 are out as betas. Each of them stays a beta until its build has run for 24 hours on Linux
- Crowded places on several cores: about 3 times faster is the limit of the present design. Another design for PvP with many plugins, split by kind of work instead of by place, was tried: at most 1.4 times faster by calculation, so only its cheap parts stay

## Other branches

`next`, `areas`, `team` and `saves` are earlier states of what is now here.
