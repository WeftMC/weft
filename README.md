# Weft for Minecraft 1.20.1

Weft is a Minecraft server forked from [Paper](https://github.com/PaperMC/Paper). It runs ordinary Paper plugins and is made to need less time per tick.

This branch is Weft for **Minecraft 1.20.1**, on top of Paper 1.20.1 build 196. Weft for 1.21.4 is on the branch [`main`](https://github.com/jayden0903/weft/tree/main).

> [!NOTE]
> Weft for 1.20.1 has passed a run of 24 hours on Linux. All tests were made with bots, not yet on a server with many real players. Try it on a copy of your server first, and keep a backup of your worlds.

## Using it

Download the jar from the [releases](https://github.com/jayden0903/weft/releases) and use it in place of your Paper 1.20.1 jar (not in `plugins`). You need Java 17 or newer. `/version` then says Weft.

With 4 or more processors the tick runs on several threads. Plugin code stays on the main thread. If something behaves differently than on Paper, write `one-thread=true` into `config/weft.properties` and restart, then start once with `-Dweft.all=false`. Every optimization also has a switch of its own, see `/weft flags`.

## Building

You need Git and a JDK, version 17 or 21.

```sh
git clone --branch ver/1.20.1 https://github.com/jayden0903/weft.git
cd weft
./gradlew applyPatches
./gradlew createReobfPaperclipJar
```

The first build downloads Minecraft and the sources of Bukkit, CraftBukkit and Spigot, and takes a few minutes. The jar is then `build/libs/paper-paperclip-1.20.1-R0.1-SNAPSHOT-reobf.jar`. Use it in place of your Paper jar. The server needs Java 17 or newer.

## Where the changes are

As in Paper, the source is a set of patches. Those up to `patches/server/1036` and `patches/api/0440` are Paper's. The ones after them are Weft's:

- `patches/server/1037-Weft.patch`
- `patches/api/0441-Weft.patch`

After `applyPatches` the full source is in `Paper-Server` and `Paper-API`. The files of Minecraft that Weft changes and Paper does not are named in `build-data/dev-imports.txt`; the build takes them from Minecraft itself.

Found a bug or a plugin that does not work? Please open an [issue](https://github.com/jayden0903/weft/issues) and say that you use 1.20.1.

## License

Weft is based on Paper and inherits its GPL-3.0 license. See [LICENSE.md](LICENSE.md) and [licenses/GPL.md](licenses/GPL.md).

This project is not related to the NeoForge project [Panda-GGuy/weft](https://github.com/Panda-GGuy/weft).
