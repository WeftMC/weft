# How close is Weft to Paper?

Everything on this page is about Weft for Minecraft 26.2 and Paper 26.2 build 135, unless it says otherwise. All tests were made with bots.

There are three kinds of optimizations.

| Kind | Which | How it was checked |
|---|---|---|
| **Identical results** | Most optimizations | The same scenes with the same random numbers on both servers, see below. |
| **Same odds only** | Random ticks (crops, leaves, fire, ice, snow) and natural spawning | They draw random numbers differently, so with the same seed other mobs appear and things grow in another order than on Paper. The odds were counted on both servers, see below. |
| **Slightly different timing** | For example, how often chunk work is looked at within a tick, or players who join together and come in one per tick | By reading the code. |

**With several threads**, random numbers are drawn in another order, and things far from each other happen in another order. What a mob or a block may do does not change. With 4 or more processors this is the normal case.

If even the random numbers have to match Paper, use Paper's code with `-Dweft.all=false`.

## What was checked with 26.2

On a Mac with 18 processors and Java 25. Weft ran with several threads and its default settings unless it says otherwise. "Compared" means that Weft computed both its own way and Paper's while the server ran (`-Dweft.verify=true`). Which of this was made with the code of this release and which with earlier builds stands [at the end of this section](#which-build).

**Against Paper 26.2:**

