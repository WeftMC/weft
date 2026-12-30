# How close is Weft to Paper?

There are three kinds of optimizations.

| Kind | Which | How it was checked |
|---|---|---|
| **Identical results** | Most optimizations | 10 small scenes with the same random numbers as stock Paper build 232. The world state was compared 910 times and was always the same. |
| **Same odds only** | Random ticks (crops, leaves, fire, ice, snow) and natural spawning | They draw random numbers differently, so with the same seed other mobs appear and things grow in another order than on Paper. The odds were compared statistically (see below). |
| **Slightly different timing** | For example, how often chunk work is looked at within a tick, or spreading many logins over several ticks | Checked by reading the code, not tested separately. |

**The 910 comparisons ran with the random tick and spawning optimizations turned off, in scenes without natural spawning.** Both are on by default, so the random numbers differ and the world states cannot be compared one by one. That is why they were compared statistically. The comparison says nothing about situations that do not occur in the 10 scenes.

- **Random ticks and mob counts:** Compared with stock Paper 232 running separately. No difference was found in 37 kinds of blocks (crops, fire, ice and others) or in the number of mobs.
- **Spawn attempts:** Run inside Weft, alternating with Paper's spawning code. With about 4.15 million groups on each side, the difference was +0.05% (±0.18) in the overworld and 0.00% (±0.22) in the Nether. In the End it was +0.02% (±0.28), with about 3.15 million mobs on each side.
- **Limits:** This does not prove that there is no difference. Rare events such as growing saplings could be off by a few percent without this test noticing. Places where players crowd together, daytime, and spawn rules from datapacks have not been compared yet.

**With several threads**, random numbers are drawn in another order, and things far from each other happen in another order. What a mob or a block may do does not change. The comparisons above are with one thread. Since beta 5, several threads are always at work with 4 or more processors, so this is the normal case. With `one-thread=true` it is as in the comparisons.

If even the random numbers have to match Paper, use Paper's code with `-Dweft.all=false`. With this setting, 910 comparisons in the same scenes were all identical too.

## Changed since build 7

Build 8 is build 7 with more repairs, and it sends fewer packets about things that lie still. The repair of the lost chests in build 7 is in it. There are no new settings.

Nearly all of these faults need several tick threads and a plugin that changes blocks, items or mobs far away in just the moment in which something happens elsewhere. "By reading" means: we found the gap in the code and have not seen it happen with this version.

### What comes back or is there twice

Several threads compute the tick, but events are told one after the other on the main thread. The thread of an area waits for that. If a plugin changed something of that area while it waited, build 7 could write back in some places what it had read before. Now every such place looks again after the wait, or the main thread does the whole step.

A test plugin aims at just these moments, in 24 or 60 places at once and without a break. Its numbers say what can happen, not how often it happens on a server. Paper ran the same test with a third of the places. With `one-thread=true` build 7 ran the same as Paper, except the two lines with an item sorter and a bookshelf, and did nothing wrong.

| What a plugin did while the area waited | Build 7 | This build | Paper |
|---|---|---|---|
| Took a door away: it stood there again | 50 of 9,305 | 0 of 9,233 | 0 of 3,730 |
| The same with a trap door | 59 of 9,251 | 0 of 9,234 | 0 of 3,652 |
| The same with a bell | 78 of 9,194 | 0 of 9,151 | 0 of 3,598 |
| The same with a furnace | 151 of 11,645 | 0 of 11,565 | 0 of 4,533 |
| Broke a dispenser that placed a shulker box: the box was there twice, with what was in it | 4,350 of 4,351 | 0 of 3,641 | - |
| Broke a dispenser that threw items: too many | 126 of 4,209,984 | 0 of 4,214,720 | 0 of 1,673,728 |
| Took items from hoppers and from droppers that fill something: too many | 203 of 10,453,424 | 0 of 10,417,440 | 0 of 4,195,136 |
| Broke or emptied a chest, hopper, barrel or dropper of an item sorter with comparators: items too many or too few | 6,519 of 35,813 | 0 of 20,610 | 0 of 3,774 |
| Broke a hopper that fills a chiseled bookshelf or a jukebox: the item twice | 2,763 of 9,433 | 0 in 57,635 moves | 1,404 of 3,792, see below |
| Took away the chest that a crafter fills: planks lost | 4 of 1,905,404 | 0 of 1,905,408 | 0 of 753,408 |
| Took items that go into composters and bookshelves with a book: too many | 9 of 8,875,392 | 0 of 8,877,888 | 0 of 3,440,320 |
| Broke a full composter while a villager emptied it: it came back | 4,933 of 4,933 | 0 of 1,684 | - |
| Took blaze powder out of a brewing stand: too much | 11 of 1,065,472 | 0 of 1,063,616 | 0 of 424,000 |
| Took dragon's breath out of a brewing stand while it brewed: it came back | 4,927 of 4,927 | 0 of 3,610 | - |
| Took meat from a campfire: too much | 42 of 953,088 | 0 of 953,088 | 0 of 377,088 |
| Broke ore that the TNT of a player just blew up: dropped twice | 16,380 of 16,380 | 0 of 16,594 | - |
| Put a block where a tree was growing: written over | 29 of 3,235 | 0 of 3,235 | 0 of 1,253 |
| Put a block where a nether portal was lit: written over | 216 of 6,345 | 0 of 6,233 | 0 of 2,509 |
| Killed a zombie that turned into a drowned: it dropped its loot and turned all the same | 146 of 4,184 | 0 of 4,155 | 0 of 1,588 |
| Killed a bee on its way into the hive: dead, and in the hive too | 102 of 6,333 | 0 of 6,191 | 0 of 2,487 |
| Killed an enderman that put its block down: block twice | 396 of 27,100 | 0 of 27,110 | 0 of 10,857 |
| Killed an enderman in just the step in which it took or put a block: block twice or lost | 186 of 186 | 0 in 1,139 steps | - |
| Killed an enderman that took a melon: the block was lost | 30 of 10,426 | 0 of 10,344 | 0 of 4,161 |
| Killed a piglin that let gold fall: the gold was lost | 16,829 of 16,829 | 0 of 6,868 | - |
| Gave a villager other trades while it filled up its own: an error, and 100 ticks on one thread | 38 of 38 | 0 of 224 | - |
| Killed a mob beside a sculk catalyst that spread: an error, and 100 ticks on one thread | 158 of 158 | 0 of 4,446 | - |

Where Paper has a dash, the test was not run on it. The hopper beside a bookshelf or a jukebox: on Paper nothing waits, but there a listener can break the hopper in the middle of its own move, and then the item is twice as well. Where both numbers are the same or nearly so, it went wrong every time the plugin hit that moment. By chance that is very rare.

