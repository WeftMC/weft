# How close is Weft to Paper?

Everything on this page is about Weft for Minecraft 1.21.11 and Paper 1.21.11 build 133, unless it says otherwise. All tests were made with bots.

There are three kinds of optimizations.

| Kind | Which | How it was checked |
|---|---|---|
| **Identical results** | Most optimizations | The same scenes with the same random numbers on both servers, see below. |
| **Same odds only** | Random ticks (crops, leaves, fire, ice, snow) and natural spawning | They draw random numbers differently, so with the same seed other mobs appear and things grow in another order than on Paper. The odds were compared with Paper by counting, see below. |
| **Slightly different timing** | For example, how often chunk work is looked at within a tick, or many players who join together and come in over several ticks | By reading the code. |

**With several threads**, random numbers are drawn in another order, and things far from each other happen in another order. What a mob or a block may do does not change. With 4 or more processors this is the normal case.

If even the random numbers have to match Paper, use Paper's code with `-Dweft.all=false`.

## What was checked with 1.21.11

On a Mac with 18 processors and Java 21, unless it says Linux. Weft ran with several threads and its default settings unless it says otherwise. "Compared" means that Weft computed both its own way and Paper's while the server ran (`-Dweft.verify=true`). Which of this was made with the code of this release and which with earlier builds stands [at the end of this section](#which-build).

**Against Paper 1.21.11:**

