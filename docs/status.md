# Status

This is Weft for Minecraft 26.2, made from Paper 26.2 build 135. Each version of Minecraft has a branch of its own, and the [releases](https://github.com/jayden0903/weft/releases) are built from these branches. What was tested with a release is in its notes.

## What is in it

The optimizations and repairs of Weft for 1.21.11 and 26.3, and more repairs. What is still open is in [Known and open](compatibility.md#known-and-open). Where 26.2 has another rule than these versions, Weft follows 26.2. The generation of new land comes from Weft for 1.21.11.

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
| Fixes for slow spots on servers with a lot of Skript (11 releases, 2.15.0 to 2.17.2) | on |
| Compiled Skript triggers (the same 11 releases) | on |
| Fix for Skript sometimes failing to load its aliases (2.15.0 to 2.16.1, later releases do not need it) | on |
| Less memory in use, and memory given back when nobody is online | on |
| Fewer long ticks when chunks load and when many players join or leave | on |

What is still open is in [Compatibility](compatibility.md#known-and-open).

## What is not there yet

- **Measurements.** Nobody knows how much faster than Paper 26.2 it is.
- **Tests with real players** and with real clients, on Linux and Windows, over hours or days, and with plugins that are not in [the list](compatibility.md#plugins-on-262), such as Citizens. [What was tested](compatibility.md#what-was-checked-with-262)
- **SkBee.** Parts of 3.16.1 fail with Skript 2.17.2 on 26.2, on Paper too. No release of it for 26.2 was at hand.

## What is different from Weft for older versions

- **Java 25** is needed, as for Paper 26.2.
- **New things of 26.2** (sulfur blocks and the like) work as on Paper, but are not made faster.
- **Skript older than 2.15.0** gets no shortcuts. 2.14.3 and older do not start on 26.2, on Paper neither.
- **Shortcuts for plugins** are for exactly the plugin files named above. Other files, also newer ones of the same plugins, are left as they are.

## Other branches

`ver/1.21.4`, `ver/1.21.11`, `ver/1.20.1`, `ver/26.3` and `ver/26.4.1` are Weft for these versions of Minecraft. `next`, `areas`, `team` and `saves` are earlier states of 1.21.4.
