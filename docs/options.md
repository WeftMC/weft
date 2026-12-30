# Options

All of these go into the start command, before `-jar`.

## Turning optimizations off

Most optimizations have a switch of their own.

| Option | What it does |
|---|---|
| `-Dweft.<name>=false` | Turns off one optimization. `/weft flags` lists the names |
| `-Dweft.all=false` | Turns off all of them (if even the random numbers have to match Paper) |

## Several threads

With 4 or more processors, Weft ticks the world on several threads. They are at work from the first tick to the last one, and their number does not change. The console says at the start how many there are, and so does `/weft areas`.

**Back to one thread:** write `one-thread=true` into `config/weft.properties` and restart. The server creates this file when it starts with several threads.

| Option | What it does |
|---|---|
| `-Dweft.parallel=false` | One tick thread, like `one-thread=true` in `config/weft.properties` |
| `-Dweft.areas=true` | Several threads with fewer than 4 processors as well |
| `-Dweft.team=false` | Only places far from each other are shared between the threads, not one crowded place |
| `-Dweft.threads=<n>` | This many helper threads beside the main thread. Default: 2 with 4 processors, 3 with 5 to 7, 5 with 8 or more |
| `-Dweft.team.threads=<n>` | At most this many threads, the main thread included, work together on one crowded place. Default: 3 with 4 processors, otherwise 4 |

- **It is meant for players who are spread out.** In one big fight with many plugins it brought little with Weft for 1.21.4, and `one-thread=true` can be faster there. With 26.2 nobody has measured it.
- **Plugin code stays on the main thread**, one listener at a time. While helpers are at work, listeners can hear the events of places far from each other in another order than on Paper. If a plugin behaves oddly, try `one-thread=true` first.
- **If something goes wrong** on several threads, Weft says so in the console and goes on with one thread until the next restart. If a single mob or block throws an exception, Weft first looks for 100 ticks whether the same happens on one thread too, because then the threads are not the reason.

## Shortcuts for network plugins (on by default)

| Option | What it does |
|---|---|
| `-Dweft.pass=false` | Packets go through the network handlers of all plugins again, also of those that do nothing with them |
| `-Dweft.grim=false` | Leaves GrimAC as it is. Weft knows only version 2.3.74 and never touches others |
| `-Dweft.net.streamHandlers=<names>` | For handlers next to the socket that only count bytes: several packets may reach them in one buffer. If this helps, Weft names the handler in the log |
| `-Dweft.via.pass=false` | Packets that need no translation go through ViaVersion again. Weft knows only version 5.13.2 |

## Network threads

Weft uses as many network threads as half of the processors, at least 4 and at most 16, unless `netty-threads` in `spigot.yml` says another number than 4. `/weft net` shows how busy they are and how long packets wait.

They can be full when many players and many items on the ground come together in one fight. What counts is players times items, not a number of players. With about 140 players and thousands of items on 8 processors, 4 threads were not enough, and packets waited for many seconds. In one try with `netty-threads` at 6 the wait was shorter but still several seconds, and the ticks took longer, probably because no processor was left. So raise it only if the machine has processors to spare. Fewer items on the ground and lower values under `entity-tracking-range` in `spigot.yml` help more: with Weft for 1.21.4 and 60 players, `misc: 32`, 48 for players, animals and monsters, and a `merge-radius` of 2.5 for items made the server send 44,247 packets a second instead of 240,665. None of these tests was made with 26.2; the code is the same there. When the threads are full, the log says so, at most once every ten minutes.

## Long ticks, memory and Skript (on by default)

| Option | What it does |
|---|---|
| `-Dweft.longticks=100` | Logs what the main thread waited for in every tick longer than 100 ms |
| `-Dweft.poi.together=false` | Villagers in search of a bed read land that is not loaded one chunk after the other again, as on Paper |
| `-Dweft.saves.confirmlater=false` | The main thread waits again until the disk has confirmed each player file |
| `-Dweft.chunkloader.pace=false` | Land far from the players comes at full speed again, even if ticks are long and at least 8 players wait for land |
| `-Dweft.leave.queue=false` | All players who leave at once are handled in the same tick again |
| `-Dweft.join.queue=false` | All players who are ready to join at once are let in in the same tick again, not spread over several |
| `-Dweft.gen.giveway.short=false` | World generation no longer steps back when the main thread lacks a processor |
| `-Dweft.giveback=false` | No garbage collection to give memory back when nobody is online (30 seconds after the start, 2 minutes after the last player left). It only works if `-Xms` is smaller than `-Xmx` |
| `-Dweft.skript=false` | Leaves Skript as it is. Weft knows the releases 2.15.0 to 2.17.2 (11 of them) and never touches others |
| `-Dweft.skript.start=false` | Leaves only the loading of aliases in Skript as it is (2.15.0 to 2.16.1) |

## Checking

| Option | What it does |
|---|---|
| `-Dweft.verify=true` | Compares the shortcuts with Paper's way while the server runs (slow, for testing). `/weft verify` shows what was compared |
| `-Dweft.timings=true` | Logs the time of each phase of the tick |

The options for a faster startup and for virtual servers that the pages of Weft for 1.21.4 describe are in the code, but nobody has tried them with 26.2.

## Size of the world files

Weft compresses chunks more lightly than Paper, which makes saving faster. In return, the files in the `region` folders are somewhat larger (6–8% with 1.21.4). The format and the contents are the same as Paper's, so other servers and tools can read them as usual.

- `-Dweft.savepack.level=6` in the start command saves chunks at the same size as Paper.
- Without this option, Weft uses the number in `misc.compression-level` of `config/paper-global.yml` if there is one. Paper uses that value for network compression only.