- **World state:** 12 small scenes (mobs, villagers, minecarts, hoppers, redstone, water and others) with the same random numbers ended as on Paper. World and packets were compared 542 times, always the same. This needs one thread and Paper's way of drawing random numbers, so it says nothing about several threads.
- **What clients get:** four clients go through a fixed sequence of steps (join, walk, talk, blocks, redstone, menus, entities, maps, fight, teleports), and their packets, about 16,500 in each run, and the answers of the API are compared. As on Paper, apart from the order inside one tick, what is chance on Paper as well, and what stands below under [What plugins can notice](#what-plugins-can-notice).
- **Blocks that clients see:** 50 clients in a town with all their blocks around them, 550 to 590 million blocks compared in each run. No change was lost, as on Paper.
- **Maps that a plugin draws,** with nine clients in several places: 484 maps compared, no wrong picture and no wrong mark.
- **New land:** in all three dimensions, with normal, amplified and large biome worlds and also far from the center, every step of the generation was compared with Paper's: no difference. Paper opened the worlds that Weft had made without an error. Which of two neighbouring chunks gets its trees and ores first is chance on Paper too. That is why two worlds with the same seed are never quite the same: 0.17 % of the blocks of the overworld differed between two runs of Paper, and 0.31 % between Paper and Weft.
- **How often mobs appear:** counted with 16 players in three dimensions. Of 10 categories of mobs each appeared as often as on Paper within chance, for example 215,569 monsters in the overworld and 216,104 on Paper.
- **How often things grow:** 47 kinds of crops, plants, trees, leaves, copper, ice, fire and others, 12,000 ticks a run, three runs in dry weather and four in rain on each server: as on Paper within chance.
- **TNT cannons:** 18 shots of 32 charges, while other places were busy. All charges went off in the same tick in every shot, as on Paper, and the shots flew about as far (143, 138 and 134 blocks in three runs, on Paper 161, 135 and 133).
- **A fixed fight with 21 plugins and 169 scripts** of Skript 2.14.3: the clients got the same 856 lines, and the 33,534 variables of the scripts were the same.

**With 40 bots and all comparisons switched on,** a few minutes each: a town, players far apart, the Nether and the End, players who die, are sent elsewhere and fall out of the world, many things at once, a fight, and one thread. 12.4 billion comparisons, 3.8 billion of them with the code of this release, no crash, and never back to one thread. Two single comparisons differed, both with the code of this release, and both were looked into: the inner note of a resting item that it touches a wall, which is neither sent nor saved, and the list of who carries a map, asked while one of them died. Neither changes anything that a player sees.

**In a fight with 21 plugins and 169 scripts** the scripts counted all kills and deaths right: 40 bots for three minutes, and 100 bots for ten minutes with 1,228 kills. No marked item was there twice. 18 of 331 marked items were gone, each time because a script cancelled the drop of a player with a full inventory. That happens on Paper too.

**Two at the same thing in the same moment, and plugins that take or change something in just the wrong moment.** These are the places where several threads could go wrong. The tests provoke them on purpose:

| What | On Weft |
|---|---|
| Two mobs that take the same item | twice: 0 of 28,000 |
| A cart and an allay that take the same item, two arrows that hit the same item frame | twice: 0 of 28,000 each |
| Two endermen that take the same block | twice: 0 of 16,800 |
| Two foxes at the same berry bush | too many berries: 0 of 5,600 |
| Players whom a plugin kills or sends away while they pick something up | got it all the same: 0 of about 130,000 |
| Mobs that die while they pick something up | item lost: 0 of about 2,500 |
| Villagers and the last free bed or workplace | with two owners: 0 of 546 and 0 of 346 |
| Several animals on leads at one fence, after loading | knots too many: 0 of 1,600 |
| Pistons in front of which a plugin changes a block | did not move, or lost their block: 0 of 1,920 |
| Swapping hands while a plugin takes the items | came back: 0 of 232,570 |
| Armor stands, item frames, placed blocks, campfires, the same way | came back or too many: 0 of 3,567, 0 of 11,644, 0 of 225,344 and 0 of 6,339 |
| Blocks that break or fall by themselves, 12 kinds | twice or lost: 0 |

**Skript:** see [below](#skript).

**Worlds on the disk:**

- A plugin moves, changes and takes away about 400 animals, items, boats and carts and 6,700 blocks for a minute, while land is unloaded and saved all the time and worlds come and go. Then the server stops, and a new start counts everything: nothing lost, nothing twice in three runs. With the process killed right after `save-all flush`, 11 things were missing that had been teleported in the last seconds, on Paper 17.
- 96 pieces of data that plugins keep in worlds, chunks and things, and 6,244 points of interest (beds, workplaces, bells): as on Paper after a stop and after a kill.
- Worlds of 1.20.1 and 1.21.4 opened by both: the same, apart from a few blocks of water, lava and plants that also differ between two runs of Paper. A world made by Weft 1.21.4 looked the same to Weft and to Paper.
- A world of the build before was opened by this one and then by Paper: chests, signs, spawners, animals, scores, boss bars and the world border were as before.
- Starts with a new world, with `one-thread=true` and with `-Dweft.all=false`: no errors.

**On Linux** with 8 virtual processors, an earlier build, the bots on the same machine:

- One server ran for 66 minutes with 21 plugins and 169 scripts and 60 to 160 bots, in turn in a town and in a fight. Six threads ran the tick to the end and nothing crashed. The scripts counted all 2,925 kills between players. None of 383 marked items was there twice. 48 were not found where they should be: 41 were thrown with a full inventory while a script cancelled the drop, 6 were in the inventory when the player came back, and one was on the cursor of a player who died with a chest open, which Paper loses in the same way.
- With 160 bots in the fight the network threads were full, see [Known and open](#known-and-open).
- One hour with 60 bots in a town and 101 scripts of Skript 2.16.2: no error, always on several threads.
- Stopped in the middle of a tick, twice: all chunks and player files could be read, and all marked items were in their place.
- 40 bots with all comparisons on, in a fight and in a town: 4.3 billion comparisons. One differed, in a check that counts how often helper threads are woken. The check was wrong and is repaired.
- 100 bots joined within 20 seconds and left at once, three times: nobody was left over.

**Weft's own tests:** 482 tests with the default settings, with all comparisons, and with one thread. None failed. Tests of something that is switched off stand aside: 1 with the default settings, 7 with all comparisons, 32 with one thread.

### Which build

With the code of this release: the world state, what clients get, the town, the Nether and the End and the many things at once with 40 bots, the starts, the world of the build before, beds and workplaces, leads, players and mobs that pick something up, pistons, and Weft's own tests. After these runs only one thing was changed: how often the log says that the network threads are full.

With the build right before the last repair, which was about pistons: the other runs with 40 bots, TNT cannons, maps, endermen, foxes and the other rows about two at the same thing.

Everything else was made with earlier builds of 28 and 29 December. Nearly all that was changed since then are repairs.

## Skript

All 27 releases from 2.10.0 to 2.17.2 are known to Weft and run faster. `-Dweft.skript=false` leaves Skript as it is.

- **Each release** ran 101 scripts with four bots on Paper and on Weft. What the players saw (337 lines), what the scripts did (253 lines, 252 with 2.17) and the errors while loading were the same. Weft compared its shortcuts with Skript's own way about 79 million times in these runs, no difference.
- The newest release of each line (16 of them) and all three of 2.17 also ran scripts for texts, numbers, lists, functions, items and entities, among them about 9,900 lines about things that are new since 1.21.5 (happy ghast, copper golem, mannequin, nautilus, new item components). Same results, except where Skript itself is random: in 2.12.0 to 2.12.2 a baby zombie does not count as a monster, and 2.15.0 to 2.15.3 name some variables after an object in memory.
- **2.17.0 to 2.17.2:** Skript's own tests gave the same results as on Paper, 794 passed and the same 4 failed. They are the tests of 2.16.2, those of 2.17 were not at hand. With 2.17.2, 40 bots also fought for a minute and a half with 19 plugins and 169 scripts. The parts of these that need SkBee did not load, on Paper either.
- **SkBee with Skript 2.15 and later is not checked.** The versions of SkBee that were tried (3.11.3, 3.12.0, 3.12.3 and 3.16.1) do not work with them on 1.21.11, on Paper either. SkBee 3.12.3 ran with Skript 2.10 to 2.12, without its NBT parts, which it switches off on 1.21.11. SkBee 3.16.1 ran with 2.13 and 2.14.

## Plugins on 1.21.11

These ran on Paper and on Weft, most of them all together.

| Plugin | On Paper 1.21.11 and on Weft |
|---|---|
| GrimAC 2.3.74, ViaVersion 5.13.2 | run, and Weft has shortcuts for these files |
| ProtocolLib 5.4.0 | runs and says that it has not been tested with 1.21.11. Weft has shortcuts for this file |
| Skript 2.10.0 to 2.17.2 | run, and Weft has faster ways for these files |
| skript-reflect 2.6 to 2.6.3, skript-placeholders 1.7.0 and 1.7.1 | run |
| SkBee 3.12.3 and 3.16.1 | run with Skript up to 2.14.3, not with newer ones |
| LuckPerms 5.5.95, Vault 1.7.3, EssentialsX 2.22.1 with Chat and Spawn, PlaceholderAPI 2.12.3, GriefPrevention 16.18.5, ChestShop 3.13-pre-1, CoreProtect 24.1 | run |
| FastAsyncWorldEdit 2.16.3, WorldGuard 7.0.13 together with it | run |
| FancyHolograms 2.10.1, FancyNpcs 2.10.1, DecentHolograms 2.9.9 | run |

Other files, also newer ones of the same plugins, get no shortcuts and are left as they are.

## Not checked

- **Real players and real clients**, and signing in with online mode.
- **Runs longer than a few minutes with the code of this release.** The hours on Linux were with an earlier build.
- **Windows,** and Linux with more than 8 processors.
- **Plugins** that are not in the list above. Citizens had no release for 1.21.11 at hand.
- **Repairs found by reading the code only.** No test has shown these faults, before or after: End crystals and minecarts with TNT that are hit twice, falling blocks that land where a block has just been placed, two farmers at one plant, a bee that dies on its way into the hive, and two children from one pair.
- **Phantoms, patrols, raids and wandering traders** were not counted against Paper.

## Known and open

- **Very big fights:** with more than about 130 players in one fight on 8 processors, the network threads are full. The ticks go on, but packets wait, up to 25 seconds in a test, players who have died can respawn late, and some lose the connection. In the same test some were also kicked for flying, because their landing waited too. That is repaired, but the repair was tried on a server only with Weft for 1.21.4 and a network thread that was held up on purpose, not in such a fight. `/weft net` shows how long packets wait. More about it in [Options](options.md#network-threads).
- **A plugin that replaces a block in the event about that same block,** for example farmland that a mob tramples: the block of the plugin stays. Paper writes its own over it. Only with several tick threads.
- **Mobs far from all players** wake up for a moment now and then. If a world is split into many areas, they may do that a little less often than on Paper. With Weft for 1.21.4 it was up to 17 % less for mobs that move, and up to a third less for mobs that stand still. It was not counted with 1.21.11.
- **Somebody who really flies** and also fills his network thread is thrown out up to 30 seconds later than on Paper.
- **Stopping while new land is being made:** the line "Accessing poi chunk off-main" can be in the log. Seen once. The code is Paper's, but it was not seen on Paper.
- **Seen, not explained:**
  - The event `PlayerAttemptPickupItemEvent` came more often than on Paper in a wild test (2,699 to 4,154 times, on Paper 1,840 to 2,399). No item was picked up twice.
  - A player whom a plugin kills and respawns within one tick can have one turn too many in that tick.
  - The check of packets that are sent together differed 2 times in 28,558, in one run. It did not come back in any later run.

## What plugins can notice

- `Bukkit.getName()` returns `Weft`, not `Paper`. `ServerBuildInfo.isBrandCompatible` says yes to Paper.
- While helper threads are at work, events of places far from each other can come in another order. `one-thread=true` in `config/weft.properties` turns this off.
- When many players are ready to join at once, they come in over several ticks, at least one in each. `-Dweft.join.queue=false` turns this off.
- When very many players leave at once, the last ones stay in the world for up to about 2 seconds longer. `-Dweft.leave.queue=false` turns this off.
- The internal numbers of entities (`getEntityId`) are handed out in blocks of 16 for each area, so they do not simply count up.
- After a respawn or a far teleport the first chunks arrive 1 to 3 ticks earlier than on Paper.
- If a plugin edits chunk data directly through server internals, random ticks may notice the changed blocks a few seconds late.
- If the disk cannot keep up, Weft saves chunks a little later. A villager without offers draws them when it is saved, so with the same seed the offers can differ from Paper's. `-Dweft.savegate=false` turns it off.
- If a mob throws an exception while several threads tick, it stays in the world at first, and Weft ticks on one thread for 5 seconds to look whether it happens there too. Paper removes it at once.
- Between two ticks, what others look and sound like (arm swings, sounds, particles, block cracks) can arrive up to about 25 ms later than on Paper, up to 50 ms when a network thread is nearly full. The order of the packets stays the same, and answers to a player's own actions are not held back.
- The locator bar is brought up to date once in a tick, not after each step of a move. The last position is the same.
- While a network thread is more than a second late and none of a player's moves arrives, the time in the air before the kick for flying does not run, for at most 600 ticks from one landing to the next. `-Dweft.net.lateflying=false` turns this off.
- An addon of Skript 2.15 or later that compares two texts with a gradient, rainbow or transition by `equals` can get "the same" where Paper says "not the same". Skript itself compares them in another way.
