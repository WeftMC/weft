# How close is Weft to Paper?

Everything on this page is about Weft for Minecraft 26.3 and Paper 26.3 build 278, unless it says otherwise. All tests were made with bots.

There are three kinds of optimizations.

| Kind | Which | How it was checked |
|---|---|---|
| **Identical results** | Most optimizations | The same scenes with the same random numbers on both servers, see below. |
| **Same odds only** | Random ticks (crops, leaves, fire, ice, snow) and natural spawning | They draw random numbers differently, so with the same seed other mobs appear and things grow in another order than on Paper. The odds were compared with Paper by counting, see below. |
| **Slightly different timing** | For example, how often chunk work is looked at within a tick, or many players who join together and come in over several ticks | By reading the code. |

**With several threads**, random numbers are drawn in another order, and things far from each other happen in another order. What a mob or a block may do does not change. With 4 or more processors this is the normal case.

If even the random numbers have to match Paper, use Paper's code with `-Dweft.all=false`.

## What was checked with 26.3

On a Mac with 18 processors and Java 25, unless it says Linux. Weft ran with several threads and its default settings unless it says otherwise. "Compared" means that Weft computed both its own way and Paper's while the server ran (`-Dweft.verify=true`). Which of this was made with the code of this release and which with earlier builds stands [at the end of this section](#which-build).

**Against Paper 26.3:**

