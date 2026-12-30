# How close is Weft to Paper?

Everything on this page is about Weft for Minecraft 26.4.1 and Paper 26.4.1 build 93, which Paper itself calls a beta, unless it says otherwise. All tests were made with bots.

There are three kinds of optimizations.

| Kind | Which | How it was checked |
|---|---|---|
| **Identical results** | Most optimizations | The same scenes with the same random numbers on both servers, see below. |
| **Same odds only** | Random ticks (crops, leaves, fire, ice, snow) and natural spawning | They draw random numbers differently, so with the same seed other mobs appear and things grow in another order than on Paper. The odds were counted against Paper, see below. |
| **Slightly different timing** | For example, how often chunk work is looked at within a tick, or players who join together and come in one per tick | By reading the code. |

**With several threads**, random numbers are drawn in another order, and things far from each other happen in another order. What a mob or a block may do does not change. With 4 or more processors this is the normal case.

If even the random numbers have to match Paper, use Paper's code with `-Dweft.all=false`.

## What was checked with 26.4.1

On a Mac with 18 processors and Java 25. Weft ran with several threads and its default settings unless it says otherwise. "Compared" means that Weft computed both its own way and Paper's while the server ran (`-Dweft.verify=true`). Which of this was made with the code of this release and which with earlier builds stands [at the end of this section](#which-build).

**Against Paper 26.4.1:**

