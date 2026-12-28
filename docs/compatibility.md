# How close is Weft to Paper?

Everything on this page is about Weft for Minecraft 26.3 and Paper 26.3 build 278, unless it says otherwise. All tests were made with bots.

There are three kinds of optimizations.

| Kind | Which | How it was checked |
|---|---|---|
| **Identical results** | Most optimizations | The same scenes with the same random numbers on both servers, see below. |
| **Same odds only** | Random ticks (crops, leaves, fire, ice, snow) and natural spawning | They draw random numbers differently, so with the same seed other mobs appear and things grow in another order than on Paper. The odds were compared with Paper for 1.21.4 and 1.21.11, **not yet for 26.3**. |
| **Slightly different timing** | For example, how often chunk work is looked at within a tick, or players who join together and come in one per tick | By reading the code. |

**With several threads**, random numbers are drawn in another order, and things far from each other happen in another order. What a mob or a block may do does not change. With 4 or more processors this is the normal case.

If even the random numbers have to match Paper, use Paper's code with `-Dweft.all=false`.

## What was checked with 26.3

On a Mac with 18 processors and Java 25. Weft ran with several threads and its default settings unless it says otherwise. "Compared" means that Weft computed both its own way and Paper's while the server ran (`-Dweft.verify=true`).

**Against Paper 26.3:**

