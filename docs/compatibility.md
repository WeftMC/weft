# Weft for Minecraft 1.20.1: what changed, and what is known

How close Weft is to Paper in general, and how that was checked, is on the [main page](https://github.com/jayden0903/weft/blob/main/docs/compatibility.md). This page is only about 1.20.1.

## Changed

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

- **Zombies far from all players** wake up about a tenth less often than on Paper. For cows it is 5 to 12 percent.
- **Somebody who really flies** and also fills his network thread is thrown out up to 30 seconds later than on Paper.
- **Fights with about 130 or more real players,** with network threads that are full, were not tried. The kick for flying was tested with threads that were filled on purpose.
- **Two silverfish** that go into the same stone in the same tick: one of them is gone. **A villager** can use up a second seed if another one has just planted the same field.
- **A boat, minecart or painting that two hit in the same tick,** while a plugin listens to its events: the second hit is looked at again only at some points. We have not seen anything doubled there.
- **Marks on a map** that several players carry can be one step beside the right place for a few ticks.
- **The cooldown of a Skript command:** if the variable that stores it has a local variable in its name, for example `cooldown storage: {cool::%{_x}%}`, a script can read a wrong elapsed or remaining time. `-Dweft.skript.code=false` avoids it. Found with Weft for 1.21.11 (60 of 1,416 lines of a test made for it), read in the code of this version.
- **A function with `/loot`** can draw other random numbers than on Paper.
- **A plugin that teleports a player into land that is not loaded, in the moment he joins:** the chunk below him is there after two ticks instead of one.
- **Events of places far from each other** can come in another order than on Paper.
- **WorldGuard 7.0.9** can stop the server if a world is unloaded and loaded again while sand falls in it. Paper 1.20.1 does the same.