Two wide tests go over all of this without knowing where a fault could be. They put 316 kinds of blocks, and mobs, items and shots beside them, into land that the areas compute, listen to about 75 kinds of events, and whenever an area waits, they take, swap or kill what it is just working on:

| | Acts in the first and in the second test | First test: blocks that came back or were written over | Second test: items, things and blocks taken, and there all the same, or twice |
|---|---|---|---|
| Build 7 | 36,574 and 44,456 | 1,227 | 47 |
| This build, three runs of the first test and one of the second | 112,448 and 45,111 | 179 | 0 |
| Paper | 31,911 and 11,922 | 54 | 0 |

What is left is the same as on Paper, and as often: water and lava that flow back, turtle eggs, a block that a sticky piston pulls away, and once snow. In build 7 it was brewing stands, bells, furnaces, sculk, vaults and pistons, and what foxes, dolphins and dispensers held or threw. Along the way the tests found three gaps of which we had not known: what a fox drops when it dies, a campfire that a splash potion puts out, and trial spawners and fire beside a comparator or without ground. They are closed too.

### Repaired, but never seen

These gaps were found by reading the code. No test has shown the fault, neither before nor after the repair, so "0" proves little here:

- **Tried with build 7 too, and nothing went wrong:** water that flows, blocks that the game destroys by itself (`BlockDestroyEvent`), ice that melts, dead mobs that are healed, spawn eggs and TNT from dispensers, crafters whose items are taken, bone meal from composters, brewing stands that begin to brew, turtles that lay eggs, pandas that let slime balls fall, and trades that a plugin gives to a villager in the moment in which it rises a level.
- **No test aims at them:** blocks with silverfish in them, leaves that decay, TNT that is lit (`TNTPrimeEvent`), the upper half of a pitcher crop, dripstones that grow together, lightning rods, pressure plates on which several stand, a player who dies while somebody takes what he drops, and the wire of the redstone experiment.

### Other repairs

**Faults that could stop the server:**

- **Very many new chunks in big groups.** Since build 7 as many chunks are unloaded as come. But if a plugin asked for thousands at once, waited, and asked again, build 7 noticed it only after about a minute. In a test with 15,000 new places at once, again and again, 135,659 chunks waited meanwhile, and 2.6 of 3 GB were in use. The server got through it, with less memory it might not. Now it is noticed at once: at most 22,521 chunks, on Paper 19,950.
- **`save-all flush` that stood still** until the watchdog stopped the server. We saw it once, with beta 5. In a library that Paper uses too, a task could be overlooked until the next one came. In a test with that library alone, 59 of 10,102 tasks lay there for longer than a second, now none of 122,817. A server has never shown it again, neither before nor after the repair.

**Items and players:**

- **Whoever is killed or sent away while he picks something up** got the item all the same: it was gone with him, or he took it along to the lobby. In a test with about 130,000 items each, this happened 1,648 and 1,546 times, now never. A mob that dies in that moment takes nothing either.
- **Whoever has been sent away while a hit waits** for the main thread is not hit any more, and an arrow that a plugin has taken away hits nobody.
- **Marks on maps:** the mark of a player on a map could jump a step while he stood somewhere else.

**Blocks,** besides those in the table:

- **Pistons** that did not move, or went back without their block, because a plugin had changed one of their blocks meanwhile. In a test made for this, 204 of 1,920 did not extend and 302 came back without the block. Now none, as on Paper.
- **By reading:** sand that lands on a block that has just been placed, two farmers at one plant, beehives, creaking hearts and trial spawners that came back after they had been taken, and an item that a hopper put into a composter that was gone.

**Mobs,** besides those in the table:

- **Two villagers with the same bed or workplace:** 52 of 546 beds and 24 of 346 workplaces in a test, now none, as on Paper.
- **Several knots of a lead at one fence** after loading: 10 too many at 5,000 fences, now none.
- **By reading:** two children from one pair, End crystals and carts with TNT that explode twice, and armor stands, slimes, frames, paintings, boats, carts and drowning zombies that drop or split twice.

**Skript:**

- **"A trigger of Skript stays as it is"** with an `ArrayIndexOutOfBoundsException` below it, in the log: the thread that turns scripts into Java code read a list while the server changed it, and that part of a script stayed slow until the next start. Now it reads again. Seen once, with 1.21.11. A test that changes a list all the time shows it.
- **The cooldown of a command** whose variable has a local variable in its name, for example `cooldown storage: {cool::%{_x}%}`, gave a script the wrong elapsed and remaining time. Repaired for all 24 releases.

**Fewer packets about things that lie still:**

- **Why:** for three of four items that lie on the ground, Paper sends their speed twice a second although they do not move. And whenever a player comes near an entity, Paper sends its place again to everybody who sees it. In a big fight with thousands of items on the ground, this was most of what the server sent.
- **What is new:** once an item has lain still for 3 to 6 seconds, its speed is sent only once every 3 seconds, together with its place. When somebody comes near an entity at rest, only he is told its place if the others have been sent exactly the same already.
- **In numbers:** in a fight with 60 bots the server sent 107,348 and 116,824 packets per second instead of 215,015, with 160 bots 1.36 to 1.40 million instead of 3.46 million, about 59% less (one run of build 6, three runs of versions between build 7 and this one, on a Mac).
- **What players see:** the same as before. The place of everything that lies still is still sent every 3 seconds, so a client that has it wrong is put right as before. If the ground below an item is taken away, the item is told of in the same tick and not up to a second later. Where a block has changed or somebody digs, everybody gets the place as on Paper for 3 seconds.
- **Turning it off:** `-Dweft.tracker.lying=false` for the items and `-Dweft.tracker.newcomers=false` for those who come.

**In the log:** an error of the same kind in every tick is written once a minute and not twenty times a second, and full network threads are reported every ten minutes.

### Checked for build 8

On a Mac that had other work too, with bots and with plugins made for these tests. These are not measurements of speed. Everything here ran with the code of this build.

