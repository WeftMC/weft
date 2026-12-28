<p align="center">
<picture><source media="(prefers-color-scheme: dark)" srcset="docs/assets/opening-dark.svg"><img src="docs/assets/opening-light.svg" alt="Weft. Same plugins, shorter ticks. A Minecraft server forked from Paper." width="100%"></picture>
<!-- versions: written by docs/assets/make.py of the branch main -->
<a href="https://github.com/jayden0903/weft/releases/tag/1.20.1-beta.3"><picture><source media="(prefers-color-scheme: dark)" srcset="docs/assets/version-1.20.1-dark.svg"><img src="docs/assets/version-1.20.1-light.svg" alt="Download Weft for Minecraft 1.20.1. Beta 3, Java 17 or newer." width="100%"></picture></a>
<!-- /versions -->
</p>

<p align="center">
  This branch is Weft for Minecraft 1.20.1, on top of Paper 1.20.1 build 196.<br>
  Other versions, numbers and documentation are on the <a href="https://github.com/jayden0903/weft">main page</a>.
</p>

<p align="center">
  <b>This is a beta.</b> Tested with bots only, not yet with many real players. Back up your worlds first.
</p>

### Install

1. Stop your server. You need Java 17 or newer.
2. Put the Weft jar in the place of your Paper 1.20.1 jar, not into `plugins`.
3. Start as before. `/version` says Weft.

Ordinary Paper plugins run unchanged. Skript runs faster with 2.9.1 to 2.12.2, other releases of it run unchanged.

With 4 or more processors the tick runs on several threads. Plugin code stays on the main thread. If something behaves differently than on Paper, write `one-thread=true` into `config/weft.properties` and restart, then start once with `-Dweft.all=false`. Every optimization also has a switch of its own, see `/weft flags`.

### Build

You need Git and a JDK, version 17 or 21.

```sh
git clone --branch ver/1.20.1 https://github.com/jayden0903/weft.git
cd weft
./gradlew applyPatches
./gradlew createReobfPaperclipJar
```

The first build downloads Minecraft and the sources of Bukkit, CraftBukkit and Spigot, and takes a few minutes. The jar is then `build/libs/paper-paperclip-1.20.1-R0.1-SNAPSHOT-reobf.jar`.

### Where the changes are

As in Paper, the source is a set of patches. Those up to `patches/server/1036` and `patches/api/0440` are Paper's. The ones after them are Weft's:

- `patches/server/1037-Weft.patch`
- `patches/api/0441-Weft.patch`

After `applyPatches` the full source is in `Paper-Server` and `Paper-API`. The files of Minecraft that Weft changes and Paper does not are named in `build-data/dev-imports.txt`. The build takes them from Minecraft itself.

<p align="center">
  <sub>
    Found a bug or a plugin that does not work? <a href="https://github.com/jayden0903/weft/issues">Open an issue</a> and say that you use 1.20.1.<br>
    <a href="LICENSE.md">GPL-3.0</a>, see also <a href="licenses/GPL.md">licenses/GPL.md</a>, based on <a href="https://github.com/PaperMC/Paper">Paper</a>. Not related to <a href="https://github.com/Panda-GGuy/weft">Panda-GGuy/weft</a>, a mod for NeoForge with the same name.<br>
    Not an official Minecraft product. Not approved by or associated with Mojang or Microsoft.
  </sub>
</p>
