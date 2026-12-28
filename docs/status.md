# Status

This is the first **test version** for Minecraft 26.3, made from Paper 26.3 build 278. Each version of Minecraft has a branch of its own, and the [releases](https://github.com/jayden0903/weft/releases) are built from these branches.

It is a test version and not a beta because it is new: nobody has played on it yet, there were no runs of many hours, and it has not been measured.

## What is in it

The optimizations of Weft for 1.21.4 and 1.21.11, as far as 26.3 has the same code, and with their later repairs. The generation of new land was written anew for 26.3.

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
| Less memory in use, and memory given back when nobody is online | on |
| Fewer long ticks when chunks load and when many players join or leave | on |

## What is not there yet

- **Faster ways for Skript.** The releases for 26.3, 2.17.1 and 2.17.2, are not known to Weft. They run unchanged, as on Paper. On 1.21.4 Weft knows 24 releases, up to 2.16.2.
- **Measurements.** Nobody knows how much faster than Paper 26.3 it is.
- **Tests with real players,** with clients of 26.3, on Windows, and over hours or days. [What was tested](compatibility.md#what-was-checked-with-263)
- **Citizens, SkBee and others** that had no release for 26.3 at hand have not been tried.

## What is different from Weft for older versions

- **Java 25** is needed, as for Paper 26.3.
- **New things of 26.3** (sulfur blocks, geysers and the like) work as on Paper, but are not made faster.
- **Shortcuts for plugins** are for exactly the plugin files named above. Other files, also newer ones of the same plugins, are left as they are.

## Other branches

`ver/1.21.4` and `ver/1.20.1` are Weft for these versions of Minecraft. `next`, `areas`, `team` and `saves` are earlier states of 1.21.4.
