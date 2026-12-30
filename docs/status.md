# Status

This is Weft for Minecraft 26.4.1, made from Paper 26.4.1 build 93. **Paper itself calls its builds for 26.4.1 beta**, and so is this one. Each version of Minecraft has a branch of its own, and the [releases](https://github.com/jayden0903/weft/releases) are built from these branches. What was tested with a release is in its notes.

The first release for 26.4.1 is `26.4.1-build.1`.

## What is in it

The optimizations of Weft for 26.3, as far as 26.4.1 has the same code, with all repairs that were known at noon on 30 December 2026. Minecraft makes new land in another way in 26.4.1, so that part was adapted to it.

| Feature | Default |
|---|---|
| The world split into areas that tick on several threads (plugin code stays on the server thread) | always on with 4 or more processors |
| One crowded place shared by several threads | the same |
| Less computing and sending when players crowd into one place | on |
| Generation of new chunks on several threads, with less work for each | on |
| Saving that keeps up when many players leave at once, and no saving of unchanged chunks | on |
| Player files and `level.dat` saved on another thread | on |
| Cheaper mob pathfinding (same results as Paper) | on |
| Less work for the network threads: packets that no plugin acts on go past it, shortcuts for ViaVersion 5.13.2 and ProtocolLib 5.4.0 | on |
| Less memory in use, and memory given back when nobody is online | on |
| Fewer long ticks when chunks load and when many players join or leave | on |
| Faster ways for Skript 2.16.2, 2.17.1 and 2.17.2, with their triggers compiled. These releases start on 26.4.1 only with [a small change](compatibility.md#skript-on-2641) | on |

What is still open is in [Compatibility](compatibility.md#known-and-open).

## What is not there yet

- **Skript and GrimAC as they come.** None of the releases that were at hand runs on Paper 26.4.1 without a change. [Skript](compatibility.md#skript-on-2641) starts with a small one. GrimAC does not start, and what Weft has for it has never run on 26.4.1. [Which plugins start](compatibility.md#plugins-on-2641)
- **Measurements.** Nobody knows how much faster than Paper 26.4.1 it is.
- **Tests with real players,** with clients of 26.4.1, on Linux and Windows, and over hours or days. [What was tested](compatibility.md#what-was-checked-with-2641)

## What is different from Weft for older versions

- **Java 25** is needed, as for Paper 26.4.1.
- **New things of 26.4.1** work as on Paper, but are not made faster.
- **Shortcuts for plugins** are for exactly the plugin files named above. Other files, also newer ones of the same plugins, are left as they are.

## Other branches

The branches whose name begins with `ver/` are Weft for other versions of Minecraft. `next`, `areas`, `team` and `saves` are earlier states of 1.21.4.
