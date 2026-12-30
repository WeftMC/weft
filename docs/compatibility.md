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

**With 40 bots and all comparisons switched on,** a few minutes each: a town, players far apart, the Nether and the End, players who die, are sent elsewhere and fall out of the world, many things at once, a fight, and one thread. 30.3 billion comparisons, no crash, and never back to one thread. With the code of this release it was 6.7 billion, and none differed, nor with the two builds before. With an earlier build, two single comparisons differed, and both were looked into: the inner note of a resting item that it touches a wall, which is neither sent nor saved, and the list of who carries a map, asked while one of them died. Neither changes anything that a player sees.

**In a fight with 21 plugins and 169 scripts** the scripts counted all kills and deaths right: 40 bots for three minutes, and 100 bots for ten minutes with 1,228 kills. No marked item was there twice. 18 of 331 marked items were gone, each time because a script cancelled the drop of a player with a full inventory. That happens on Paper too. With the code of this release 40 bots fought once more for three minutes: all 193 deaths in the arena were counted, and none of 107 marked items was there twice. 2 were gone, because a script cancelled the drop of a player whose inventory was full. On Paper such an item is gone as well. With an earlier build all 195 deaths in the arena were counted in such a fight, and none of 140 marked items was there twice. 5 were gone, 4 of them in the same way. The fifth was on the mouse cursor of a player who died. Paper puts such an item back into the inventory after it has made the drops, and then empties the inventory.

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

**A plugin that takes something away in the middle of an event about something else.** With several threads, the thread of an area waits while the main thread asks the plugins. In that time a plugin can break, empty or kill just what the area is working on. Build 1 then wrote back what it had read before. This build looks again. A test plugin provokes it without a break, in 24 places with 60 villagers each, with the default settings. On Paper, and with `one-thread=true` also in build 1, all of these were 0.

| What a plugin does in that moment | Build 1 | This build |
|---|---|---|
| Doors, trap doors and bells that redstone switches: came back | 74 of 13,297 | 0 of 13,343 |
| Furnaces that light up or go out: came back | 107 of 5,581 | 0 of 5,528 |
| Blaze powder in a brewing stand: came back | 5 of 449,709 | 0 of 449,872 |
| Dirt, eggs and TNT in a dispenser: taken out and thrown all the same | 127 of 5,369,796 | 0 of 5,371,249 |
| Wood in a crafter: taken out and made into planks all the same | 16 of 3,582,227 | 0 of 3,575,373 |
| Meat on a campfire: taken and cooked all the same | 2 of 102,968 | 0 of 102,820 |
| Items that a hopper picks up from the ground beside a comparator: twice | 32 of 3,100 | 0 of 3,124 |
| Items in hoppers, composters and bookshelves: too many | 8 of 210,351 | 0 of 208,463 |
| Mobs that are killed while they turn into another one: died and turned | 47 of 2,005 | 0 of 2,007 |
| Bees that are killed on their way into the hive: in the hive all the same | 32 of 3,039 | 0 of 3,026 |
| Endermen that are killed while they put a block down or take one: block twice or lost | 169 of 19,386 | 0 of 19,556 |
| Copper golems that are killed while they put something into a chest: twice | 32 of 793 | 0 of 786 |
| Blocks put where a tree grows by bone meal: written over | 19 of 1,519 | 0 of 1,515 |
| Blocks put into a nether portal that is being lit: written over | 65 of 2,978 | 0 of 3,039 |

The same with settings that make such moments frequent:

| What a plugin does in that moment | Build 1 | This build |
|---|---|---|
| Hoppers and droppers beside a comparator that are broken while they move something: items twice or lost | 2,468 of 14,768 | 0 of 5,697 |
| Dispensers that are broken while they place a shulker box: the box was there twice, with what is in it | 3,277 of 3,297 | 0 of 2,746 |
| Ore that the TNT of a player blows up and somebody breaks in that moment: dropped twice | 12,219 of 12,219 | 0 of 12,428 |
| Dragon's breath that is taken out of a brewing stand while it brews: came back | 3,573 of 3,573 | 0 of 2,706 |
| Full composters that are broken while a villager empties them: came back | 3,799 of 3,799 | 0 of 1,159 |
| Copper golems that are killed while they carry an item to a chest: item twice or lost | 193 of 329 | 0 of 140 |
| Endermen that are killed while they put a block down or take one: block twice or lost | 172 of 172 | none any more: nobody can come in between |
| Pandas and piglins that are killed while they let something fall: item twice | 23,457 of 23,524 | 0 of 9,537 |
| Villagers who get other trades while they restock, sculk beside which something dies: exceptions, and a while on one thread | 184 of 184 | 0 of 3,524 |

Dispensers, ore, brewing stands, composters, pandas, piglins, villagers and sculk were tried on Paper too. Nobody waits there, so the plugin did it at any moment. Nothing was there twice and nothing came back, except shulker boxes: 87 of 16,963 were there twice. With `one-thread=true` it was 67 of 11,608, as on Paper, and with several threads none of 9,127.