- **World state:** 12 small scenes (mobs, villagers, minecarts, hoppers, redstone, water and others) with the same random numbers ended as on Paper. World and packets were compared 542 times, always the same. This needs one thread and Paper's way of drawing random numbers, so it says nothing about several threads.
- **New land:** 169 areas in 23 worlds, in all three dimensions. Blocks, biomes, structures and height maps were compared 185,750 times, always the same.
- **What clients get:** test plugins go through two fixed sequences of steps, and the packets of the clients (about 41,000) and the answers of the API are compared. As on Paper, apart from the order inside one tick, what is chance on Paper as well, and what stands below under [What plugins can notice](#what-plugins-can-notice).
- **Maps** that a plugin draws or that players carry, with nine clients in several places: 1,285 maps compared, no wrong picture and no wrong mark.
- **How often mobs appear:** counted with 24 players in 24 places (17 biomes of the overworld, 5 of the Nether, 2 of the End), three runs by day and three by night on each server, 530,000 to 590,000 mobs a run. Each kind of mob in each category appeared as often as on Paper within chance. The big categories were at most 1.6 % apart, the axolotls, of which there were only about 900, 7 % more by night and 5 % fewer by day. Phantoms, patrols, wandering traders, sieges and cats were counted too, in runs of their own: as on Paper within chance. So were mob spawners, except for one question about trial spawners, see [Known and open](#known-and-open).
- **How often things grow:** 51 kinds of crops, plants, trees, leaves, copper, ice, snow, fire and others, 12,000 ticks a run, five runs in dry weather and three in rain on each server: as on Paper within chance. Trees were counted in more runs and against the exact odds of the game: as they should be.
- **Water and lava:** 600 basins with random stones, water and lava, let go at once, with a plugin that listens to every flow. Of 145,800 blocks none was different at the end.
- **TNT cannons:** 40 shots on each server while 20 other places of the world were busy. All 32 charges burned down in the same tick in every shot on both, and the shots flew as far (half of them over 130 blocks, on Paper over 132).
- **`/random` with a named sequence** in a function that an advancement starts: the numbers of Paper in 62 of 62 cases.
- **Scripts:** a fixed fight with 169 scripts of Skript 2.17.2. Of the 856 lines that the clients got 10 differed, and of the 33,532 variables of the scripts one. Eight of the lines come from a script that does something every full hour, which fell into one of the runs. Two runs of Paper differ in 6 lines and one variable.
- **Very many chunks without a break:** a plugin on a server with 3 GB kept 50 or 200 chunks on their way, asked for 500 in each tick, or asked all the time whether land exists, over a world that exists already, 30 to 60 seconds each. At most 17,800 chunks waited to be unloaded, they did not become more and more, and the server kept its 20 ticks a second. Before the repair there were up to 287,000, the memory was full, and 4 ticks a second were left. On Paper at most 9,900 waited. In each of these runs but the one with 500, Weft loaded 3 to 4.5 times as many chunks as Paper.
- **Flying:** with a network thread held up on purpose, a player whose landing waits is not thrown out, and who really flies still is. This was made with one player, not with a server whose network threads are really full.

**With 40 bots and all comparisons switched on,** 3 minutes or less each: a town, players far apart, the Nether and the End, players who die, are sent elsewhere and fall out of the world, many things at once, a fight, and one thread. 46 billion comparisons, 8.5 billion of them with the code of this release: no difference, no crash, and never back to one thread.

**In a fight with 19 plugins and 169 scripts,** 100 bots for ten minutes, beside Paper: the server and the scripts counted the same kills and deaths for each of the 100 players, no item was there twice, and no event came off the main thread. 9 of 109 marked items were gone, on Paper 26 of 145, each of them because a script cancelled the drop of a player with a full inventory. One bot was thrown out for flying in the second in which the test ended and the bots stopped moving. The same with 17 plugins, 60 bots for ten minutes, beside Paper: the scripts counted all 671 kills and deaths right, no item was there twice, and no event came off the main thread. 13 of 156 marked items were gone, on Paper 5 of 146, each of them because a script cancelled the drop of a player with a full inventory. Over the runs of this kind that were counted for it, the script took a marked item in 12.6 % of the drops it cancelled (833 on Weft), on Paper in 11.7 % (350).

**Two at the same thing in the same moment, and plugins that take or change something in just the wrong moment.** These are the places where several threads could go wrong. The tests provoke them on purpose. "Before" is what went wrong in builds without the repairs, most of it also in the first release for 26.3 of 29 December. What stands below this table was still so in build 2:

| What | Before | Now |
|---|---|---|
| Swapping hands while a plugin takes the items: came back | 158 of 9,482 | 0 of 8,626 |
| Armor stands, the same way: came back | 185 | 0 of 4,471 |
| Placed blocks: too many | 112 of 169,088 | 0 of 257,728 |
| Items hit out of a frame: came back | 149 of 8,156 | 0 of 8,153 |
| Cactus, TNT, rails, coral, blocks in front of pistons: items twice | 23 to 97 in each run of 20,000 to 75,000 | 0 |
| Falling sand: lost when it lands | 2,585 of 73,320 | 0 of 83,658 |
| Pressure plates: items twice | 2,445 of 389,052 | 0 of 80,430 |
| Blocks beside a sponge that takes up water: gone | 31 of 28,007 | 0 of 19,593 |
| Berries and glow berries that a fox eats from: came back | 870 of 36,152 | 0 of 27,141 |
| Suspicious sand that somebody brushes: came back | 1,471 of 6,663 | 0 of 4,504 |
| Sugar cane, cactus, bamboo, stems and chorus flowers that grow: came back | 4 of 8,577 | 0 of 7,024 |
| Mobs that a plugin lets pick up items, many in one place: items twice | 84 and 53 of 18,528 | 0 of 28,000 |
| Maps that a plugin draws on, seen from several places at once: players thrown out | 3 of 18 | 0 of 45 |
| Two endermen that take the same block: blocks twice | 183 of 16,800 | 0 of 16,800 |
| Two foxes at the same berry bush: too many berries | 31 of 5,600 | 0 of 5,600 |
| Cushions, item frames, boats and carts that break: dropped twice | 99 of 21,790, 94 of 21,864, 542 of 38,304 | 0 of 21,730, 0 of 21,733, 0 of 38,304 |
| Bees and honey of a hive that somebody takes away: came back | 42 of 38,304 | 0 of 38,304 |
| Items that a hopper puts into a composter that somebody takes away: lost | 5 of 38,304 | 0 of 38,304 |
| Players that a plugin kills or sends away while they pick something up: got it all the same | 16 of 20,946 | 0 of 20,910 |
| Mobs that die while they pick something up: kept it | 4 of 3,705 | 0 of 44,400 |
| Beds and workplaces with two owners | 63 of 687 and 37 of 414 | 0 of 550 and 0 of 349 |
| Leads of several animals at one fence: knots too many | 37 of 4,000 | 0 of 4,000 |
| Pistons in front of which a plugin changes a block: did not move, or went back without the block | 336 and 267 of 1,920 | 0 and 0 of 1,920 |

The same for what is repaired since build 2. "Before" is build 2 itself, "Now" is the code of this release. With one thread and on Paper 26.3 all of these were 0:

| What a plugin takes, breaks or kills while an event waits | Before | Now |
|---|---|---|
| Doors, trap doors and bells: came back | 27 of 9,312, 50 of 9,205 and 101 of 9,183 | 0 of 9,276, 0 of 9,213 and 0 of 9,177 |
| Furnaces that light up or go out: came back | 107 of 11,594 | 0 of 11,600 |
| Blocks that somebody puts where a trunk or a portal will be: gone | 27 of 3,208 and 215 of 6,308 | 0 of 3,248 and 0 of 6,266 |
| Zombies that are killed while they turn into drowned ones: turned all the same | 139 of 4,237 | 0 of 4,258 |
| Bees that are killed on their way into the hive: in it all the same | 100 of 6,313 | 0 of 6,223 |
| Blaze powder of a brewing stand: too much | 596 of 948,607 | 0 of 947,897 |
| Dispensers with dirt and with eggs, whose slots are emptied: too many | 63 of 3,756,252 and 63 of 3,751,385 | 0 of 3,755,210 and 0 of 3,745,090 |
| Items on the ground that a hopper beside a comparator takes in: too many | 16 of 1,040,675 | 0 of 1,040,838 |
| Hoppers at a bookshelf and at a composter: too many | 13 of 3,937,316 and 2 of 3,862,915 | 0 of 3,942,025 and 0 of 3,877,807 |
| Endermen that are killed while they put a block down: blocks twice | 415 of 27,328 | 0 of 27,104 |
| Endermen that are killed while they take a block: blocks lost | 34 of 814,874 | 0 of 814,966 |
| Copper golems that are killed at a chest: items twice | 16 of 1,906 | 0 of 1,914 |

With settings that make the server wait for every single event (no server is set up like that) build 2 also had these, and this release has none of them: TNT out of dispensers, 623 too many of 1,793,788; what crafters make, 20 too many of 1,778,235 in a chest and 72 of 1,796,178 that fell out; droppers that fill a chest beside a comparator, 187 too many of 3,134,414; campfires, 158 too many of 103,352; pistons and sculk sensors that came back, 662 times when 64,044 blocks were taken or put there. In a test that aims at one case at a time, each of 5,184 looks: a dispenser that places a full shulker box and is broken in that moment had the box twice in 1,277, pandas and piglins that are killed while they lay something down dropped it twice in 4,524 and 4,742, ore in an explosion dropped twice in 4,741, a brewing stand had its dragon's breath back in 1,457, a composter its bone meal in 1,235. What is left is what Paper does too: a sticky piston pulls away a block that was just put in front of it (138 times of 63,898, on Paper 121 of 54,767). On Paper 5 pistons also came back in this test, with this release none.

What the clients showed in the end was compared with the server too: of 10,240 places where a plugin had taken blocks and things in the wrong moment 53 were wrong, on Paper 56, and of the same kinds.

**Skript:** see [below](#skript).

**Worlds on the disk:**

- A plugin moves, changes and takes away about 400 pigs, armor stands, items, boats and carts and 6,700 blocks for a minute, while land is unloaded and saved all the time and worlds come and go. Then the server stops, and a new start counts everything. In five runs, one of an earlier build read by Paper afterwards: nothing lost, nothing twice, no block different. The test lost track of 4 to 10 pigs that had sat in boats and found them after the new start, and in one run a pig was back that had been taken away. Paper did the same in these runs, with the same pig.
- The same with everything on the borders of chunks or a hair beside them, in two of three runs while a plugin asks for 1,000 more chunks a second over the same land: nothing lost, nothing twice, no block different (1,184 things and 20,582 blocks). The test lost track of 5 to 8 pigs that had sat in boats and found them after the new start, on Paper of 9.
- **Chests, armor stands and other things in land that is saved in the moment in which it is unloaded:** a test plugin aims at just that moment all the time, with an autosave every 170 ticks and no delay before land is unloaded. No server is set up like that. Before the repair, 24 to 42 of 1,050 chests were empty in the files at the end of each of four runs, and 12 to 20 of about 3,400 armor stands were gone. Since the repair none was, in 14 runs, 3 of them with this release: 1,050 chests in the files each time, and 7,784 chests and 3,892 armor stands that were looked at when their land came back. The same on Paper, in four runs. The ordinary sequence that had shown the fault first, in 5 of 18 runs, left everything right in 14 runs since then. Some of all these runs were made with slowed down processors.
- The same with the process killed right after `save-all flush`: no block different, and 13 to 25 of the 400 things were missing in the runs that had been teleported in the last seconds. On Paper it was 17 and 22. Killed without saving first, 108 to 127 things were missing, 46 and 47 were there twice and 205 to 227 blocks were older, on Paper 127 to 145 things, 37 and 41 things and 227 to 282 blocks. This is what a crash without saving does to a world, on both.
- Things that go through Nether portals: 456 items, armor stands, animals and carts, also with a chest or with somebody in them, went from one world to the other 78,000 times at 24 places. In 574,560 looks nothing was lost and nothing was there twice.
- 96 pieces of data that plugins keep in worlds, chunks and things, and 6,244 points of interest (beds, workplaces, bells): as on Paper after a stop and after a kill.
- Starts with a new world, with a world of 1.21.11, with one that Weft had converted before, with a world of the first release for 26.3, with `one-thread=true` and with `-Dweft.all=false`: no errors.

**On Linux** with 8 virtual processors, the first release for 26.3 (`26.3-test.1`), the bots on the same machine:

- One server ran for 67 minutes with 17 plugins and 169 scripts. One of the plugins, CoreProtect, switched itself off because it does not support 26.3. For about 61 of these minutes 57 to 60 bots were on it, in turn in a town and in a fight, all in the overworld. Six threads ran the tick to the end and nothing crashed. The scripts counted all 2,289 kills between players. None of 358 marked items was there twice. 49 were gone, each time because a script cancelled the drop of a player with a full inventory.
- Stopped in the middle of a tick with 65 on: Weft and Paper opened the world again, and nothing was found missing.
- 60 bots who were sent far away, to the Nether and to the End, 119 trips: nobody was lost.
- 100 bots joined within 20 seconds and left at once, three times: nobody was left over.
- 40 bots with all comparisons on, for 16 minutes: 6.5 billion comparisons. Two differed. They led to a fault that is repaired in this release: a player could stay "using an item" when an anticheat changed the same value in the same moment.

What was run on Linux with the code of this release is in the notes of the release.

**Weft's own tests:** 516 tests with the default settings, with all comparisons, with one thread and with everything switched off. None failed. Two of them, about how long threads wait for each other, had failed now and then with earlier builds when the computer was busy. Tests of something that is switched off stand aside: 1 with the default settings, 7 with all comparisons, 53 with one thread and 179 with everything off.

### Which build

With the code of this release: the second table above, the seven runs with 40 bots and all comparisons, 40 bots for three minutes in the fight with 17 plugins and 169 scripts (1.8 billion comparisons, no difference; all 159 kills and deaths counted right, no marked item twice, 8 of 137 gone, all of players with a full inventory), three runs with chests in land that is saved while it is unloaded, three runs with things on the borders of chunks (1,189 things and 20,535 blocks, nothing lost, nothing twice, no block different; the test lost track of 6 to 8 pigs that had sat in boats and found them after the new start, on Paper of 7), the starts with a new world, with one of build 2, with one thread and with everything switched off, and Weft's own tests.

With build 2, which has this code but for the repairs of the second table and of Skript: eleven more runs with chests in land that is saved while it is unloaded. With earlier builds of the same night, which also lacked the repair of how land is saved: very many chunks without a break. The 100 bots, the first table above (what stands under "Now"), the world state, what the clients showed in the end, and the starts with worlds of 1.21.11 and of the first release were made with one that also lacked three smaller changes: how many chunks are unloaded in one tick, that a loaded chunk waits for the land beside it before it is put in, and that a minecart with TNT that is hit twice explodes once.

With a build of the evening before, which also lacked three more repairs (pistons that stood still, and a bee and other mobs that die while their event waits): everything else, but for what comes now.

Older: what went wrong "before", Linux, the world that Paper read afterwards, `/random`, the 40 shots of the TNT cannons (6 more shots with the build of the evening: all charges in the same tick), and most of the counts of mobs and plants. One more run of those counts with the build of the evening was as on Paper within chance.

## Skript

Weft has faster ways for Skript 2.17.1 and 2.17.2, the releases for 26.3. `-Dweft.skript=false` leaves Skript as it is. Other files, also newer ones, are left as they are.

- On both servers four bots ran the same scripts, among them ones about texts, numbers, lists, functions, items, entities and what is new since 1.21.5. What the players saw, what the scripts did and the errors while loading were the same, with and without the comparisons.
- Skript's own tests gave the same results as on Paper, 794 passed and the same 4 failed. They are the tests of Skript 2.16.2, those of 2.17 were not at hand.
- **SkBee** 3.16.1 starts with Skript 2.17.2, but parts of it fail, on Paper too. No release of SkBee for 26.3 was at hand.
- **2.17.0** does not start on 26.3, on Paper neither.

## Plugins on 26.3

Each was started alone on Paper and on Weft. On both servers the same thing happened every time. 17 of those that start also ran together, see above.

| Plugin | On Paper 26.3 and on Weft |
|---|---|
| LuckPerms 5.5.95, Vault 1.7.3, EssentialsX 2.22.1, PlaceholderAPI 2.12.3, GriefPrevention 16.18.5, ChestShop 3.13-pre-1 | start |
| ProtocolLib 5.4.0, ViaVersion 5.13.2, GrimAC 2.3.74 | start, and Weft has shortcuts for these files |
| Skript 2.17.1 and 2.17.2 | start, and Weft has faster ways for these files |
| FastAsyncWorldEdit 2.16.3, WorldGuard 7.0.13 together with it | start |
| skript-reflect 2.6.3, skript-placeholders 1.7.1 | start |
| SkBee 3.16.1 with Skript 2.17.2 | starts, but parts of it fail |
| WorldEdit 7.4.2, Residence 4.5.13.1 | end the server, they are not made for 26.3 |
| ProtocolLib 5.3.0, Skript 2.14.3 and 2.17.0, CoreProtect 24.1, FancyHolograms 2.10.1, FancyNpcs 2.10.1, DecentHolograms 2.9.9, Citizens 2.0.37 | do not start, they are not made for 26.3 |

Other files, also newer ones of the same plugins, get no shortcuts and are left as they are.

## Not checked

- **Real players and real clients of 26.3**, and signing in with online mode.
- **Runs longer than ten minutes on the Mac.** The hour on Linux was with the first release for 26.3.
- **More than 100 players at a time,** on Linux more than 60 for longer than a moment, and Linux with more than 8 processors.
- **Windows.**
- **Plugins** that are not in the list above.
- **Repairs found by reading the code only.** No test has shown these faults, before or after: End crystals and minecarts with TNT that are hit twice, falling blocks that land in one place in the same tick, two farmers at one plant, two children from one pair, players who die in the moment in which they regain health, eggs of turtles, statues of copper golems, blocks with silverfish in them, slimes and sulfur cubes that fall apart, trades of a villager who rises a level, and targets, sculk catalysts, potent sulfur, creaking hearts, trial spawners, vaults and straw beds that somebody takes away in just the wrong moment.

## Known and open

- **Many players and many items on the ground in one fight:** the network threads can be full. There is no fixed number of players: what counts is players times items, because every item is shown to everybody within 96 blocks. The ticks go on, but packets wait, up to 26 seconds in a test, players who have died can respawn late, and some lose the connection. This was seen with Weft for 1.21.4 and 1.21.11, whose code is the same there, with about 140 bots in one fight on 8 processors and 5,000 to 9,000 items on the ground. When the items were cleared, the wait was over within half a minute. With 26.3 nobody has tried a fight of that size. Fewer items on the ground help, and lower values under `entity-tracking-range` in `spigot.yml`, for example `misc: 32` and 48 for players, animals and monsters: things and players are then seen from less far away. More `netty-threads` only help if the machine has processors to spare. `/weft net` shows how long packets wait. More about it in [Options](options.md#network-threads).
- **Kicked for flying in such fights:** some players were thrown out because their landing waited in a full network thread. Weft now waits longer before it throws somebody out while his network thread is late. With 26.3 that was tried only with one player and a network thread that was held up on purpose, and in the big fights with 1.21.4 a few were still kicked.
- **GrimAC 2.3.74 can throw "Illegal value" and kick players on 26.3.** It reads the numbers of blocks with 15 bits, and 26.3 has so many blocks that it needs 16. It happens where very many different blocks are close together, some of them among the last in the list of the game. This is a fault of GrimAC and happens on Paper too. A newer GrimAC that knows 26.3 is the way out.
- **`entity-activation-range` at 0** in `spigot.yml` keeps every mob awake all the time, however far away it is. That costs a lot in every tick, on Paper too. Leave the default values, and set 0 only for the kinds of mobs that your farms need.
- **A plugin that replaces a block in the event about that same block,** for example farmland that a mob tramples: the block of the plugin stays. Paper writes its own over it. Only with several tick threads.
- **Mobs far from all players** wake up for a moment now and then. If a world is split into many areas, they may do that a little less often than on Paper. With Weft for 1.21.4 it was up to 17 % less for mobs that move, and up to a third less for mobs that stand still. It was not counted with 26.3.
- **Somebody who really flies** and also fills his network thread is thrown out up to 30 seconds later than on Paper.
- **Stopping while new land is being made:** the line "Accessing poi chunk off-main" can be in the log. Seen once, with Weft for 1.21.11. The code is Paper's, but it was not seen on Paper.
- **A door, a rail or a lamp** whose signal changes in the very moment in which a plugin changes the same block can miss that signal until the next change beside it. Found by reading the code, never seen. Only with several tick threads.
- **A sword that a plugin takes away** while its hit waits for the main thread still hits as a sword, and a brush wears once more if somebody takes the sand away under it. Nothing doubles.
- **An armor stand that a plugin puts beside somebody who joins** on land that is not loaded yet: the object that the plugin holds stays invalid more often than on Paper. Nothing is lost.
- **An error of GrimAC with a shield:** once in an hour on Linux the log had a `NullPointerException` in `resolveBlockedDamage`. Probably GrimAC takes the shield down on another thread in the middle of a hit. The lines are Paper's, but it was not seen on Paper.
- **Who gets on a boat, a cart or an animal** can miss his own turn in that one tick: 34 and 53 times in two minutes of a test that did such things without a break, on Paper twice.
- **Found by reading the code, never seen:** if a plugin writes its own data onto an entity in another place in the very moment in which that entity is saved, this one autosave can leave the entity out. The next save has it, so only a crash in between would show it. And an arrow, sand or TNT that flies more than about 190 blocks in one step into land that is taken out of the memory in the same moment can be lost.
- **Seen, not explained:** in long runs trial spawners in the End made 2,664 and 2,658 mobs, on Paper 1,580 and 2,060, in all short runs 267 on both. One of two spawners stops at some time. That was seen on Paper twice and with an earlier build of Weft once, and two runs a side say little.

## What plugins can notice

- `Bukkit.getName()` returns `Weft`, not `Paper`. `ServerBuildInfo.isBrandCompatible` says yes to Paper.
- While helper threads are at work, events of places far from each other can come in another order. `one-thread=true` in `config/weft.properties` turns this off.
- When many players are ready to join at once, they come in over several ticks, at least one in each. `-Dweft.join.queue=false` turns this off.
- When very many players leave at once, the last ones stay in the world for up to about 3 seconds longer. `-Dweft.leave.queue=false` turns this off.
- If a plugin edits chunk data directly through server internals, random ticks may notice the changed blocks late, after up to about 13 seconds.
- If the disk cannot keep up, Weft saves chunks a little later. A villager without offers draws them when it is saved, so with the same seed the offers can differ from Paper's. `-Dweft.savegate=false` turns it off.
- If a mob throws an exception while several threads tick, it stays in the world at first, and Weft ticks on one thread for 5 seconds to look whether it happens there too. Paper removes it at once.
- Between two ticks, what others look and sound like (arm swings, sounds, particles, block cracks) can arrive up to about 25 ms later than on Paper, up to 50 ms when a network thread is nearly full. The order of the packets stays the same, and answers to a player's own actions are not held back.
- The locator bar is brought up to date once for all packets that wait, not once for each. The last position is the same.
- While a network thread is more than a second late and none of a player's moves arrives, the time in the air before the kick for flying does not run, for at most 600 ticks from one landing to the next. Paper kicks him for a landing that still waits in the queue. `-Dweft.net.lateflying=false` turns this off.
- An addon of Skript that compares two texts with a gradient, rainbow or transition by `equals` can get "the same" where Paper says "not the same". Skript itself compares them in another way.