- **World state:** 12 small scenes (mobs, villagers, minecarts, hoppers, redstone, water and others) with the same random numbers ended as on Paper. World and packets were compared 542 times, always the same. This needs one thread and Paper's way of drawing random numbers, so it says nothing about several threads.
- **New land:** 169 areas in 23 worlds, in all three dimensions. Blocks, biomes, structures and height maps were compared 185,750 times, always the same.
- **What clients get:** test plugins go through two fixed sequences of steps, and the packets of the clients (about 21,500) and the answers of the API are compared. As on Paper, apart from the order inside one tick and what stands below under [What plugins can notice](#what-plugins-can-notice). One fault was found and repaired: maps in item frames stayed empty.
- **Scripts:** a fixed fight with 169 scripts of Skript 2.17.2. The clients got the same 856 lines, and the 33,532 variables of the scripts were the same.

**With 40 bots and all comparisons switched on,** 3 minutes or less each:

- a town, players far apart, the Nether and the End, players who die, are sent elsewhere and fall out of the world, many things at once, a fight, and one thread: 8.6 billion comparisons, no difference, no crash, and never back to one thread
- a fight with 17 plugins and 169 scripts: 2.1 billion comparisons, no difference. The scripts counted all 180 deaths right. Of 120 marked items none was there twice and 5 were gone, each time because a script cancelled the drop of a player with a full inventory
- 60 bots for ten minutes with the same plugins and scripts, with the first build: no errors, no item twice, and no event off the main thread. By the same script 23 of 203 marked items were gone, on Paper 12 of 180

**Items and blocks that a plugin takes in just the wrong moment.** A test plugin takes the items and blocks of players far away all the time, which is where several threads could go wrong. What went wrong before the repairs, and after them:

| What | Before | Now |
|---|---|---|
| Swapping hands: items that came back | 158 of 9,482 | 0 of 9,282 |
| Armor stands: items that came back | 185 | 0 of 4,648 |
| Placed blocks: too many | 112 of 169,088 | 0 of 282,688 |
| Items hit out of a frame: came back | 149 of 8,156 | 0 of 8,149 |
| Cactus, TNT, rails, coral, blocks in front of pistons: items twice | 23 to 97 in each run of 20,000 to 75,000 | 0 |
| Falling sand: lost when it lands | 2,585 of 73,320 | 0 of 73,956 |
| Pressure plates: items twice | 2,445 of 389,052 | 0 of 354,144 |

**Worlds on the disk:**

- A plugin moves, changes and takes away about 400 pigs, armor stands, items, boats and carts and 6,700 blocks for a minute, while land is unloaded and saved all the time and worlds come and go. Then the server stops, and a new start counts everything. In four runs, one of them read by Paper afterwards: nothing lost, nothing twice, no block different. The test lost track of 4 to 10 pigs that had sat in boats and found them after the new start, and in one run a pig was back that had been taken away. Paper did the same in these runs, with the same pig.
- The same with the process killed right after `save-all flush`: no block different, and 21 of the 400 things were missing that had been teleported in the last seconds. On Paper it was 16. Killed without saving first, 125 and 127 things were missing in two runs and 222 and 205 blocks were older, on Paper 127 and 227.
- 96 pieces of data that plugins keep in worlds, chunks and things, and 6,240 points of interest (beds, workplaces, bells): as on Paper after a stop and after a kill.
- Starts with a new world, with a world of 1.21.11, with one that Weft had converted before, with `one-thread=true` and with `-Dweft.all=false`: no errors.

**Weft's own tests:** 445 tests with the default settings, with all comparisons, and with one thread. None failed.

Most of the tests against Paper with plugins, and the rows of the table but the last one, were made with builds before the last repairs. The world state, the new land, the runs with 40 bots, the worlds on the disk and Weft's own tests were made with the final code.

## Not checked

- **Real players and clients of 26.3**, and signing in with online mode.
- **Windows.** What was run on Linux is in the notes of the release.
- **Long runs:** those on this page lasted ten minutes at most.
- **How often** mobs appear and crops grow, counted against Paper.
- **Plugins** that are not in the list below.

## Plugins on 26.3

Each was started alone on Paper and on Weft. On both servers the same thing happened every time.

| Plugin | On Paper 26.3 and on Weft |
|---|---|
| LuckPerms 5.5.95, Vault 1.7.3, EssentialsX 2.22.1, PlaceholderAPI 2.12.3, GriefPrevention 16.18.5, ChestShop 3.13-pre-1 | start |
| ProtocolLib 5.4.0, ViaVersion 5.13.2, GrimAC 2.3.74 | start, and Weft has shortcuts for these files |
| FastAsyncWorldEdit 2.16.3, WorldGuard 7.0.13 together with it | start |
| Skript 2.17.1 and 2.17.2, skript-reflect 2.6.3, skript-placeholders 1.7.1 | start |
| SkBee 3.16.1 with Skript 2.17.2 | starts, but parts of it fail |
| WorldEdit 7.4.2, Residence 4.5.13.1 | end the server, they are not made for 26.3 |
| ProtocolLib 5.3.0, Skript 2.14.3 and 2.17.0, CoreProtect 24.1, FancyHolograms 2.10.1, FancyNpcs 2.10.1, DecentHolograms 2.9.9, Citizens 2.0.37 | do not start, they are not made for 26.3 |

## What plugins can notice

- `Bukkit.getName()` returns `Weft`, not `Paper`.
- While helper threads are at work, events of places far from each other can come in another order. `one-thread=true` in `config/weft.properties` turns this off.
- Players who leave the configuration phase together come in one per tick, not all in the same one. `-Dweft.join.queue=false` turns this off.
- If a plugin edits chunk data directly through server internals, random ticks may notice the changed blocks late, after up to about 13 seconds.
- If the disk cannot keep up, Weft saves chunks a little later. A villager without offers draws them when it is saved, so with the same seed the offers can differ from Paper's. `-Dweft.savegate=false` turns it off.
- If a mob throws an exception while several threads tick, it stays in the world at first, and Weft ticks on one thread for 5 seconds to look whether it happens there too. Paper removes it at once.
- Between two ticks, what others look and sound like (arm swings, sounds, particles, block cracks) can arrive up to about 25 ms later than on Paper, up to 50 ms when a network thread is nearly full. The order of the packets stays the same, and answers to a player's own actions are not held back.
- The locator bar is brought up to date once for all packets that wait, not once for each. The last position is the same.

## Known problems

- **About 160 players and more on 8 processors:** the 4 network threads that Weft uses there can be full, and then packets come seconds late. Set `netty-threads` in `spigot.yml` to 6 or more. Seen with Weft for 1.21.11, whose code is the same there.
- **Rare cases by reading the code, never seen:** if a plugin breaks a block far away in just the moment in which it changes by itself, and another plugin listens to that event, a chorus flower, a melon or pumpkin stem, leaves of a growing tree, water around a sponge, or a sweet berry bush that a fox eats from may be written once more after it was taken.