In a wider test a plugin hears almost every event, and in the middle of it takes blocks and items away or puts others there, somewhere else, with nearly every kind of block and thing that does something by itself:

- Blocks of pistons and sensors: in build 1, 1,081 blocks that had been taken away came back, of 103,557 changes. Now none of 103,266, on Paper 1 of 89,138. In five more runs with other random numbers, four of them with a plugin that cancels a quarter of all events, it was 3 of 462,180, all of them pistons, and on Paper 1 of 157,460. A sticky piston still pulls away what a plugin has just put in front of it: 252 times here, 205 times on Paper.
- Items, things and mobs: in build 1, 103 were there twice, or there again after they had been taken, of 51,747. Now none of 51,200, and on Paper none of 39,368.

**A plugin that forbids or changes the trades of villagers** (`VillagerAcquireTradeEvent`) is asked about each trade, as on Paper. 120 villagers and 48 wandering traders, whom nobody had asked for their trades, were saved, unloaded and loaded with their land. Once each chunk was saved every 5 seconds, once every 5 minutes. A plugin that changes all trades, one that forbids them and one that reads blocks meanwhile were asked about all 168 each time, and no other trade was in the files after the stop. With 40 bots in a village, villagers without a job found one: at the stop 98 of them had trades, all from the plugin. The same with 40 bots who each sat in a boat with a farmer, who is saved with the player.