- **World state:** 12 small scenes (mobs, villagers, minecarts, hoppers, redstone, water and others) with the same random numbers ended as on Paper. World and packets were compared 542 times, always the same. This needs one thread and Paper's way of drawing random numbers, so it says nothing about several threads.
- **New land:** 169 areas in 23 worlds, in all three dimensions. Blocks, biomes, structures and height maps were compared 189,367 times, always the same: with the default settings, with all comparisons, and with everything turned off.
- **What clients get:** test plugins go through a fixed sequence of steps, and the packets of the clients (about 22,000) and the answers of the API are compared. The answers were the same. The packets differ in the order inside one tick, in how often some are sent, and in what stands below under [What plugins can notice](#what-plugins-can-notice).
- **Maps:** what clients see on maps in the hand and in item frames, also when a plugin draws on them and players of several places look at the same one. 484 maps were compared with those of the server, no wrong color.
- **How often mobs appear:** about 588,000 mobs in each of four nights and 529,000 in each of two days, around 24 players in all three dimensions, by kind of mob, biome, light, height and distance. No difference larger than chance. The same for spawners, trial spawners, phantoms, patrols, traders and cats.
- **How fast things grow:** 51 kinds of plants, copper, ice, fire and others, 24 chunks of each for 12,000 ticks, three times dry and one to two times in rain: no difference larger than chance. A few percent in something rare would not have been seen.
- **Fire, cauldrons under dripstone, and sculk:** with 16 players far apart, as often as on Paper as far as four rounds can tell.
- **Marks on maps:** eight players in four places far from each other carry the same map and stand still. No mark moved in 1,416 ticks, and all clients had the marks of the server, as on Paper.
- **Very many chunks without a break:** a plugin on a server with 3 GB kept 50 chunks on their way for 150 seconds, over 108,000 chunks that exist already. Of 1.5 million, at most 19,600 waited at the same time to be unloaded. They did not become more and more, up to 2.8 of the 3 GB were in use, and the server kept its 20 ticks a second. With 200 on their way at most 17,500 waited, and with 500 asked for in each tick 9,500. How many wait depends on how fast the machine loads them. Before the repair it was up to 153,000.
- **A data pack** whose functions kill, move, hurt and give in the middle of a hit: the same results, apart from how often mobs hit.

**With 40 bots and all comparisons switched on,** 3 minutes or less each:

- a town, players far apart, the Nether and the End, players who die, are sent elsewhere and fall out of the world, many things at once, a fight, and one thread: 8.8 billion comparisons, no difference, no crash, and never back to one thread
- groups of 5 to 15 players who leave a crowd in one tick, join in waves, and change worlds: nobody invisible, twice or in the wrong world, and none of 120 marked items twice
- a fight with 12 plugins of the list below, 3 of them for Skript, and 169 scripts, once with Skript 2.17.2 and once with 2.16.2, for both of which Weft has faster ways: 1.1 and 1.0 billion comparisons, no difference. All 165 and 155 deaths were counted right for all 40 players. Of 212 marked items none was doubled and 4 were gone, each because a script cancelled the drop of a player with a full inventory, which happens on Paper too.

**Scripts beside Paper:** four clients go through a fixed fight with these plugins and scripts and fixed dice, Skript 2.17.2 with Weft's faster ways against Paper. The 856 lines about what the clients got were the same, and so were 33,536 variables of the scripts. Of 415 lines that the scripts wrote, 407 were the same, and in 8 the parts of an item's text stand in another order. That order is another one after each start of Paper too.

**Items and blocks that a plugin takes in just the wrong moment.** Test plugins do that all the time, in places far from the one where the server is at work. This is where several threads could go wrong. "Before" is what went wrong without the repairs. The release for 26.3 that is out now (build 2) does not have all of them yet:

| What | Before | Now |
|---|---|---|
| Swapping hands | | 0 of 8,664 |
| Armor stands, item frames, campfires, also when they are hit | | 0 of 21,894 |
| Placed blocks | | 0 of 261,696 |
| Cactus, TNT, rails, coral, ore, wheat, leaves, plates, torches in water, blocks in front of pistons: items twice | | 0 of 668,266 |
| Falling sand, gravel and anvils | | 0 of 154,020 |
| Plants, trees, sponges, eggs, tripwires, berries, suspicious sand, droppers, jukeboxes | | 0 of 241,856 |
| An item that two mobs, or an allay and a hopper cart, want in the same tick, and a block that two endermen want | | 0 of 145,600 |
| A bed or a workplace that two villagers want, animals with leads on the same fence, births | | 0 of 17,660 |
| Items that players pick up while somebody kills them or sends them away | | 0 of 217,056 |
| Cushions, item frames and boats that break, composters, piglins that change | | 0 of 196,852 |
| Pistons in front of which a plugin changes a block: did not move, or went back without the block | 338 and 356 of 1,920 | 0 and 0 of 1,920 |
| Hoppers and droppers beside a comparator: items twice | 80 and 63 | 0 and 0, in 2.5 million items that a plugin took out |
| Powder of brewing stands: twice | 1,175 of 1.1 million | 0 of 1.1 million |
| Blocks and melons that endermen carry: twice, or lost | 311 and 37 | 0 and 0 |
| Blocks that copper golems carry: twice | 32 of 36,864 | 0 of 36,864 |
| Zombies that freeze and die in the same moment: were there again as something else | 106 of 4,183 | 0 of 4,172 |
| Furnaces, bells, doors and trap doors that somebody takes away while they change: came back | 205, 93, 40 and 53 of about 9,000 to 12,000 each | 0 |
| Blocks that a plugin puts where ice melts, a portal opens or a tree grows: gone | 59 of 6,249, 169 of 6,274, 25 of 3,207 | 0, 0 and 0 |
| Food on campfires, books in shelves, composters under a hopper, what a crafter makes: items twice | 20, 11, 5 and 4 | 0 |
| A bee that somebody kills on its way into the hive: was in it all the same | 28 of 6,254 | 0 of 6,243 |
| Two things that happen to the same shulker, piglin, panda or ore in one moment: too much came out | 4,391, 16,800, 15,237 and 16,281 of 17,928 | 0 of 17,928 each |

"Before" is empty where the build with which these numbers were made had the repair already.

**Worlds on the disk:**

- A new world, a world of 26.3, `one-thread=true` and `-Dweft.all=false`, each started, stopped and started again: no errors, and the chest and the armor stand that were put there were still there. Of worlds older than 26.3 only one town made by 1.21.11 was used in test runs, and nothing in it was compared.
- **Land that is saved in the very moment in which it is unloaded:** a test plugin aims at that moment, with 1,050 chests and thousands of armor stands. No server is set up like that. Before the repair, 36 and 44 of the 1,050 chests were empty in the end. Now nothing is lost: in three runs, one of them with all comparisons and one with slowed processors, 1,050 of 1,050 chests were right in the end, and in each run chests were compared 7,784 times and armor stands 3,892 times after they had come back.
- A plugin moves, changes and takes away about 400 pigs, armor stands, items, boats and carts and 6,700 blocks for a minute, while land is unloaded and saved all the time and worlds come and go. Then the server stops, and a new start counts everything. In four runs, one of them read by Paper afterwards and one written by Paper: nothing lost, nothing twice, no block different. In each run the test lost track of 4 to 10 pigs, and one thing stood somewhere else or had come back. On Paper alone it was the same: 10 pigs and one thing.
- The same with everything on the borders of chunks or a hair beside them, in two of three runs while the test plugin asks for about 1,000 more chunks a second over the same land: about 400 things and 6,700 to 6,900 blocks in each run, nothing lost, nothing twice, no block different. The test lost track of 2 to 5 pigs in each run, and up to 3 things stood somewhere else.
- The same as above with the process killed right after `save-all flush`: no block different, and 22 of the 398 things were missing that had been teleported in the last seconds. On Paper it was 16. Killed without saving first, 128 things were missing and 204 blocks were older, on Paper 129 and 232.
- 96 pieces of data that plugins keep in worlds, chunks and things, and 6,242 points of interest (beds, workplaces, bells): as on Paper after a stop and after a kill.
- A server with 12 plugins and 65 bots got the signal to stop in the middle of a tick, with everybody on it. All 16,683 chunks and the files of all 115 players could be read, the 65 players who had been there were in their files as they had left, and after the new start 5 players and a chest that were looked at had their things.
- A world of Weft 26.3 build 2 and one of Paper 26.4.1, each with 10 players who had items, armor, ender chests and levels, were opened, stopped and opened again: everything was there.

**Weft's own tests:** 518, in four modes. With the default settings 511 passed, with all comparisons 505, with one thread 459, and with everything off 344. The others were left out, most of them because they need what is off there, or a GrimAC that runs on 26.4.1. None failed. In an earlier run on a very busy Mac one failed that measures how long a thread waits.

### Which build

With the code of this release: the small scenes beside Paper, new land, all runs with 40 bots, both fights, the scripts beside Paper, land that is saved in the moment in which it is unloaded, the borders of chunks, all starts and stops, Weft's own tests, and in the table the lines about pistons and all lines with a "before". For the latter one repair of pistons was still missing in the jar. The lines about beds, workplaces, leads, falling blocks and items that players pick up were tried once more with it, with the same result.

With the build of the night before, which had this code but for repairs in 33 files of Minecraft, all of them of the kind in the table above: marks on maps, very many chunks without a break, and the worlds that were killed after `save-all flush`.

With builds of 29 December: everything else, so how often mobs appear and how fast things grow, maps, what clients get, the data pack, the groups of players, and the lines of the table without a "before".

## Not checked

- **Real players and clients of 26.4.1**, and signing in with online mode.
- **Linux and Windows.** All of this ran on macOS.
- **Long runs:** those on this page lasted three minutes at most, one 15 minutes.
- **More than 65 players at a time.**
- **Worlds of versions before 26.3**, data packs with worlds of their own, and plugins that make land.
- **Plugins** that are not in the list below.
- **Repairs found by reading the code only.** No test has shown these faults, before or after: End crystals and carts with TNT that are hit twice, falling blocks that land in one place in the same tick, two farmers at one plant, two children from one pair, eggs of turtles, statues of copper golems, blocks with silverfish in them, slimes that fall apart, pistons that somebody takes away while they go back, trial spawners, vaults and creaking hearts that somebody takes away in just the wrong moment.
- **Plugins that listen to TradeResultUpdateEvent** with several tick threads: only the code was read.

## Skript on 26.4.1

Skript 2.16.2, 2.17.1 and 2.17.2 switch themselves off on Paper 26.4.1, and so they do on Weft: Paper's beta throws an error while they read their names for potions, boats and the like. Until there is a Skript for 26.4.1, a shorter list of names helps, on Paper and on Weft. On Linux or macOS, in the folder of the server, with the name of your Skript file:

```sh
unzip plugins/Skript-2.17.2.jar 'aliases-english/*'
sed -i.old -E '/=.*[{]|relatedEntity=/d' aliases-english/*.sk
rm aliases-english/*.old
mkdir -p plugins/Skript
zip -r plugins/Skript/aliases-english.zip aliases-english
```

That deletes every line with a `{` behind the `=` or with `relatedEntity=` in it. Skript then starts, and names of plain items work. It logs a few lines about names that it no longer finds, which do no harm by themselves. What such a line was for does not, for example `potion of night vision` or `oak boat` as a name of an item, so look through the errors that Skript shows for your scripts. All that this page says about Skript was tried in this way, with scripts that do not need those names.

Weft has faster ways for exactly these three releases. `-Dweft.skript=false` leaves Skript as it is. 2.17.0 does not start on 26.4.1 with it either, and 2.15.4 was not tried with it. SkBee 3.16.1 starts then, but parts of it fail, on Paper too.

## Plugins on 26.4.1

Each was started alone on Paper and on Weft. On both servers the same thing happened every time.

| Plugin | On Paper 26.4.1 and on Weft |
|---|---|
| LuckPerms 5.5.95, Vault 1.7.3, EssentialsX 2.22.1, PlaceholderAPI 2.12.3, GriefPrevention 16.18.5, ChestShop 3.13-pre-1 | start |
| PreciousStones 10.7.2 | starts, but can log errors when blocks are broken or a portal opens: it calls methods that the API of Paper 26.4.1 does not have |
| ProtocolLib 5.4.0, ViaVersion 5.13.2 | start, and Weft has shortcuts for these files |
| Skript 2.15.4, 2.16.2, 2.17.1 and 2.17.2 | switch themselves off. With [a shorter list of names](#skript-on-2641) 2.16.2, 2.17.1 and 2.17.2 start, and so do skript-reflect 2.6.3 and skript-placeholders 1.7.1. SkBee 3.16.1 starts then, but parts of it fail |
| Skript 2.14.3 and 2.17.0, GrimAC 2.3.74, ProtocolLib 5.3.0, CoreProtect 24.1, FancyHolograms 2.10.1, FancyNpcs 2.10.1, DecentHolograms 2.9.9 | do not work, they are not made for 26.4.1 |
| FastAsyncWorldEdit 2.16.3, WorldEdit 7.4.2, WorldGuard 7.0.13 together with them, Residence 4.5.13.1 | end the server, they are not made for 26.4.1 |

Citizens 2.0.37 could not be tried: it wants to download libraries when it starts.

## Known and open

- **Many players and many items on the ground in one fight:** the network threads can be full. There is no fixed number of players: what counts is players times items. The ticks go on, but packets come late, up to 26 seconds in a test, and some players lose the connection. Seen with Weft for 1.21.4 and 1.21.11, whose code is the same there, with about 140 bots and 5,000 to 9,000 items on 8 processors. Nobody has tried a fight of that size with 26.4.1. [What helps](options.md#network-threads)
- **Kicked for flying in such fights:** some players were thrown out because their landing waited in a full network thread. Weft now waits longer in that case, but with 1.21.4 a few were still kicked. With 26.4.1 only a unit test looks at it.
- **A plugin that replaces a block in the event about that same block,** for example farmland that a mob tramples: the block of the plugin stays. Paper writes its own over it. Only with several tick threads.
- **An activation range of 0** for mobs (`entities.activation-range` in `config/paper-world-defaults.yml`) keeps every mob awake, however far away it is. That costs a lot in every tick, on Paper too. Set 0 only for the kinds of mobs that your farms need.
- **A door, a rail or a lamp** whose signal changes in the very moment in which a plugin changes the same block can miss that signal until the next change beside it. Found by reading the code, never seen. Only with several tick threads.
- **A sword that a plugin takes away** while its hit waits for the main thread still hits as a sword, and a brush wears once more if somebody takes the sand away under it. Nothing doubles.
- **Weighted pressure plates:** a plugin can get one more event for a plate that has just been taken away. Seen for 18 of 147,593 events in one run and for none of 210,427 in two others. Nothing doubles.
- **Somebody who really flies** and also fills his network thread is thrown out up to 30 seconds later than on Paper.
- **Who gets on a boat, a cart or an animal** can miss his own turn in that one tick. Counted with 26.3, whose code is the same there.
- **Mobs far from all players** can wake up a little less often than on Paper if a world is split into many areas. Counted with 1.21.4, not with 26.4.1.
- **Stopping while new land is being made:** the line "Accessing poi chunk off-main" can be in the log. Seen once, with Weft for 1.21.11.
- With Skript the log can say "a trigger of Skript stays as it is" with an error below it. That part of a script then runs as on Paper, only not faster. Seen once, with 1.21.11.
- **Found by reading the code, never seen:** if a plugin writes its own data onto an entity in another place in the very moment in which that entity is saved, this one autosave can leave the entity out. The next save has it. And an arrow, sand or TNT that flies more than about 190 blocks in one step into land that is taken out of the memory in the same moment can be lost.
- **On Paper 26.4.1 as well:** a client can show one item too many or too few for a moment when a throw and a packet about that slot cross. And if a script heals a dead player before he respawns, he cannot move until he dies again.
- **Seen with 26.3, not explained:** in runs of many hours trial spawners in the End made more mobs than on Paper. With 26.4.1 only short runs were counted, and they were as on Paper.
- **Seen once, not explained:** a test plugin placed blocks beside sticky pistons while the server was at work there. In about 12 million rounds one block was there twice. The same run repeated did not show it again, and Paper did not show it in 2.8 million rounds.
- **A dolphin that a plugin removes** in the middle of its tick can still drop what it carries. Seen once. Nothing doubles.

## What plugins can notice

- `Bukkit.getName()` returns `Weft`, not `Paper`.
- While several threads are at work, events of places far from each other can come in another order. `one-thread=true` in `config/weft.properties` turns this off.
- Players who leave the configuration phase together come in one per tick, not all in the same one. `-Dweft.join.queue=false` turns this off.
- If a plugin edits chunk data directly through server internals, random ticks may notice the changed blocks late, after up to about 13 seconds.
- If the disk cannot keep up, Weft saves chunks a little later. `-Dweft.savegate=false` turns it off.
- If a mob throws an exception while several threads tick, it stays in the world at first, and Weft ticks on one thread for 5 seconds to look whether it happens there too. Paper removes it at once.
- While a network thread is more than a second late and none of a player's moves arrives, the time in the air before the kick for flying does not run, for at most 600 ticks from one landing to the next. Paper kicks him for a landing that still waits in the queue. `-Dweft.net.lateflying=false` turns this off.
- Between two ticks, what others look and sound like (arm swings, sounds, particles, block cracks) can arrive up to about 25 ms later than on Paper, up to 50 ms when a network thread is nearly full. The order of the packets stays the same, and answers to a player's own actions are not held back.
- The locator bar is brought up to date once for all packets that wait, not once for each. The last position is the same.
