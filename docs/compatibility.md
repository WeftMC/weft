# Weft for Minecraft 1.20.1: what changed, and what is known

How close Weft is to Paper in general, and how that was checked, is on the [main page](https://github.com/jayden0903/weft/blob/main/docs/compatibility.md). This page is only about 1.20.1.

## Changed

### Build 7, since build 6

Repairs only. There are no new features, no new optimizations and no new settings. All of these faults need several tick threads, which are always on with 4 or more processors.

**What a plugin changes in the middle of a tick stays changed.** Several threads compute the tick, but plugins are told about events one after the other on the main thread, and the thread of an area waits for that. If a plugin changed something of that area while it waited, build 6 could write back in some places what it had read before. Now every such place looks again after the wait, or the main thread does the whole step. And from the answer to an event until the area goes on, no other plugin comes in between any more, which was possible in all builds before.

A test plugin aims at just these moments, in many places at once and without a break, with switches that divide even small scenes among the threads. **Its numbers say what can happen, not how often it happens on a server.**

| What a plugin did while the area waited | Build 6 | This build | Paper |
|---|---|---|---|
| Took a door away: it stood there again | 53 of 4,377 | 0 of 4,398 | 0 of 4,404 |
| The same with a trap door | 50 of 4,446 | 0 of 4,451 | 0 of 4,458 |
| The same with a bell | 135 of 4,498 | 0 of 4,478 | 0 of 4,462 |
| The same with a furnace | 150 of 5,541 | 0 of 5,509 | 0 of 5,517 |
| Took a string between two tripwire hooks: it came back | 36 of 9,733 | 0 of 9,702 | 0 of 9,813 |
| Broke a dispenser that placed a shulker box: the box was there twice, with what was in it | 5,519 of 5,519 | 0 of 4,585 | 105 of 19,376 |
| Broke a dispenser that threw dirt: too many | 357 of 2,010,368 | 0 of 1,999,680 | 0 of 2,014,656 |
| The same with TNT | 415 of 2,003,968 | 0 of 1,998,016 | 0 of 1,999,040 |
| The same with spawn eggs | 1,212 of 1,998,976 | 0 of 2,008,128 | 0 of 2,011,392 |
| Took items from a hopper beside a comparator: too many | 124 of 1,358,208 | 0 of 1,380,288 | 0 of 1,353,792 |
| Took items from a hopper or from the ground above it: too many | 192 of 498,032 | 0 of 498,448 | 0 of 497,344 |
| Took pies from a hopper above a composter: too many | 2 of 1,873,600 | 0 of 1,886,144 | 0 of 1,876,928 |
| Took books from a hopper beside a bookshelf: too many | 8 of 1,862,592 | 0 of 1,864,000 | 0 of 1,861,184 |
| Broke a full composter while a villager emptied it: it came back | 5,828 of 5,828 | 0 of 2,135 | 0 of 1,980 |
| Took blaze powder out of a brewing stand: too much | 24 of 513,216 | 0 of 509,440 | 0 of 508,800 |
| Took dragon's breath out of a brewing stand while it brewed: it came back | 5,628 of 5,628 | 0 of 4,188 | 0 of 4,332 |
| Took meat from a campfire: too much | 49 of 453,888 | 0 of 453,888 | 0 of 453,888 |
| Put a block where a tree was growing: written over | 21 of 1,520 | 0 of 1,569 | 0 of 1,542 |
| Put a block where a nether portal was lit: written over | 64 of 3,006 | 0 of 2,967 | 0 of 2,981 |
| Killed a zombie that turned into a drowned: it dropped its loot and turned all the same | 108 of 2,036 | 0 of 2,007 | 0 of 1,988 |
| Killed a bee on its way into the hive: dead, and in the hive too | 99 of 2,997 | 0 of 3,020 | 0 of 2,968 |
| Killed an enderman that took a melon: the block was lost | 26 of 5,031 | 0 of 4,919 | 0 of 4,880 |
| Killed a piglin that let gold fall: the gold was lost | 17,308 of 17,308 | 0 of 7,445 | 0 of 4,614 |
| Changed the block in front of a piston: the piston stood still until something beside it changed | 417 of 1,920 | 0 of 1,920 | 0 of 1,920 |
| The same with a sticky piston that pulls: it left the block behind | 88 of 1,920 | 0 of 1,920 | 0 of 1,920 |
| Sent a player away while he picked something up: he still had items afterwards | 1,376 of 12,720 | 0 of 12,720 | 0 of 12,726 |
| Killed a player while he picked something up: he still had items afterwards | 1,454 of 13,332 | 0 of 13,464 | 0 of 13,530 |

Where both numbers of build 6 are the same, it went wrong every time the plugin hit that moment. By chance that is very rare. The 105 on Paper: there too the box is doubled if a plugin breaks the dispenser in the event of that very box.

With its own settings build 6 did much less of this in the same test: 1 of 4,401 doors, 1 of 4,447 trap doors, 6 of 2,041 zombies, 12 of 2,986 bees, 22 of 5,025 endermen, 24 of 3,003 portals, 204 of 1,920 pistons that stood still, 8 of 12,714 players who were sent away and 32 of 13,476 who were killed. The four that went wrong every time did so with its own settings too: 89 of 89 shulker boxes, 5,073 of 5,073 piglins, 2,173 of 2,173 times dragon's breath and 5,588 of 5,588 composters. The other lines had none. This build had none in any line. With `one-thread=true` build 6 had none either, because nothing waits there.

Two wide tests go over all of this without knowing where a fault could be. They put 294 kinds of blocks, and mobs, items and shots beside them, into land that the areas compute, listen to 67 kinds of events, and whenever an area waits, they take, swap or kill what it is just working on:

| | Acts in the first and in the second test | First test: blocks that came back or were written over | Second test: items, things and blocks taken, and there all the same, or twice |
|---|---|---|---|
| Build 6 | 43,598 and 64,801 | 740 | 119 |
| This build, three runs of the first test and one of the second | 146,391 and 67,983 | 293 | 0 |
| Paper, as many runs | 113,632 and 52,202 | 226 | 0 |

What is left in this build is what Paper has too, and as often, 2 of 1,000: water and lava that flow back, turtle eggs, fire, snow, and a block in the place of a piston's head, which the piston takes away. Only 3 of the 293 were something else, sand and an anvil, which did not come back in the runs on Paper. The test lets such blocks fall itself. In three more runs of the second test with this build, 1 of 198,819 acts went wrong: a plugin removed a piglin in the moment in which it picked something up, and what it had held lay on the ground all the same.

**Repaired, but never seen.** These gaps were found by reading the code. No test has shown the fault, neither before nor after the repair, so they prove little:

- **Tried with build 6 too, and nothing went wrong:** dead mobs that are healed, droppers and hoppers that fill something, bone meal from composters, brewing stands that begin to brew, turtles that lay eggs, endermen that put a block down, pandas that let slime balls fall, experience orbs, sculk, and trades that a plugin gives to a villager.
- **No test aims at them:** blocks with silverfish in them, two silverfish that go into the same stone, two villagers who plant the same field, the upper half of a pitcher crop, dripstones that grow together, lightning rods, pressure plates on which several stand, a player who dies while somebody takes what he drops, pigs and villagers that lightning strikes, shorn mooshrooms, boats, minecarts and paintings that two hit at once, and a second knot at a fence.

**Skript:** if the variable that stores the cooldown of a command has a local variable in its name, for example `cooldown storage: {cool::%{_x}%}`, a script reads the right elapsed and remaining time now.

**Checked for build 7,** on a Mac, not yet on Linux:

- The test that was made for the lost chests of build 5, land with 1,050 chests and 525 armor stands, saved and unloaded again and again: nothing lost in three runs, with 23,352 chests and 11,676 armor stands compared as they came back
- 40 bots in a town, among villagers who look for work and sit in boats, spread over the land, and in a run with 8 of them in the Nether and 7 in the End, all with the built-in checks on, together with a fight and the starts below: 9.6 billion comparisons with the original code, 0 different
- A fight of 150 seconds with 40 bots, plugins and 169 script files: 172 kills and 172 deaths on the server, the same numbers in the scripts for all 40 players, and none of 121 marked items doubled. 5 of them were lost when a script cancelled the drop while the inventory was full, which happens on Paper too
- 926 villagers and wandering traders with a plugin that changes or forbids what they sell: it was asked about all of them, and the 117 with work whose offers we looked at had those of the plugin. One more villager was unloaded a moment after he had found work, before the plugin heard of him, which happened once on Paper too
- 3,600 items, animals, carts and chests on the borders of chunks, unloaded and loaded again eight times while other land was loading, then a restart: nothing lost, nothing doubled
- Starts: a new world, the same world again, a world from build 6 (7,618 chunks with no block different, 3,181 entities with none lost), `one-thread=true`, and all optimizations switched off
- Stopped by the system in the middle of a busy tick with 40 players online: after the restart no block was different in 9,929 chunks, and none of 3,305 entities was lost. One player had the health of a moment earlier, and one zombie stood a tenth of a block beside its place. We think that is the last tick, which the server still ends
- 489 unit tests, in four ways of starting: 0 failed, those that need several threads stand aside with one

### Build 6, since build 5

Three repairs. There are no new features and no new settings. **If you use build 5 or an older one, please update:** the first two faults could lose things that players own.

- **Chests could lose their content, and animals, armor stands and other entities could be gone.** This happened when a chunk was unloaded in the same moment in which the autosave wrote it: the chunk was already empty in memory, and that empty one was written over the good one. Build 5 and all older builds have the fault, Paper does not. It needs several tick threads, so `one-thread=true` was not affected. Now a chunk that an autosave has begun to read is either written whole or left to the thread that unloads it, and before every write Weft looks once more whether the chunk is still there.
  - In a test made for it, which saves and unloads the same land again and again, build 5 lost the content of 52 and of 42 of 1,050 chests in two runs. With the repair it was none in seven runs, as on Paper. In tests closer to ordinary play we did not see it, with 14,644 chests looked at, so it is rare. How often it happens on a real server we cannot say.
  - What is gone already does not come back with the update. It is only in a backup that was made before.
  - If you start with `-Dweft.areas.saves=false` because of this fault, you can take that away.
  - Found by reading while we repaired it, never seen: a bed or workplace that a villager took while its chunk was being saved could be missing in the file, and an animal that walked into a chunk between its last save and its unload could be gone.
- **The memory filled up when a plugin loaded very much land.** If a plugin went through a large part of a world in one go, for example to draw a map of all of it, chunks piled up in memory until it was full. The server could then stop with an `OutOfMemoryError`, and the content of a chunk could be lost. All builds before this one have the fault. Now two things are different:
  - Weft unloads more chunks per tick when they pile up, at most as many as Paper does.
  - When the chunks in memory take up too much of it, plugins that ask for more (`World.getChunkAtAsync`) get them a little later, as soon as others have gone. Up to 1,500 requests per second always go on, more than Paper loaded in the same test. Players, teleports, chunks that a plugin asks for as urgent and everything the server needs at once never wait. `-Dweft.loadroom=false` before `-jar` switches this off.
- **A chunk that finished loading while the server waited for another one** could bring its animals, carts and items into land whose tick was running on another thread. We found this in the code and in a test made for it, and have not seen it do harm on a server.

In a test that loads land without a pause, 50 chunks at a time, with 3 GB of memory, build 5 had an `OutOfMemoryError` in 3 of 4 runs. With the repair there was none in 8 runs of 150 seconds, and none in 6 runs with 2 GB. With 3 GB it loaded about 5,300 chunks per second at about 20 ticks per second. Paper loaded about 700.

### Build 5, since build 4

Repairs only. There are no new features and no new settings. Most of these faults need several tick threads, which are always on with 4 or more processors.

**Items:**

- **An item that was there twice.** If a plugin or a script lets mobs that are already in the world pick up items (`setCanPickupItems`), two of them could take the same stack in the same tick, and each had it. In a test made for this, with a crowd of 500 mobs, it happened with 85 of 19,200 items. Now it does not happen, as on Paper.
- **Item frames.** Two arrows that hit a frame from two sides in the same tick could knock the item, or the frame, out twice: 5 of 2,736 and 6 of 2,700 in a test. Now none.
- **Blocks that drop something when they break.** A chorus flower that two arrows hit in the same tick fell down twice in 468 of 2,904 cases of a test. Now never, as on Paper. The same repair covers crops that villagers harvest and lily pads under boats.
- **Beds and workplaces of villagers.** Two villagers could get the last free one in the same tick: 5 of 168 beds and 3 of 168 lecterns in a test. Now none.
- **The same kind of fault elsewhere.** Where two can reach for one thing in the same tick, the second one looks again whether it is still there. This now also covers dropped items and experience orbs that become one, what an enderman takes or puts down, berries that a fox picks, hives, boats, minecarts, armor stands and End crystals. We found these by reading the code and have not seen them happen.

**Players:**

- **Plugins that work on network threads,** for example GrimAC, which takes down a player's hand there. If the server wrote the same value at the same moment, Weft could go on with the old value: somebody was still blocking or eating for the server although he had stopped, or a mob kept burning or sneaking. It stayed like that until the value changed again. Now the last value always counts.
- **Nobody is thrown out for flying because the server is late.** With very many players in one fight, their packets can wait for seconds, and somebody whose landing was among them was kicked with "Flying is not enabled on this server". Paper does that too. Now time in which his packets cannot get through does not count, for 30 seconds at most.
- **Spectators** who watch somebody far away are known at the new place at once, as after a teleport.

**Other things:**

- **Maps that a plugin draws** are drawn and sent in one step, so no player gets a picture that is half another player's.
- **Mobs far from all players** wake up for a moment now and then. The turns are shared out more evenly when a world is split into many areas.
- **The console** no longer gets the same error in every tick if planning a crowd ahead fails once.

## Known and open

All of these are rare or hard to notice. Most of them need several tick threads, and `one-thread=true` avoids those.

- **A hopper that a plugin breaks in the very moment in which it works:** an error can be in the log, and the server runs the next 100 ticks on one thread. We have not seen anything lost by it. Build 6 has this too.
- **A plugin that asks for thousands of chunks per second as urgent** is not held back, so it could still fill a small memory. It did not in one run with 3 GB and one with 2 GB.
- **Zombies far from all players** wake up about a tenth less often than on Paper. For cows it is 5 to 12 percent.
- **Somebody who really flies** and also fills his network thread is thrown out up to 30 seconds later than on Paper.
- **Fights with about 130 or more real players,** with network threads that are full, were not tried. The kick for flying was tested with threads that were filled on purpose.
- **A plugin that changes the block of an event in the event itself,** for example takes a door away while it is told that the signal of that door changes: the block of the plugin stays. Paper writes its own over it.
- **Two wide tests cannot reach everything.** What a plugin changes in the middle of a tick was wrong in many places, and we looked for all of them. If something comes back or is there twice all the same, `one-thread=true` helps, and please tell us.
- **Marks on a map** that several players carry can be one step beside the right place for a few ticks.
- **A function with `/loot`** can draw other random numbers than on Paper.
- **A plugin that teleports a player into land that is not loaded, in the moment he joins:** the chunk below him is there after two ticks instead of one.
- **Events of places far from each other** can come in another order than on Paper.
- **WorldGuard 7.0.9** can stop the server if a world is unloaded and loaded again while sand falls in it. Paper 1.20.1 does the same.