**Skript:** see [below](#skript).

**Worlds on the disk:**

- Land with chests and armor stands is unloaded and loaded again all the time, while the server saves it. With an earlier build, 40 of 6,734 chests had lost what was in them in one run and 42 of 6,650 in another, and 20 and 21 armor stands were gone. Since the repair nothing was lost in any run, with normal and with slowed processors, nor in three runs with the code of this release, which looked at 11,186 chests each, and on Paper nothing in two. 7,784 chests and 3,892 armor stands were looked at in each of the others.
- A plugin moves, changes and takes away about 400 animals, items, boats and carts and 6,700 blocks for a minute, while land is unloaded and saved all the time and worlds come and go. Then the server stops, and a new start counts everything: nothing twice in nine runs with an earlier build, and nothing lost in eight of them. In the other one, 1 of 400 was not found, a pig that had been teleported 6 ticks before the stop. Most likely that was the test: it did not open land that was never generated, and could overlook what had been sent there, on Paper too. It opens such land now, and nothing was lost in three runs since, nor in one with the code of this release. In another test 900 pigs were teleported in the last 10 ticks before a stop, 300 of them to such land, and all were there after the new start. With the process killed right after `save-all flush`, 11 things were missing that had been teleported in the last seconds, on Paper 17.
- 3,072 numbered items, cows and armor stands and 384 chests stood at the borders of 384 chunks. These were unloaded and loaded again up to 32 times each, while a plugin loaded other land all the time. Then the server stopped in the middle of it, and a new start counted. In two runs with the code of this release everything was there once, nothing lost, nothing twice.
- **A plugin that loads very many chunks without a break,** with 3 GB of memory, for 30 to 90 seconds each: 500 chunks in every tick, new land and land that exists already with 50 on the way at a time, the same with 200, and a plugin that asks again and again whether a chunk exists. Before the repair up to 293,000 chunks waited to be unloaded, the memory was full, and the server went down to 3 ticks per second. Now it stays at 20. At most 40,500 chunks waited, on Paper 9,500, and at most 1.8 GB were in use after a garbage collection, on Paper 1.2 GB.
- 96 pieces of data that plugins keep in worlds, chunks and things, and 6,244 points of interest (beds, workplaces, bells): as on Paper after a stop and after a kill.
- Worlds of 1.20.1 and 1.21.4 opened by both: the same, apart from a few blocks of water, lava and plants that also differ between two runs of Paper. A world made by Weft 1.21.4 looked the same to Weft and to Paper.
- A world of build 1 was opened by this one and then by Paper: chests, signs, spawners, animals, scores, boss bars and the world border were as before.
- Starts with a new world, with `one-thread=true` and with `-Dweft.all=false`: no errors.

**On Linux** with 8 virtual processors, an earlier build, the bots on the same machine:

- One server ran for 66 minutes with 21 plugins and 169 scripts and 60 to 160 bots, in turn in a town and in a fight. Six threads ran the tick to the end and nothing crashed. The scripts counted all 2,925 kills between players. None of 383 marked items was there twice. 48 were not found where they should be: 41 were thrown with a full inventory while a script cancelled the drop, 6 were in the inventory when the player came back, and one was on the cursor of a player who died with a chest open, which Paper loses in the same way.
- With 160 bots in the fight the network threads were full, see [Known and open](#known-and-open).
- One hour with 60 bots in a town and 101 scripts of Skript 2.16.2: no error, always on several threads.
- Stopped in the middle of a tick, twice: all chunks and player files could be read, and all marked items were in their place.
- 40 bots with all comparisons on, in a fight and in a town: 4.3 billion comparisons. One differed, in a check that counts how often helper threads are woken. The check was wrong and is repaired.
- 100 bots joined within 20 seconds and left at once, three times: nobody was left over.

**Weft's own tests:** 517 tests with the default settings, with all comparisons, with one thread and with everything switched off. None failed. Tests of something that is switched off stand aside: 1 with the default settings, 7 with all comparisons, 55 with one thread, 188 with everything off.

### Which build

With the code of this release: a plugin that takes something away in the middle of an event, 40 bots in a town, far apart, in the Nether and the End, who die, and in a fight with 21 plugins and 169 scripts, land that is saved while it is unloaded, moving things while land is unloaded, the chunk borders, the starts, the world of build 1, villagers and their trades, and Weft's own tests.

With build 1: 40 bots in a village and in boats, and other runs with villagers and their trades.

With an earlier one: the plugin that loads very many chunks. After that only the saving of a chunk and of a player was changed, and what this build repairs.

With the one before that: the world state, what clients get, the many things at once with 40 bots, beds and workplaces, leads, players and mobs that pick something up, and pistons. After these runs three more things were changed: how often the log says that the network threads are full, how many chunks are unloaded in a tick when very many wait, and that a chunk that has just been loaded waits until its area has finished its turn, also while the main thread waits for a chunk of another world.

With a still earlier one, which did not have the repair about pistons yet: the other runs with 40 bots, TNT cannons, maps, endermen, foxes and the other rows about two at the same thing.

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
- **Linux, and runs longer than a few minutes, with the code of this release.** The hours on Linux were with earlier builds.
- **Windows,** and Linux with more than 8 processors.
- **Plugins** that are not in the list above. Citizens had no release for 1.21.11 at hand.
- **Repairs found by reading the code only.** No test has shown these faults, before or after: End crystals and minecarts with TNT that are hit twice, falling blocks that land where a block has just been placed, two farmers at one plant, and two children from one pair. New in this build: the trades of a villager who rises a level, a brewing stand that is broken at the start of the brewing, turtle eggs that are laid where something has just been put, foxes at glow berries, blocks with silverfish near a mob that calls them, a copper golem that becomes a statue, blocks that an ender dragon breaks, the things of a player who dies, a player who is healed in the moment of his death, bone meal that a hopper takes out of a composter, and sculk catalysts and vaults that are taken away.
- **Phantoms, patrols, raids and wandering traders** were not counted against Paper.

## Known and open

- **Repaired in this build:** what a plugin had just broken, emptied or killed could come back, be there twice or be lost, when it did that in the middle of an event about something else. [How often](#what-was-checked-with-12111) stands in the tables above.
- **Repaired in build 1:** chests could lose what was in them, and armor stands and other entities could be gone, when the server saved a piece of land at the moment in which it was unloaded.
- **Repaired in build 1:** a plugin that loads very many chunks without a break, for example to draw a map of a whole world, could fill the server's memory until the server was very slow, because land that nobody needed any more was unloaded too slowly.
- **Very big fights with many items on the ground:** then the network threads can be full. What counts is players times items, not the number of players alone, because the server sends every item to everybody near it. It was seen with 130 to 160 players in one fight on 8 processors. The ticks go on, but packets wait, up to 25 seconds in a test, players who have died can respawn late, and some lose the connection. With Weft for 1.21.4, which sends items in the same way, it was over within half a minute when the items were cleared. More network threads (`netty-threads` in `spigot.yml`) only help if the machine has processors to spare. In the same test some were also kicked for flying, because their landing waited too. That is repaired, but the repair was tried on a server only with Weft for 1.21.4 and a network thread that was held up on purpose, not in such a fight. `/weft net` shows how long packets wait. More about it in [Options](options.md#network-threads).
- **A plugin that replaces a block in the event about that same block,** for example farmland that a mob tramples: the block of the plugin stays. Paper writes its own over it. Only with several tick threads.
- **A plugin that turns a door, a trap door, a bell or a furnace,** without taking it away, in the middle of an event about another one: the block can be turned back. In a test that does this without a break it happened 151 of 23,368 times, in build 1 184 of 23,356 times, on Paper never. No items are lost or doubled. Only with several tick threads.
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
- If very many chunks are no longer needed at once, or the disk cannot keep up, Weft unloads and saves them a little later than Paper. A villager without offers draws them when it is saved, so with the same seed the offers can differ from Paper's. `-Dweft.savegate=false` turns this off.
- If a mob throws an exception while several threads tick, it stays in the world at first, and Weft ticks on one thread for 5 seconds to look whether it happens there too. Paper removes it at once.
- Between two ticks, what others look and sound like (arm swings, sounds, particles, block cracks) can arrive up to about 25 ms later than on Paper, up to 50 ms when a network thread is nearly full. The order of the packets stays the same, and answers to a player's own actions are not held back.
- The locator bar is brought up to date once in a tick, not after each step of a move. The last position is the same.
- While a network thread is more than a second late and none of a player's moves arrives, the time in the air before the kick for flying does not run, for at most 600 ticks from one landing to the next. `-Dweft.net.lateflying=false` turns this off.
- An addon of Skript 2.15 or later that compares two texts with a gradient, rainbow or transition by `equals` can get "the same" where Paper says "not the same". Skript itself compares them in another way.