- **Weft's own tests:** 496, in four modes. 479 ran with the default settings, 470 with all comparisons switched on, 425 with one thread and 301 with everything off. None failed. Those that look at something which is switched off stand aside.
- **The lost chests of build 6:** the test of build 7 again, which saves and unloads land all the time. Three runs, one on the slow cores only and one with all of Weft's own checks on: 0 of 1,050 chests wrong in the world files of each run, 0 of 23,352 chests and 0 of 11,676 armor stands gone when their land came back.
- **A plugin that builds, fills chests, moves and removes things at random** in land that comes and goes, three runs, one on the slow cores only and one with all checks on: 14,777 blocks and values, 5,479 chests among them, were compared with the world files. Nothing was wrong.
- **Bots in a town, spread over the world, in a fight, in the Nether and the End, dying, with maps, and with one thread:** seven runs of one to three minutes with 40 or 60 bots, 23 plugins and scripts, and all of Weft's own checks on. 7.51 billion comparisons with the original code, no difference, no error of Weft, and nobody was thrown out. In the run for the other worlds the bots stood in the Nether and the End, and the scenes were at work there.
- **A fight with 40 bots for three minutes,** with 23 plugins, 169 scripts and all checks on: 204 kills, and the scripts had the right numbers for all 40 players. Of 138 marked items none was there twice. 8 got lost, all of them thrown with a full inventory while a script cancelled the throw, which Paper loses too. No plugin saw an event off the server thread.
- **With `-Dweft.all=false`** 40 bots walked about as with the rest, without an error of Weft.
- **Trades of villagers:** 8,700 villagers and 1,392 wandering traders were asked, and all of them had their trades. Plugins heard of 25,752 new ones, as many as on Paper. In two more runs, in which villagers come and go with their land, 441 of them were compared in the world files: nothing wrong, missing or double.
- **What a plugin does in just the moment of something else:** 130,164 items for those who are sent away and 130,392 for those who are killed, 1,920 pistons in each direction, 546 beds, 346 workplaces, 1,600 knots, 14,400 falling blocks, 432 crystals and 432 carts. Nothing was there twice or got lost.
- **Players at chests:** 16 bots open shulker boxes, move, take and throw away what is in them, are sent away and leave, while the land is saved and unloaded. All 81,920 marked things were there, once each, before the stop and after the next start, with this build, build 7 and Paper.
- **The same world state as Paper:** 1,002 comparisons in 22 small scenes beside Paper build 232, all identical. As before, that is with one thread and with the optimizations of random ticks and spawning turned off.
- **Worlds:** a new one and one of build 7 were opened, used, saved and opened again, a new one also with `one-thread=true` and with `-Dweft.all=false`. What was put into a chest and what was named was there after each start.
- **The state of each class:** a list of all fields that several threads can reach, 20,931 places in 9,578 classes. None is without a rule.

**With the state before the last repairs,** which are those of the table above, "Repaired, but never seen" and the line of Skript. Not repeated with this build, if it does not stand above:

- **The lost chests of build 6:** the test of build 7 again, which saves and unloads land all the time. Six runs, two of them on the slow cores only and two with all of Weft's own checks on: 0 of 1,050 chests wrong in the world files of each run, 0 of 46,704 chests and 0 of 23,352 armor stands gone when their land came back. A state of this version without the repair of build 7 lost 46 in the same test. Trades of villagers as on Paper, 25,752 new ones.
- **Weft's own tests:** 472 with the default settings, 463 with all comparisons switched on, 418 with one thread and 294 with everything off. None failed. Those that look at something which is switched off stand aside.
- **Bots in a town, spread over the world, in a fight, in the Nether and the End, dying, with maps, and with one thread:** nine runs of one to three minutes with 40 or 60 bots, 23 plugins and scripts, and all of Weft's own checks on. 9.52 billion comparisons with the original code, no difference, no error of Weft, and nobody was thrown out. In a tenth run for the packets with 60 bots it was 2.35 billion, no difference.
- **A fight with 100 bots for ten minutes,** with 23 plugins and 169 scripts: 2,318 kills, and the scripts had the right numbers for all 100 players. Of 154 marked items none was there twice. 23 got lost, all of them thrown with a full inventory while a script cancelled the throw, which Paper loses too. No plugin saw an event off the server thread.
- **Very many chunks,** with 3 GB of memory: if a plugin asks for 15,000 new places at once every 30 ticks, at most 22,521 chunks wait for their unload, on Paper 19,950. With the form of build 7 it was 135,659, and the memory was nearly full. When a plugin goes over a world that exists, as many wait as with build 7.
- **Skript:** a set of scripts for texts, items, values, loops and cooldowns with all 24 releases, and 102 scripts with four players with the newest release of each line, 2.10 to 2.16. The players got the same and the scripts wrote the same as on Paper. The 102 scripts ran with six of the seven releases shortly before the repairs of build 7 were added, everything else after that. Also 171 scripts with a fixed fight, with Skript 2.14.3 and 2.16.2: all variables as on Paper.
- **The same world state as Paper:** 1,002 comparisons in 22 small scenes beside Paper build 232, all identical. As before, that is with one thread and with the optimizations of random ticks and spawning turned off.
- **The faults above,** each with the test that shows it: about 130,000 items for those who are sent away and for those who are killed, 1,920 pistons in each direction, 546 beds, 346 workplaces, 5,000 fences, 14,400 falling blocks. Nothing went wrong and nothing was there twice.
- **What clients see of things that lie still,** beside Paper, with four clients that move everything themselves between two packets, as the game does: things at rest were at the same place in all 922,177 comparisons. Things that were just being moved (a piston, water, the ground dug away) were at another place for a moment in 2,469 of 285,555, mostly nearer to where the server had them than on Paper. Two runs of Paper differ in 450.
- **An item whose block somebody digs away** falls for him at once and jumps back for a moment if the server is behind. In a test with 1,728 such falls this happened in 10 percent, and in 21 percent if others came and went nearby. On Paper it was 18 and 27 percent. This too was run before the repairs of build 7 were added.
- **Blocks and items that a plugin takes or sets in just that moment,** 19 tests of about 45 seconds on several threads, with all checks on: nothing came back, was there twice or got lost.
- **TNT cannon:** ten shots with 32 charges each. All charges of a shot exploded in the same tick, as on Paper. **Maps** in frames and in hands: 1,445 times a map on a client was compared with the server, and the colors were always right. Both were run shortly before the repairs of build 7 were added.
- **Worlds:** a new one, and those of build 7, build 6 and Paper 1.21.4 were opened, used, saved and opened again, also with `one-thread=true` and `-Dweft.all=false`. After `stop`, after the signal SIGTERM and after a kill the saved chests and entities were there. Paper opened the worlds afterwards.

