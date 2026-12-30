<p align="center">
<img src="docs/assets/opening.webp" alt="Weft. Same plugins, shorter ticks. A Minecraft server forked from Paper. The picture shows 400 bots on Weft 1.21.4." width="100%">
<!-- versions: written by docs/assets/make.py of the branch main -->
<a href="https://github.com/jayden0903/weft/releases/tag/26.4.1-build.1"><picture><source media="(prefers-color-scheme: dark)" srcset="docs/assets/version-26.4.1-dark.svg"><img src="docs/assets/version-26.4.1-light.svg" alt="Download Weft for Minecraft 26.4.1. Beta, Java 25." width="100%"></picture></a>
<!-- /versions -->
</p>

<p align="center">
  This branch is Weft for Minecraft 26.4.1, on top of Paper 26.4.1 build 93. Paper itself calls its builds for 26.4.1 beta.<br>
  Other versions are on the <a href="https://github.com/jayden0903/weft">main page</a>. The numbers there are from 1.21.4. 26.4.1 has not been measured yet.
</p>

<p align="center">
  <b>This is a beta.</b> Tested with bots only, not yet with many real players. Back up your worlds first.
</p>

<p align="center">
  <a href="docs/compatibility.md">Compatibility</a> ·
  <a href="docs/options.md">Options</a> ·
  <a href="docs/status.md">Status</a>
</p>

### Install

1. Stop your server. You need Java 25.
2. Put the Weft jar in the place of your Paper 26.4.1 jar, not into `plugins`.
3. Start as before. `/version` says Weft.

If your world comes from an older version of Minecraft, copy it first: a world that 26.4.1 has opened cannot go back, on Weft as on Paper.

Ordinary Paper plugins run unchanged, if they run on Paper 26.4.1. **Skript and GrimAC do not yet,** in the versions that we could try. For Skript there is a [small change](docs/compatibility.md#skript-on-2641) that helps. [Which plugins were tried](docs/compatibility.md#plugins-on-2641).

With 4 or more processors the tick runs on several threads. Plugin code stays on the main thread. If something behaves differently than on Paper, write `one-thread=true` into `config/weft.properties` and restart, then start once with `-Dweft.all=false`. Most optimizations also have a switch of their own, see `/weft flags`.

### Build

You need Git and a JDK, version 25.

```sh
git clone --branch ver/26.4.1 https://github.com/jayden0903/weft.git
cd weft
./gradlew applyAllPatches
./gradlew createPaperclipJar   # the jar is in weft-server/build/libs/

./gradlew test                       # tests of Paper and Weft
./gradlew :weft-server:weftTest      # only those of Weft
```

<p align="center">
  <sub>
    Found a bug or a plugin that does not work? <a href="https://github.com/jayden0903/weft/issues">Open an issue</a> and say that you use 26.4.1.<br>
    <a href="LICENSE.md">GPL-3.0</a>, based on <a href="https://github.com/PaperMC/Paper">Paper</a>. Not related to <a href="https://github.com/Panda-GGuy/weft">Panda-GGuy/weft</a>, a mod for NeoForge with the same name.<br>
    Not an official Minecraft product. Not approved by or associated with Mojang or Microsoft.
  </sub>
</p>