- **World state:** 12 small scenes (mobs, villagers, minecarts, hoppers, redstone, water and others) with the same random numbers ended as on Paper. World and packets were compared 542 times, always the same. This needs one thread and Paper's way of drawing random numbers, so it says nothing about several threads.
- **New land:** 167 areas in 22 worlds, in all three dimensions. Blocks, biomes, structures and height maps were compared 153,794 times, always the same: with the default settings, with all comparisons, and with everything turned off. With an earlier build of this version also beside land from 1.21.11: of 2,060 saved chunks 2,058 were the same to the byte, and two differed only in the random number that names an entity.
- **What clients and plugins get:** test plugins go through fixed steps (blocks, chests, menus, mobs, riding, portals, maps, scoreboards, joining, spears and others), and the packets of the clients and the answers of the API are compared: about 37,000 packets and 104 answers in two sequences, 584 values that a server tells about itself, and 507 answers in scenes with the newer things of the game. As on Paper, apart from the order inside one tick, what plugins move by chance, and what stands below under [What plugins can notice](#what-plugins-can-notice). 1,574 maps, in the hand and in item frames, were the same pixel by pixel. Two things are left: after three players had gone back to the configuration together, 2 of 30 arrows of the locator bar pointed at the chunk and not at the block until somebody moved, in 4 of 7 runs; and once a client had another angle for the head of a ghast than the server, which did not come again and has no explanation yet.
- **How often mobs appear:** 23 players stand in 23 different biomes, three runs by day and three by night of 4,000 ticks each. About 22 million places that the game tried and mobs that appeared were counted on each server, 517 kinds of numbers by day and 508 by night, and they agree within chance.
- **How often things grow:** 48 kinds of crops, plants, trees, leaves, copper, ice, snow, fire and others, 12,000 ticks a run, five runs in dry weather and eight in rain on each server: as on Paper within chance.
- **TNT cannons:** six shots on each server. All charges of a shot went off in the same tick on both, the 83rd after lighting. The shots flew 50 to 132 blocks, on Paper 2 to 142: chance, on Paper too.
- **A fight with fixed dice:** a fight of four clients with 17 plugins, 169 scripts of Skript 2.17.2 and the same dice every time. The clients got the same 856 lines as in one of two runs of Paper. All 33,532 variables of the scripts were the same. The other run of Paper differs from both in 20 variables.
- **Skript:** scripts without players that ask for numbers, texts, lists, functions, places, items and entities gave the same 18,600 lines on Paper and on Weft, with each of the eleven releases from 2.15.0 to 2.17.2 and with every trigger compiled. Skript's own tests, 796 of 2.16.2 and 798 of 2.17.2, ended the same on both: 1 and 4 fail, on Paper too.

**With 40 bots and all comparisons switched on,** 3 minutes or less each:

- a town, players far apart, the Nether and the End, players who die, are sent elsewhere and fall out of the world, many things at once, a fight, and one thread: 8.1 billion comparisons, no difference, no crash, and never back to one thread by itself
- groups of 5 to 15 players who leave a crowd in one tick, join in waves, and change worlds, with 15 plugins and 169 scripts: nobody invisible, twice or in the wrong world, and none of the marked items twice.
- a fight with 17 plugins and 169 scripts of Skript 2.17.2: 2.2 billion comparisons, no difference, and no event off the main thread. The scripts counted all 203 kills and deaths right. Of 92 marked items none was there twice and 6 were gone, each time because a script cancelled the drop of a player with a full inventory. On Paper it was 3 of 108, for the same reason. An earlier build also ran this with Skript 2.16.2, with the same outcome

**Items and blocks that a plugin takes in just the wrong moment.** A test plugin takes the items and blocks of players far away all the time, which is where several threads could go wrong. What went wrong in builds before `26.2-build.1`, none of which was public, and afterwards:

| What | Before | Afterwards |
|---|---|---|
| Cactus, TNT, rails, torches in water, doors, trap doors, lightning rods, ore, leaves, blocks moved by pistons: items twice or lost | - | 0 of 610,069 |
| Coral that dries out: items twice | 45 of 116,700 | 0 of 60,714 |
| Wheat: items twice | 2 of 3,774 | 0 of 2,563 |
| Pressure plates: items twice | 231 of 118,026 | 0 of 60,864 |
| Falling sand, gravel and anvils: twice or lost | - | 0 of 117,582 |
| Blocks beside a sponge that takes up water: written over | 26 of 27,692 | 0 of 16,170 |
| Eggs, tripwires, plants, trees, berries, suspicious sand: came back | - | 0 of 60,580 |
| Item frames without a wall: dropped twice | 132 of 21,610 | 0 of 21,856 |
| Boats in a cactus: dropped twice | 597 of 38,304 | 0 of 38,304 |
| Hives that a bee is just leaving: came back | 48 of 38,304 | 0 of 38,304 |
| Items that a hopper puts into a composter: lost | 9 of 38,304 | 0 of 38,304 |
| Hits on players who had been sent thousands of blocks away meanwhile | 162 | 0 |
| Hits by players who had been sent away meanwhile | 48 | 0 |
| Marks of players on a map: jump to and fro while nobody moves | in 11 of 1,416 ticks | in 0 of 1,416 |
| Minecarts with TNT and End crystals that are hit twice in one tick: exploded twice | - | 0 of 1,152 |
| Pistons whose blocks a plugin changes while they are about to push or pull: stand still, or go back without the block | 702 of 3,840 | 0 of 3,840 |
| Beds and workplaces of villagers: one for two of them | 103 of 1,085 | 0 of 1,085 |
| Animals that come from the disk on leads at one fence: two knots | 51 of 3,000 | 0 of 3,000 |
| Blocks that two endermen take at once: both have it | 155 of 16,800 | 0 of 16,800 |
| Items picked up by a player who has just been killed or sent to another place | 51 of 527,460 | 0 of 524,352 |
| Items that a mob picks up while it dies: lost | 5 of 3,743 | 0 of 3,706 |
| What players swap, place, hang into frames, give to armor stands and put on campfires, also when these are hit: came back or too many | - | 0 of 28,402 |
| Hoppers and droppers beside a comparator that are broken while they move something: items twice or lost | 2,544 of 15,944 | 0 of 4,532 |
| Dispensers that are broken while they place a shulker box: the box was there twice, with what is in it | 4,414 of 4,436 | 0 of 8,870 |
| Ore that the TNT of a player blows up and somebody breaks in that moment: dropped twice | 16,400 of 16,400 | 0 of 41,488 |
| Dragon's breath that is taken out of a brewing stand while it brews: came back | 5,364 of 5,364 | 0 of 7,601 |
| Copper golems that are killed while they carry an item to a chest: item twice or lost | 225 of 450 | 0 of 131 |
| Endermen that are killed while they put a block down: block twice or lost | 150 of 150 | none in 1,092 blocks taken or put |
| Pandas and piglins that are killed while they let something fall: item twice | 32,450 of 32,566 | 0 of 27,802 |
| Things that a plugin takes away while they come into the world: stayed | 55 in 35,596 moments | 0 in 271,795 |
| Full composters that are broken while a villager empties them: came back | 9,882 of 9,882 | 0 of 4,414 |

The row with doors and trap doors counts items. The numbers before were made with settings that make such moments frequent.

**Changed in the middle of an event about something else.** A plugin hears of something, and in that event it breaks a block, takes an item or kills a mob far away. While an area waited for such an event, it kept what it had seen before, and in `26.2-build.1` it could write that back. This is repaired. The same test for both builds, with the default settings and with several threads:

| What | `26.2-build.1` | Now |
|---|---|---|
| Doors that were taken away while a signal opened them: stood there again | 31 of 9,236 | 0 of 9,276 |
| Trap doors, the same | 41 of 9,221 | 0 of 9,157 |
| Blaze powder that was taken out of a brewing stand while it lit: too much of it | 20 of 947,145 | 0 of 947,974 |
| Mobs that were killed while they turned into another one: turned all the same, after their loot had fallen | 131 of 4,223 | 0 of 4,241 |
| Bees that were killed on their way into the hive: in the hive all the same | 101 of 6,404 | 0 of 6,235 |
| Blocks that were put into a nether portal while it was lit: gone | 181 of 6,273 | 0 of 6,201 |
| Leaves that a plugin made to stay while they decayed: gone | 15 of 4,474 | 0 of 4,424 |
| Blocks that were put in the place of the head of a sticky piston while it went back: gone | 283 of 283 | 0 of 1,088 |

On Paper 26.2 and with `one-thread=true` it was 0 each time. The last row cannot happen there at all: nobody comes between.

The same test with other things showed no fault, neither in `26.2-build.1` nor now: ice that melts, bells, furnaces, saplings, campfires, dispensers, eggs, TNT, crafters, hoppers, bookshelves, endermen, copper golems, turtles, water, cactus, silverfish, pistons that are taken away, and leaves that decay under a block that was put there. Composters showed one only with settings that make every event wait: 46 bone meal too many of 55,134 with `26.2-build.1`, now 0 of 55,180. In jukeboxes that a hopper fills there was 1 record too many of 29,820 with `26.2-build.1` and none of 30,255 now. A copper golem that is dying can still become a statue: 407 of 3,828, on Paper 155 of 1,690.

In a wider test a plugin hears almost every event, and in the middle of it takes blocks and items away or puts others there, somewhere else, with nearly every kind of block and thing of the game that does something by itself:

- Blocks of pistons, furnaces, sensors, vaults and others: 254 written over and 0 came back, of 103,023 blocks and places that were changed in such a moment. In a build before `26.2-build.1` 973 were written over and 1,026 came back, of 103,152. On Paper it was 216 and 1 of 88,204: a sticky piston pulls what has just been put in front of it. A run three times as long had 781 written over and 1 back of 316,383, on Paper 694 and 3 of 273,020. A few of those on Weft were pistons that were just breaking something, which does not happen on Paper.
- Items and things: nothing twice and nothing back, of 90,496 blocks, things and mobs that were taken away in such a moment. With `26.2-build.1` it was the same with 271,795 of them, but 4 times a mob that the plugin had taken away still let the item fall that it held, because it finishes its step. The code of Paper reads the same, but there it was not seen in 69,592 such moments. With this release it came 2 times in 138,774 further changes, both times a dolphin.
- The same with more kinds of blocks, with a build before `26.2-build.1`: 4 written over and 111 back of 75,789, on Paper 2 and 28 of 25,807. Most of these are water and lava that flow back, and turtles that lay eggs.

In another test a plugin takes or changes the blocks of 10,368 small places while water, sand, pistons, plants, mobs and others are at work there. Afterwards what clients saw was compared with the server at 10,240 of them: 50 blocks were wrong, on Paper 56.

**Worlds on the disk:**

- A new world, a world of Paper 26.2, a world of 1.21.11, `one-thread=true` and `-Dweft.all=false`, each started, stopped and started again: no errors.
- A world of 26.3 does not open with 26.2, on Paper neither: the start stays at "Preparing spawn area".
- A plugin moves, changes and takes away about 400 pigs, armor stands, items, boats and carts and 6,600 blocks for a minute, while land is unloaded and saved all the time and worlds come and go. Then the server stops, and a new start counts everything. In two runs, one of them read by Paper afterwards: nothing lost, nothing twice, no block different. In each run the test lost track of 7 pigs that had sat in boats and found them after the new start. On Paper alone it was the same with 8 pigs.
- The same with everything on the borders of chunks or a hair beside them, in two of three runs while a plugin asks for land without a break, over 60,000 chunks a minute: nothing lost, nothing twice, no block different (1,181 things and 20,548 blocks). The test lost track of 6 to 10 pigs that had sat in boats and found them after the new start, on Paper of 6.
- The same with the process killed right after `save-all flush`: no block different, and 17 of the 403 things were missing that had been teleported in the last seconds. On Paper it was 15 of 398. Killed without saving first, 128 things were missing, 28 were there twice and 284 blocks were older, on Paper 150, 22 and 280.
- **Chests and armor stands in land that is saved in the moment in which it is unloaded:** a test plugin aims at just that moment all the time, with an autosave every 170 ticks and no delay before land is unloaded. No server is set up like that. Before the repair, 32 and 28 of 1,050 chests were empty in the files at the end of two runs, and 16 and 14 armor stands were gone. Now none was, in three runs with the code of this release, one of them with slowed down processors and one with all comparisons: 1,050 chests in the files each time, and 7,784 chests and 3,892 armor stands that were looked at when their land came back. The same on Paper, in one run.

**Very many chunks without a break:** a plugin on a server with 3 GB keeps 50 chunks on their way over a world that exists already, for 150 seconds. At most 21,892 chunks waited to be unloaded, they did not become more and more, and the server kept its 20 ticks a second. Before the repair there were up to 45,293, the memory was nearly full, and Weft loaded less than half as many chunks in the same time.
The same with 200 chunks on their way, and with 500 asked for in each tick, 40 seconds each: at most 9,926 waited, on Paper 9,490, and both kept 20 ticks a second.

**Weft's own tests:** 519 tests with the default settings, with all comparisons, with one thread and with everything switched off. None failed. Tests of something that is switched off stand aside: 1 with the default settings, 7 with all comparisons, 53 with one thread and 195 with everything off.

### Which build

With the code of this release: the chests in land that is saved while it is unloaded, the seven runs with 40 bots, the fight with 17 plugins and 169 scripts, the things on the borders of chunks, the starts, the table with `26.2-build.1` in it, the wider test below it but for its last line, the last nine lines of the first table (run again, 0 each time; the numbers in the table are those of `26.2-build.1`), and Weft's own tests.

With `26.2-build.1`: Skript 2.17.2 beside Paper (six sets of scripts, 23,833 lines and 110 saved variables, all the same), and the signal to end during the start and after it. After it only the repairs of the table with `26.2-build.1` in it came, and a few of the same kind.

With the build of the morning of 30 December: very many chunks without a break, pistons, carts with TNT, marks on maps, beds, workplaces, leads and what mobs and players pick up. After it only the repairs of the last nine lines of the first table came, those above, and a few of the same kind.

With builds of the day before: everything else. What has come since then is also how land is saved, how much of it is unloaded in one tick, and that a loaded chunk waits for the land beside it before it is put in.

## Not checked

- **Real players and clients of 26.2**, and signing in with online mode.
- **Linux and Windows.** All of this ran on macOS.
- **Long runs:** those on this page lasted a few minutes.
- **Old land with a density of its own** (from before 1.18), and plugins that make land.
- **Plugins** that are not in the list below.
- **Repairs found by reading the code only.** No test has shown these faults, before or after: trades that a plugin gives to a villager in the moment in which he rises a level, a player who is killed while a plugin hears that he is healed, silverfish that are killed on their way into a stone, turtles that lay eggs where somebody has just put a block, and potent sulfur, creaking hearts, trial spawners and copper golems that become a statue, when somebody takes them away in just the wrong moment.

## Plugins on 26.2

Each was started alone on Paper and on Weft. On both servers the same thing happened every time.

| Plugin | On Paper 26.2 and on Weft |
|---|---|
| LuckPerms 5.5.95, Vault 1.7.3, EssentialsX 2.22.1, PlaceholderAPI 2.12.3, GriefPrevention 16.18.5, ChestShop 3.13-pre-1, CoreProtect 24.1 | start |
| ProtocolLib 5.4.0, ViaVersion 5.13.2, GrimAC 2.3.74, Skript 2.15.0 to 2.17.2 (11 releases) | start, and Weft has shortcuts for these files |
| FastAsyncWorldEdit 2.16.3, WorldGuard 7.0.13 together with it | start |
| WorldEdit 7.4.2 | starts, and warns that it has not been tested with 26.2 |
| skript-reflect 2.6.3, skript-placeholders 1.7.1 | start |
| SkBee 3.16.1 with Skript 2.17.2 | starts, but parts of it fail |
| Residence 4.5.13.1 | ends the server, it is not made for 26.2 |
| ProtocolLib 5.3.0, Skript 2.14.3 and older, FancyHolograms 2.10.1, FancyNpcs 2.10.1, DecentHolograms 2.9.9 | do not start, they are not made for 26.2 |

Citizens could not be tried: its libraries were not at hand.

## What plugins can notice

- `Bukkit.getName()` returns `Weft`, not `Paper`.
- While helper threads are at work, events of places far from each other can come in another order. `one-thread=true` in `config/weft.properties` turns this off.
- When many players are ready to join at once, they come in over several ticks, at least one in each. `-Dweft.join.queue=false` turns this off.
- If a plugin edits chunk data directly through server internals, random ticks may notice the changed blocks late, after up to about 13 seconds.
- When very many players leave at once, the last ones stay in the world for up to about 3 seconds longer. `-Dweft.leave.queue=false` turns this off.
- If very many chunks are no longer needed at once, or the disk cannot keep up, Weft unloads and saves them over more ticks than Paper. `-Dweft.savegate=false` turns it off.
- If a mob throws an exception while several threads tick, it stays in the world at first, and Weft ticks on one thread for 5 seconds to look whether it happens there too. Paper removes it at once.
- Between two ticks, what others look and sound like (arm swings, sounds, particles, block cracks) can arrive up to about 25 ms later than on Paper, up to 50 ms when a network thread is nearly full. The order of the packets stays the same, and answers to a player's own actions are not held back.
- The locator bar is brought up to date once for all packets that wait, not once for each. The last position is the same.
- While a network thread is more than a second late and none of a player's moves arrives, the time in the air before the kick for flying does not run, for at most 600 ticks from one landing to the next. Paper kicks him for a landing that still waits in the queue. `-Dweft.net.lateflying=false` turns this off.

## Known and open

- **Pistons that break something:** if a plugin puts a block in front of a piston in the very moment in which that piston breaks something, for example a torch, the piston can write over the new block. A test that does such things without a break saw it 23 times in 725,610 changes, and never on Paper in 361,217. `26.2-build.1` does it too.
- **Dolphins:** if a plugin takes away a dolphin in the very moment in which it looks for its way, the item that it held can still fall. Seen 2 times in 138,774 changes of such a test.
- **Many players and many items on the ground in one fight:** the network threads can be full. There is no fixed number of players: what counts is players times items, because every item is shown to everybody within 96 blocks. The ticks go on, but packets wait, up to 26 seconds in a test, players who have died can respawn late, and some lose the connection. This was seen with Weft for 1.21.4 and 1.21.11, whose code is the same there, with about 140 bots in one fight on 8 processors and 5,000 to 9,000 items on the ground. With 26.2 nobody has tried a fight of that size. Fewer items on the ground help, and lower values under `entity-tracking-range` in `spigot.yml`, for example `misc: 32` and 48 for players, animals and monsters: things and players are then seen from less far away. More `netty-threads` only help if the machine has processors to spare. `/weft net` shows how long packets wait. More about it in [Options](options.md#network-threads).
- **Kicked for flying in such fights:** Weft waits longer before it throws somebody out while his network thread is late. With 26.2 that part has only a unit test, and in the big fights with 1.21.4 a few were still kicked. Somebody who really flies and also fills his network thread is thrown out up to 30 seconds later than on Paper.
- **`entity-activation-range` at 0** in `spigot.yml` keeps every mob awake all the time, however far away it is. That costs a lot in every tick, on Paper too. Leave the default values, and set 0 only for the kinds of mobs that your farms need.
- **A plugin that replaces a block in the event about that same block,** for example farmland that a mob tramples: the block of the plugin stays. Paper writes its own over it. Only with several tick threads.
- **A door, a rail or a lamp** whose signal changes in the very moment in which a plugin changes the same block can miss that signal until the next change beside it. Found by reading the code, never seen. Only with several tick threads.
- **A sword that a plugin takes away** while its hit waits for the main thread still hits as a sword, and a brush wears once more if somebody takes the sand away under it. Nothing doubles.
- **Found by reading the code, never seen:** if a plugin writes its own data onto an entity in another place in the very moment in which that entity is saved, this one autosave can leave the entity out. The next save has it, so only a crash in between would show it. And an arrow, sand or TNT that flies more than about 190 blocks in one step into land that is taken out of the memory in the same moment can be lost.
- With Skript the log can say "a trigger of Skript stays as it is" with an error below it. That part of a script then runs as on Paper, only not faster. Seen once, with 1.21.11, whose code is the same there.
- **Stopping while new land is being made:** the line "Accessing poi chunk off-main" can be in the log. Seen once, with Weft for 1.21.11. The code is Paper's, but it was not seen on Paper.
- **Told to end while it still starts:** if the process gets the signal to end while a plugin is still being enabled, it can stay until it is killed. Seen on Paper too, in the same moment. `stop` in the console and the signal after the start work.
- **Dead and healed:** if a script heals somebody who has died before he respawns, he may not be able to move until he dies again. This happens on Paper too. In the tests with bots it came 4 times in 799 deaths with all comparisons switched on, never in 204 deaths without them, and never in 524 deaths on Paper 26.2. With Weft and Paper for 1.21.11 it came about equally often, 8 times in 2,759 deaths and 3 times in 1,693.
- **An armor stand that a plugin puts beside somebody who joins,** on land that is not loaded yet: the object that the plugin holds stays invalid more often than on Paper. The armor stand itself is there.
- **Mobs far from all players** wake up for a moment now and then. If a world is split into many areas, they may do that a little less often than on Paper. With Weft for 1.21.4 it was up to 17% less for mobs that move, and up to a third less for mobs that stand still. It was not counted with 26.2.
- **An error of GrimAC with a shield:** seen once in an hour on Linux with Weft for 26.3, a `NullPointerException` in `resolveBlockedDamage`. The lines are Paper's, but it was not seen on Paper.
- **An addon of Skript that compares two texts** with a gradient, rainbow or transition by `equals` can get "the same" where Paper says "not the same".