**On Linux:** this build has not run there yet. How far the long run with an older build is, is in the notes of the [release](https://github.com/jayden0903/weft/releases).

**Not repeated:** what stands below was checked with build 7, build 6, beta 5 and beta 4.

## Changed in build 7

Build 7 is build 6 with repairs. There are no new features and no new settings. The first repair is about things that players own, so please do not stay with an older build.

- **Chests could lose what was in them, and armor stands and other entities could be gone.** Build 6 and older builds of Weft for 1.21.4 could do that when the server saved a piece of land in the same moment in which it was unloaded: the land was written once more when it was empty already. It needed several tick threads. In a test made for it, which saves and unloads land all the time, build 6 lost the contents of 50 to 60 of 1,050 chests. Paper and build 7 lost none. We do not know how often it happens with ordinary settings. In tests that were not made for it, nothing was lost. What is lost can only come back from a backup. If you started with `-Dweft.areas.saves=false` to avoid this, you can take that away.
- **Very many chunks without a break filled the memory,** until the server hardly went on. It took a plugin that goes over a whole world that exists already, for example to draw a map of it, or one that asks for hundreds of chunks in each tick. Weft gave the unloading of chunks a fixed share of each tick, however many waited. Now as many go as come, up to what Paper does. The numbers are [below](#checked-for-build-7). A plugin that generates new land in advance, 50 or 200 chunks at a time, did not fill the memory with build 6 either.
- **A chunk that has just been loaded** could come into land where another thread was just at work, if the server thread waited for some other chunk in that moment. Weft's own checks found this once in a version for another Minecraft, with a cart in new land. With this version we have seen it only in a test made for it, and we do not know of any harm that it did.
- **Two smaller things, found by reading the code and never seen:** a bed or a workplace that a villager took while its chunk was being saved could stay free in the file, or the other way round. And something that flew into a chunk from very far away, just while it was unloaded, was gone. A very small gap is left: an arrow, sand or TNT that flies more than about 190 blocks in one step into land that is unloaded in the same moment can still be lost. Never seen.

## Checked for build 7

On a Mac that had other work too, with bots and with plugins made for these tests. These are not measurements of speed.

**Saved and unloaded in the same moment.** A plugin puts chests and armor stands into land that is saved and unloaded again and again, and compares them when the land comes back. After the stop, the chests in the world files are compared as well. "Slow" means that the server got only the slow cores of the processor.

| | Chests wrong in the world files | Chests wrong when their land came back | Armor stands gone |
|---|---|---|---|
| Build 6, 3 runs, one of them slow | 50, 56 and 60 of 1,050 | 164 of 21,210 | 28 of 2,863, counted in one run |
| Build 7, 5 runs, one of them slow | 0 of 1,050 in each | 0 of 38,920 | 0 of 19,460 |
| Paper, 2 runs, one of them slow | 0 of 1,050 in each | 0 of 15,568 | 0 of 7,784 |

- **The same moments by chance:** a plugin that builds, fills chests, moves and removes things at random in land that comes and goes. Four runs with build 7, 18,323 chests compared in the world files, nothing lost. Build 6 lost nothing in runs like these either, so this fault needs a test that aims at it.
- **Trades of villagers:** 96 villagers and 12 wandering traders whom nobody asks for their trades, and a plugin that changes every new trade. The plugin heard of all of them, as on Paper: with the default settings, with a save every five seconds, on slow processors, when it forbids the trades, and when it looks at the land around.
- **Many new trades:** 300 villagers who get new jobs all the time, while every chunk is saved twice per second. 8,700 villagers and 1,392 wandering traders were asked, and all of them had their trades. Plugins heard of as many new trades as on Paper, 25,752.

**Very many chunks,** with 3 GB of memory:

| A plugin that | Chunks that waited for their unload, at most | Memory in use after a cleanup, at most |
|---|---|---|
| goes over a world that exists, 50 chunks at a time, 150 seconds | build 6: 89,932. Build 7: 40,160 in the first seconds, then 10,000 to 23,000. Paper, 60 seconds: 2,532 | build 6: 2,965 MB. Build 7: 2,466 MB. Paper: 1,254 MB |
| asks in each tick for 25 ms whether new places are generated, 70 seconds | build 6: 274,956. Build 7: 13,222. Paper: 2,841 | build 6: 3,046 MB. Build 7: 546 MB. Paper: 321 MB |
| asks for 500 new places in each tick, 75 seconds | build 6: 270,792. Build 7: 10,019. Paper: 9,534 | build 6: 3,009 MB. Build 7: 542 MB. Paper: 1,044 MB |
| generates new land, 50 chunks at a time | build 6, 150 seconds: 6,017. Build 7, 90 seconds: 4,415. Paper, 90 seconds: 1,132 | build 6: 1,387 MB. Build 7: 974 MB. Paper: 831 MB |

The numbers of build 6 are from a run of their own. Those of build 7 in this table, and under "Few chunks" below, were made before the repair of the chests and not repeated since. In the first row build 7 loaded 7,280 chunks per second, build 6 3,315 and Paper 643, so more of them wait than on Paper. One run each. The first row was repeated six times: at most 2,567 MB after a cleanup, never out of memory, 19.8 ticks per second or more.

- **Chunks that go and come back:** six fields of 64 chunks with 1,536 items, 768 cows, 768 armor stands and 384 chests, many of them on the border of a chunk. Parts of the fields were unloaded and loaded again 60 times, 12,418 chunks in all, while items flew over the borders and up to 50 other chunks were on the way. Then the server was stopped in the middle of it and started again. Everything was there once, before and after the stop, as on Paper. It was the same with the world split into many areas and all of Weft's own checks on, while every chunk was saved every two seconds (774 million comparisons, no difference).
- **40 bots with plugins, scripts and all of Weft's own checks on,** three to four minutes each: a town, bots spread far apart, half of them in the Nether and half in the End, and a fight. 10.36 billion comparisons with the original code, no difference, and always on several threads.
- **Weft's own tests:** of 468 tests, 451 ran to the end with the default settings, 442 with all comparisons switched on, and 399 with one thread. The others were left out in that mode. None failed. With everything switched off 65 fail, the same ones as before these repairs. We have not looked into each of them.
- **Few chunks:** with 100 and 1,000 chunks per second that come and go, a tick took 0.6 and 0.8 ms on average, as with build 6 (0.6 and 0.9 ms). On Paper it was 0.3 and 0.6 ms.
- **Starts:** a new world, the same world again, and a world made by build 6: a chest with items and an armor stand were still there. Also `one-thread=true` and everything switched off. No errors.

**Not repeated:** everything below, and the run of 24 hours on Linux, which was started with build 6.

## Changed since beta 5

Build 6 is beta 5 with repairs of small faults. There are no new features and no new settings.

Nearly all of these faults need several tick threads. Most of them also need a plugin that changes blocks, items or players far away while something happens elsewhere, for example one that resets an arena or a mine.

**Things that two mobs took, and players who got stuck:**

- **Items that two mobs picked up:** if a plugin lets mobs pick things up after they have spawned (`setCanPickupItems`), two of them could take the same item in the same tick, and it was there twice. In a test with pairs of husks this happened to up to 644 of 28,000 items, now to none.
- **Blocks that two endermen picked up** in the same tick were there twice as well, up to 205 of 16,800 in a test. Now none.
- **The same moment elsewhere:** two raiders and one banner, a cart with a hopper that takes an item, two arrows that hit a frame, a painting, a boat or a cart, items and experience orbs that merge, two animals or villagers that want the same partner, crops and berries, bees that go into a hive, and silverfish that go into a stone. These are precautions. We found them by reading the code and have not seen any of them happen with this version.
- **Eating, blocking and drawing a bow:** plugins such as GrimAC stop the use of an item on a network thread. If the server changed the same thing in just that moment, the player could do none of the three until he joined again. Sneaking, sprinting, gliding and other states could stay wrong in the same way.
- **Kicked for flying:** in a fight with so many players that the network threads are full, the landing of a player could wait there for seconds, and he was kicked for flying. Such ticks no longer count, for at most 30 seconds from one landing to the next. Whoever really flies is still kicked, and with network threads that keep up everything is as on Paper.
- **Two packets in the wrong order:** a player whom a plugin teleported while somebody near him moved could get the packet of the teleport before one that had been sent to him earlier. In our tests it was always a sound.

**Cannons and maps:**

- **TNT cannons** shot much shorter than on Paper, a third of the distance in a test. `max-tnt-per-tick` counts for a whole world, and it was shared out in such a way that some charges of a cannon exploded one tick before the others. Now they explode in the same tick, and the shots fly as far as on Paper. The limit holds as before. Only in the one tick in which several cannons are lit at once can more TNT burn than it says.
- **Maps that a plugin draws,** for example pictures on walls: if players in two places looked at the same map, one of them could be sent what was just being drawn for the other. That player was kicked with "Internal server error" and the server went on with one thread until the restart, or a part of the picture was wrong.
- **Marks on maps:** if the same map hung in frames in two places, somebody who only looked at it could have a mark on it for a moment. On Paper only those who carry the map have one, and now it is the same here.

**Blocks and items:**

- **Blocks that came back after a plugin had taken them, or that were written over.** Repaired for sugar cane, cactus, melon and pumpkin stems, chorus flowers, bamboo, trees, sponges, berries, suspicious sand, scaffolding, redstone ore, note blocks, dripleaves, turtle eggs, farmland, composters, pressure plates, buttons, targets, tripwires, and doors that a mob opens. With redstone ore and tripwires this could also end the work on several threads until the restart.
- **Pistons, water and lava** could write over a block that a plugin had put in their way in just that moment. Water that dried up could take such a block along.
- **Lava beside water** stopped after the first direction if a plugin listened to `BlockFromToEvent`, so a block of cobblestone was missing. Events of other places could also come between those of one source of water. Both were new in beta 5.
- **A burning arrow** did not light TNT if a plugin removes arrows when they hit. New in beta 5.
- **Sand that goes through an End portal** did not land if `allow-unsafe-end-portal-teleportation` is on. New in beta 5.

**Players and mobs:**

- **Mobs far from all players** wake up for a moment now and then. If a world was split into many areas, they did that less often than on Paper: with 20 areas, cows and zombies less than half as often in a test, and mobs that stood still hardly ever. Now every area gets its turn, no matter how many there are. The more areas there are, the more it stays below Paper, see the numbers further down.
- **Lost connections after a start:** if mobs in several places began to move at the same moment, packets could get a wrong number, and a client that gets one of these closes the connection. A check found it. We have not seen it happen to a client.
- **Whoever dies or leaves** while his hit waits for the main thread hits nobody any more.
- **A weapon that breaks** could empty the other hand if a plugin had just put something else into the main hand.
- **Wardens and villagers:** a few small objects that Minecraft shares between mobs were used by two threads at the same time. A warden could begin too late to count the time until it digs itself in, and villagers of two worlds with different times of day could get each other's activity.
- **Messages about a death** that go to other teams only, and some packets to all players, could end in an exception if somebody left at that moment.
- **Spectators** who watch somebody in another place count for sounds, mobs and distances there in the same tick. Repaired after a check found it in Weft for a newer version, not tried with this one.
- **Plugins that listen to nothing but `EntityPoseChangeEvent`**, or to one of a few other rare events, could act once after a start in the middle of what a player does with his hands.

**Other things:**

- **`/random` and `/loot`** in a function that runs in the middle of a turn, for example as the reward of an advancement, use the numbers of the named sequence, as on Paper.
- **Minecarts that stand on the ground** cost next to nothing again. In beta 5 they were computed in every tick.
- **`/version`** no longer asks GitHub which build of Paper this is. It said "Unknown version", or there was a long error in the console.

**Checked again with this version,** with bots:

- **Items and blocks that two mobs want in the same tick:** three runs with 28,000 items between two husks each and 16,800 blocks between two endermen each, with the default settings, with plugins listening, and with Weft's own checks on. Nothing was there twice or got lost, as on Paper. Before the repair it was 444 to 644 items and 149 to 205 blocks a run with the default settings.
- **Two threads that change the same state of a player or a mob,** 24 cases with 200 rounds each: always right afterwards, as on Paper. Before the repair the use of an item was wrong for good in 139 of 200 rounds.
- **Kicked for flying,** one bot whose network thread was held up on purpose: a landing that waited 6 or 15 seconds did not get him kicked. Bots that really hovered were kicked after 4 to 5 seconds as on Paper, and after 34 to 40 seconds if their network thread was late all the time.
- **Players teleported by a plugin 40 times a second,** 40 clients, ten runs of about a minute: all packets went out in their order. Before the repair two of them were swapped in about 4 of 10 such runs.
- **Weft's own tests:** 441 tests with the default settings, with all comparisons switched on, and with one thread. None failed.
- **A town with 40 bots and a fight with 60,** two minutes each, with 23 and 24 plugins, scripts, and all of Weft's own checks on: 1.59 billion comparisons with the original code, no difference, and always on several threads.
- **Blocks and items that a plugin takes or sets in just that moment,** 19 tests of 40 seconds on several threads: nothing came back, was there twice or got lost.
- **A world made by beta 5** opened with its blocks, items and entities.

**Checked before the last repairs,** those of things that two mobs took and of players who got stuck:

- **TNT cannons beside Paper:** 8 shots with 32 charges each, once with the default settings and once with the world split into many areas. The charges exploded in the same tick in 8 of 8 shots, as on Paper. Before the repair it was 0 of 8.
- **300 TNT lit in one place in one tick:** 100 of them burn in each tick, the default limit, as on Paper.
- **Maps in frames and in hands,** one of them drawn by a plugin, 9 clients in several places, three runs: 1,056 times a map on a client was compared with the server, and the colors were always right. Nobody who only looked at a map had a mark on it, and nobody was kicked.
- **Mobs far from all players,** 360 of each kind beside Paper, ten minutes of game time: with 20 areas, cows woke up 5,012 times (Paper 5,015), zombies 5,301 times (5,715) and villagers 841 times (752). With 62 areas it was 3,224 (3,869), 4,138 (4,371) and 1,146 (1,100). If the mobs do not move at all, they wake up 80 to 88 percent as often as on Paper with 20 areas, and 66 to 82 percent as often with 62.
- **Four cannons at once,** more TNT than the limit: in 12 of 16 shots all charges exploded in the same tick, on Paper too.

**Checked before the repairs of cannons and maps too:**

- **About 200 small scenes with blocks, beside Paper:** pistons, water, lava, plants, redstone, falling sand, explosions and more, on several threads, with a plugin that writes down every event. Of 93,000 lists of events and results, 71 were not known from a run of Paper. In a second run of Paper it was 80. In a mixed scene, 10 of 13,426 gold blocks set by a plugin were missing at the end, with Paper 9 and 15.

**On Linux:** how far the long run with build 6 is, is in the notes of the [release](https://github.com/jayden0903/weft/releases).

**Not repeated:** the tests of beta 5 with every release of Skript, and with 100 bots. What stands below was checked with beta 5 and beta 4.

## Changed in beta 5

**Faults that could stop the server** (beta 4, only with several tick threads):

- **Very many entities in one place:** with more than about 16,000 entities (dropped items count) in one area, the server stood still or ended. In a test with 20,000 dropped items and 3 GB of memory, beta 4 ran out of memory and ended after a few seconds. Beta 5 stays at 20 ticks per second on several threads.
- **A group teleported out of a crowd:** this could end in an exception that stopped the server. It was seen with Weft 1.20.1. We could not make it happen with 1.21.4, whose code was the same.
- **An exception in the very first tick on several threads** ended the server. Now it goes on with one thread, as with later ones.

**Items and players:**

- **Items that came back or doubled:** if a plugin took the items of a player in the same moment in which that player swapped hands, used an armor stand, or placed, threw or used an item, the items could come back. What a player does with his hands is now one step, as on Paper. In tests in which a plugin cleared inventories all the time this happened hundreds of times in 45 seconds with beta 4, and not once with beta 5.
- **The same with frames, armor stands and campfires:** an item that is hit out of a frame could come back, the items of an armor stand that breaks could be lost, and food from a campfire could be there twice, if a plugin took the item or the stand away in the same moment.
- **The packets of a player** who was moved far away by a plugin while one of them was handled could be handled too early or at the same time. Now they wait for their turn.
- **A mob that appears together with what it rides**, such as a chicken jockey, could be written by two threads at the same time. Found by a check in Weft for a newer version, whose code was the same.
- **A hit is one step** whichever of its events a plugin listens to, and nobody dies twice of one hit.
- **After a teleport or a change of worlds** by a plugin, a player is known in the new place at once. Before, such a teleport could make Weft go back to one thread.
- **What a plugin spawns beside a player who has just joined** (a pet, a hologram) was not valid for one or two ticks if the server had put off his first tick, and some plugins then spawn a second one. Now it is as on Paper: at most in the tick of the join itself.
- **Time played** and the other clocks in the statistics of a player were a little too low in the file if it was written in the middle of a tick.
- **Minecarts** that rested on a boat or a shulker stayed in the air when that was taken away. Now they fall.

**The world:**

- **Blocks that dropped twice or got lost.** This needs a plugin that listens to such events (or to new items in the world), and a plugin that breaks or sets a block in just that moment. The items of a block could be there twice when it broke by itself: a cactus without room, a torch in flowing water, TNT that begins to burn, sand that begins to fall, rails and redstone that lose their ground, and what a piston breaks or pushes. Sand that landed could overwrite a block that had just been placed there. Coral that died, a daylight detector, and other blocks that change by themselves, could be written back after they had been taken. Now each of these is one step, as on Paper.
- **Blocks beside a block that a plugin changes far away** could be updated by the wrong thread, later than on Paper. With Weft 1.20.1 this ended the work on several threads until the restart.
- **A chunk whose data could not be made** when it was saved counted as saved. Now it is saved again later.
- **Animals of new land:** two could get the same UUID, and then the second did not come into the world. Paper has the same gap, but it was more likely with Weft, where more threads make land.
- **Loot tables that read `/data` storage** could find nothing in the moment in which a command wrote there.
- **Blocks that a plugin's `BlockPopulator` or an event captured** could go to the wrong list when several threads were at work.
- **Sounds:** if an area played a sound for the players near it in the moment in which somebody died, left or changed the world, the turn of that mob or player could end in an exception.
- **A list of entities that grew** in the moment in which another thread looked through it ended the work on several threads until the restart.
- **Memory:** players who had left were kept in memory until others took their place.

- **Citizens:** in beta 4, some kinds of mobs (bats, squid, fish) could stop spawning around player NPCs while helper threads were at work. Fixed: in a scene with 10 NPCs as many mobs spawn as on Paper. NPCs of type player count as players for random ticks and natural spawning, as on Paper.
- **Shared tables:** with helper threads, beta 4 could read some tables while the main thread was changing them. All of these are fixed, and none of them affects `one-thread=true`.
  - The table of chunks with scheduled ticks could break when players far from each other loaded new chunks. The server then wrote an error and went on with one thread until the next start. Seen once, with 100 spread-out bots.
  - If a plugin hides entities from players, the list of a player could be left with a wrong entry. Seen in a test.
  - Two threads could each make their own Bukkit object for the same registry entry, so a comparison with `==` could fail. Seen once that two threads wrote at the same time, not what it did.
  - Found only by reading the code: block updates far away that got lost while a plugin's `BlockPopulator` ran, End crystals destroyed far from the dragon, the table of players, the boards of players, and the check of the world border.
- **Several threads all the time:** they used to come and go by themselves, now they stay. 1.07 million plugin events of up to 88 kinds, joins and leaves in a rush, `/reload` and restarts with 60 players online, with helpers at work from the first player on: all plugin code ran on the main thread, and nobody lost data.

## Checked for beta 5

With bots, like everything here.

- **Weft's own tests:** 427 tests with the default settings, with all comparisons switched on, and with one thread. None failed.
- **An hour on Linux** with 8 processors, 60 bots, 22 plugins and 101 scripts: 20 ticks per second, no crash, always on several threads, and no player kept in memory by Weft. A world made by beta 4 opened with all its blocks and entities, and on Paper again afterwards. After a stop in the middle of a tick with 40 bots, no block differed in 3,162 chunks and none of 1,124 entities was missing.
- **A fight of 100 bots,** ten minutes, 24 plugins with GrimAC, 169 scripts: 20 ticks per second. The server and the scripts counted the same 2,181 kills for every player. Of 168 marked items none was doubled. 9 were lost when a plugin cancelled a throw while the inventory was full.
- **The same with Weft's own checks on,** 60 bots, five minutes: 2.69 billion comparisons with the original code, no difference. A town with 40 bots, 23 plugins and 101 scripts: 1.76 billion, no difference.
- **Every release of Skript:** 101 scripts and four clients in a fixed sequence, on Paper and on Weft, for each of the 24 releases. What the clients got (337 lines) and what the scripts did (253 lines) was the same every time. Weft's checks compared 432 million times on the way, no difference.
- **Items taken away while players use their hands:** a plugin takes the items of players far away all the time. In 45 seconds each with beta 4, 102 stacks came back after swapping hands, 151 from armor stands, and 481 blocks too many were placed. With beta 5 none, as on Paper.
- **Items in frames, on armor stands and in campfires,** the same test, before and after the last repairs: 110 of about 4,800 items came back from frames, 49 of about 8,000 on armor stands were lost, and one from a campfire was there twice. After: none.
- **Blocks that a plugin breaks or sets in just the moment in which they break, fall or land,** before and after the last repairs: in each run of 35 to 45 seconds 11 to 144 of 9,000 to 123,000 blocks were there twice (cactus, torches in water, TNT, sand, coral, rails and redstone, daylight detectors, blocks in front of pistons), and sand overwrote 3,775 of 23,772 blocks that had just been placed. After: none.
- **20,000 dropped items in one place, 16 clients:** beta 4 ran out of memory (3 GB) and ended after a few seconds. Beta 5 stayed at 20 ticks per second on several threads, and all items were still there.
- **Players sent to another world 6,900 times** by plugins, by listeners that change the target, and by respawns, 32 clients: everybody was where he had been sent, and only once. In the runs before the last repair a sound could end in an error message while somebody died. After it: none.
- **An armor stand spawned beside each player who has just joined:** with the build before, 15 of 16 were not valid for one or two ticks. Now, in 10 runs with 160 of them, 6 were not valid in the tick of the join and valid in the next one. Paper does the same: 1 of 64.
- **Carts and other things that lose the boat or shulker they stand on:** 78 pairs, on Paper 0 carts in the air afterwards, with beta 4 10, with beta 5 0.
- **A plugin that does about 65 kinds of things in far places in the middle of events**, 40 clients, 15 runs of two to three minutes: no crash, no return to one thread, and no packet that a client could not read. In one more run the server hung after the plugin had unloaded a world inside an event that came in the middle of unloading a chunk. Plain Paper hung in the same way. 564 things through Nether and End portals: the same number arrived as on Paper.
- **Shortcuts against Paper's way:** 373 million comparisons in two runs. 1,312 of them differed, all for one reason: a player who is moved far away in the middle of a tick, for example a spectator who follows somebody, counts for sounds and mobs at his new place one tick later than on Paper.
- **Not repeated for beta 5:** the scenes with the same random numbers, and runs of more than an hour. What stands below was checked with beta 4.

## Known and open

**Repaired in build 7:** chests could lose what was in them, and armor stands and other entities could be gone, when land was saved and unloaded in the same moment. Build 6 and older builds have this fault. [More about it](#changed-in-build-7)

**Also repaired in build 7:** a plugin that asked for very many chunks without a break, for example to draw a map of the whole world, could fill the memory until the server hardly went on.

All of these are rare or hard to notice. Big fights, an item on a block that is not really there, a chest in the place of a comparator, and a world that is unloaded inside an event can also happen with one thread. All others are only possible with several tick threads, and `one-thread=true` avoids them.

- **A player who is moved in the middle of a tick** by a plugin counts for sounds, mobs and distances at his new place one tick later than on Paper.
- **A sword that a plugin takes away while the hit waits for the main thread** still hits, because the damage was computed before. Nothing doubles.
- **A door, a rail or a lamp** whose signal changes in the very moment in which a plugin changes the same block can miss that signal until the next change beside it. Found by reading the code, never seen.
- **A plugin that replaces a block in the event about that same block,** for example farmland that a mob tramples: the block of the plugin stays. Paper writes its own over it.
- **A chest that a plugin puts in the place of a comparator** in the very moment in which that comparator switches can be empty. Paper has this too, and `one-thread=true` does the same as Paper. In a test made for it: Paper 721 of 516,347, this build 11 of 445,033 with the default settings, and 2,478 of 444,103 with settings that make the threads wait for each other more often (build 7 with those: 2,725 of 444,338).
- **Very big fights with thousands of items on the ground** can fill the network threads. With build 6, about 160 players in one fight on 8 processors, and 5,000 to 9,000 items lying there, the ticks went on at nearly full speed, but packets waited, up to 25 seconds in a test, and some players lost the connection, could not join or were kicked for flying. This happened in all four fights of about 160 bots (they shared the 8 processors with the server). This build sends less than half as many packets in such a fight, see above. Whether the waits are gone on such a server has not been tried yet. What counts is players times items: by default Paper 1.21.4 shows an item to everybody within 96 blocks, Paper 1.20.1 within 32. Lower values under `entity-tracking-range` in `spigot.yml` help too, for example `misc: 32` and 48 for players, animals and monsters, and so does a larger `merge-radius` for items, such as 2.5. Things and players are seen from less far away then.
- **An item on a block that is not really there:** if a plugin shows a player blocks that are not in the world (`sendBlockChange`) and takes them back, or his client has filled or emptied a bucket that the server refuses, an item there can lie at the wrong height for him until its place is sent again, after 3 seconds at most. On Paper the same happens, but it ends sooner if just then somebody else comes near.
- **A plugin that unloads a world inside an event** can hang the server if that event came in the middle of unloading a chunk. Plain Paper hangs in the same way, also with one thread.
- **Found by reading the code, never seen:** if a plugin writes its own data onto an entity in another place in the very moment in which that entity is saved, this one autosave can leave the entity out. The next save has it, so only a crash in between would show it. And an arrow, sand or TNT that flies more than about 190 blocks in one step into land that is taken out of the memory in the same moment can be lost.

## Checked for beta 4

With bots, like everything here.

- **World state:** with 4 processors and the default options of beta 4, the 12 scenes ended as on Paper, with the one known exception in the order of packets. With more processors helpers are tried in two of the scenes, and then the random numbers differ.
- **Fights with GrimAC:** two scripted fights, the same reports and events as on Paper.
- **Shortcuts against Paper's way:** 5.4 billion comparisons in a town, in PvP with all plugins and with players who come and go, with one thread, several, and a number that changes all the time. No difference.
- **Plugins on several threads:** a plugin written for this hears every event and reaches into far places and other worlds, together with 18 real plugins. Every listener and task ran on the main thread, one at a time. It found one fault, now fixed: events of other places could come between the damage and the death of one attack, so a plugin that remembers the last attacker could read the wrong one. Not tried yet with several threads: MythicMobs and ModelEngine.
- **Handlers that see packets:** plugins that change, drop, delay, add or keep packets, also added and removed in the middle of a tick, with compression and encryption. Every client got the same bytes as with Paper's code.
- **Faults on purpose:** exceptions, blocked threads and helpers that die, 16 kinds in a running server. It always went on and stopped in order.
- **105 minutes without a break** on two servers with 8 vCPUs, 100 fighters with all plugins and scripts on one and 60 players spread out on the other: 20.0 ticks per second to the end, ticks of about 9 to 11 and 7 to 8 ms, longest tick after the start 93 and 155 ms. The memory in use did not grow. The only errors came from the missing internet of the test servers and from Essentials, which does not know the version.
- **Two hours of joining and leaving, 87,769 joins** (Mac, 8 processors): no error of the server, all player files and chunks intact. The memory in use with nobody online went from 325 to 376 MB, most of it in the first hour.
- Both long runs were made before the last change, which only concerns servers with 4 to 7 processors.
- **There and back:** one world went from Weft to Paper, back and to Paper again, another one from beta 4 to beta 3 and back, twice. Nothing was missing. (Before the last repairs.)
- **Killed in the middle, three times, with 60 clients joining and leaving:** every chunk and every player file could be read afterwards. (Before the last repairs.)
- **Start, stop and second start** with 1, 2, 4 and 8 processors, `/reload confirm`, spark, `/mspt` and `/tps`: no error that Paper does not have.

## Checked for beta 3

- **World state:** the 12 scenes ended as on Paper again, with the same one exception in the order of packets.
- **Fights with GrimAC:** two scripted fights, the same reports and events as on Paper.
- **Shortcuts against Paper's way:** about 3.3 billion comparisons in a town and in PvP, with one and with several threads. One difference, seen once in about 30 rounds of players joining and leaving (whether an axolotl's idle behaviour may be skipped), which also happened with beta 2. We have not explained it yet.
- **Found after the release, only with `-Dweft.areas=true`:** while the land around a player is still loading, chunks within 128 blocks of the player can belong to another area. Such chunks get no random ticks and no mob spawns until the land in between is there. This happened in about half of the rounds of a test with 60 clients who join and leave far apart. By their code, the older betas have the same gap. **Fixed in beta 4:** 8 rounds without a difference. What remains is a player whose own chunk is not loaded yet: that player counts for no chunk until it is.
- **There and back:** one world went from Weft to Paper, back to Weft and to Paper again, nothing was missing.
- **60 clients joining and leaving with a stop in the middle:** on 1, 2 and more processors, with one and with several threads. All player files and chunks were intact.
- **All connections lost at once, then a stop or `/reload`:** plugins hear that every player has quit.
- **20 minutes of PvP with 100 bots, all plugins and scripts:** 19.9 ticks per second, average tick 10.8 ms, longest 182 ms. The memory in use did not grow.

The 20 minutes of PvP, the way there and back, and the comparisons in the town ran with the build before the last three changes (plugins hear of every quit at a stop, backups of player files, land for many joining players). The scenes, the fights, the unit tests, the joining and leaving with a stop, and part of the comparisons were repeated with the final code.

## Checked for beta 2

With bots, like everything here.

- **World state:** 12 scenes with the same random numbers ended in the same state as on Paper. In one of them the packets come in another order, but they also differ between two runs of Paper.
- **Fights with GrimAC:** two scripted fights. Every client got the same packets in every tick as on Paper, and GrimAC reported the same.
- **Shortcuts against Paper's way:** about 1.9 billion comparisons in a town and in PvP, no difference.
- **There and back:** one world went from Weft to Paper, back to Weft and to Paper again. Blocks, chests, entities, scores and players were all still there each time.
- **`/reload confirm` three times** with ProtocolLib, Skript and players online: the same error lines as on Paper.
- **60 clients joining and leaving about 700 times in 36 seconds, with a stop in the middle:** all player files and chunks were intact after the restart.
- **20 minutes of PvP with 100 bots, all plugins and scripts:** the memory in use did not grow.

Most of these ran with the build right before the last three small repairs. The scenes, the unit tests, the 700 joins and part of the comparisons were repeated with the final code.

**Skript's alias error:** `Could not load aliases concurrently` is a fault in Skript (seen in 2.14.3) that also happens on stock Paper. Skript reads its aliases on a second thread while add-ons such as SkBee change the same tables. Weft now prevents it without touching the plugin file. With an add-on that provokes the error, 34 of 42 starts failed on Paper and 0 of 40 on Weft.

## Checked for the first beta

All of this was done with bots. No run lasted for hours, and there were no real players.

- **Fights with GrimAC:** 8 bots played the same two fights on both servers. Every client got the same packets in every tick (about 430,000 in all), and GrimAC reported the same. Within a tick, 11 recipe book packets came at a slightly different place.
- **Shortcuts against Paper's way:** 60 fighters with many plugins and scripts, 660 million comparisons in 181 checks, no difference.
- **Skript and ProtocolLib:** Skript's own tests gave the same results as with Paper's code. ProtocolLib was asked about 870,000 times and never on a wrong thread.
- **18 real plugins, also with `/reload`:** no error that Paper does not have. A few of the 383 recorded answers differ from a stored Paper run. Most of them also differ between two Paper runs, but not all are explained yet.
- **There and back:** one server folder was opened by Paper, Weft, Paper, Weft and Paper again. Weft reported no errors.
- **21 minutes with 60 fighters:** the memory in use did not grow.

## What plugins can notice

- `Bukkit.getName()` returns `Weft`, not `Paper`.
- If a plugin edits chunk data directly through server internals, random ticks may notice the changed blocks late, after up to about 13 seconds.
- If the disk cannot keep up, Weft saves chunks a little later. A villager without offers draws them when it is saved, so with the same seed the offers can differ from Paper's. This was seen on 2 processors. `-Dweft.savegate=false` turns it off.
- A plugin that listens to packets sees fewer of those about the speed and the place of things that lie still, see [above](#changed-since-build-7).
- While helper threads are at work, events of places far from each other can come in another order. `one-thread=true` in `config/weft.properties` turns this off.
- If a mob throws an exception while several threads tick, it stays in the world at first, and Weft ticks on one thread for 5 seconds to look whether it happens there too. Paper removes it at once.
- Between two ticks, what others look and sound like (arm swings, sounds, particles, block cracks) can arrive up to about 25 ms later than on Paper, up to 50 ms when a network thread is nearly full. The order of the packets stays the same, and answers to a player's own actions are not held back.
