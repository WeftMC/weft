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

## Changed since build 6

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

**Repaired in build 7:** chests could lose what was in them, and armor stands and other entities could be gone, when land was saved and unloaded in the same moment. Build 6 and older builds have this fault. [More about it](#changed-since-build-6)

**Also repaired in build 7:** a plugin that asked for very many chunks without a break, for example to draw a map of the whole world, could fill the memory until the server hardly went on.

All of these are rare or hard to notice. All but the last three are only possible with several tick threads, and `one-thread=true` avoids them.

- **A player who is moved in the middle of a tick** by a plugin counts for sounds, mobs and distances at his new place one tick later than on Paper.
- **A sword that a plugin takes away while the hit waits for the main thread** still hits, because the damage was computed before. Nothing doubles.
- **Some steps with several events in a row** look again only at the block that each event is about. The upper half of a pitcher crop, for example, can grow over a block that a plugin has put there in the same moment. An item that a hopper puts into a composter can be lost if a plugin takes the composter away in that moment.
- **A plugin that replaces a block in the event about that same block,** for example farmland that a mob tramples: the block of the plugin stays. Paper writes its own over it.
- **Two hits or two villagers in one tick:** a cart with TNT that two burning arrows hit, or an End crystal that is hit twice, could explode twice, and two villagers could take the same last bed or workplace. An armor stand that two hits destroy could drop its things twice. Found by reading the code, never seen.
- **A piston whose block is replaced:** if a plugin replaces the block in front of a piston in the very moment in which the piston goes back or forth, the step is refused, and the piston stays where it is until something touches it. 8 of 50 in a test made for this, none on Paper. Nothing is lost.
- **Very big fights with thousands of items on the ground:** with about 160 players in one fight on 8 processors and 5,000 to 9,000 items lying there, the network threads are full. The ticks go on at nearly full speed, but packets wait, up to 25 seconds in a test, and some players lose the connection, cannot join or are still kicked for flying. This happened in all four fights of about 160 bots with this version (they shared the 8 processors with the server), and with Weft for 1.21.11. It got better within half a minute when the items were cleared. What counts is players times items: by default Paper 1.21.4 shows an item to everybody within 96 blocks, Paper 1.20.1 within 32. Lower values under `entity-tracking-range` in `spigot.yml` help, for example `misc: 32` and 48 for players, animals and monsters, and so does a larger `merge-radius` for items, such as 2.5. In a test with 60 bots the server then sent 44,247 packets per second instead of 240,665. Things and players are seen from less far away then. Not tried with 160 bots yet, and not compared with Paper 1.21.4 at that size. Paper 1.21.11 lost 80 of 160 bots in the same fight, at 3 ticks per second.
- **`save-all flush` can stand still,** and after 60 seconds the watchdog stops the server. Seen once, with beta 5 on a very busy computer, seconds after the start of a new world; the server still saved and stopped in order. It did not happen again in 823 such saves, 536 of them with this version. The likely cause is in a library that Paper uses too: a task that gets another place in the queue can be overlooked until the next task comes. A small test with that library alone shows it.
- **A plugin that unloads a world inside an event** can hang the server if that event came in the middle of unloading a chunk. Plain Paper hangs in the same way, also with one thread.
- **Found by reading the code, never seen:** if a plugin writes its own data onto an entity in another place in the very moment in which that entity is saved, this one autosave can leave the entity out. The next save has it, so only a crash in between would show it. And an arrow, sand or TNT that flies more than about 190 blocks in one step into land that is taken out of the memory in the same moment can be lost.
- **A line of Skript in the log:** "a trigger of Skript stays as it is" with an error below it. That part of a script then runs as on Paper, only not faster. Seen once, with Weft for 1.21.11, whose code is the same there.
- **The cooldown of a Skript command:** if the variable that stores it has a local variable in its name, for example `cooldown storage: {cool::%{_x}%}`, a script can read a wrong elapsed or remaining time. `-Dweft.skript.code=false` avoids it. Found with Weft for 1.21.11 (60 of 1,416 lines of a test made for it), read in the code of this version.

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
- While helper threads are at work, events of places far from each other can come in another order. `one-thread=true` in `config/weft.properties` turns this off.
- If a mob throws an exception while several threads tick, it stays in the world at first, and Weft ticks on one thread for 5 seconds to look whether it happens there too. Paper removes it at once.
- Between two ticks, what others look and sound like (arm swings, sounds, particles, block cracks) can arrive up to about 25 ms later than on Paper, up to 50 ms when a network thread is nearly full. The order of the packets stays the same, and answers to a player's own actions are not held back.
