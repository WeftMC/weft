<p align="center">
<img src="docs/assets/opening.webp" alt="Weft. Same plugins, shorter ticks. A Minecraft server forked from Paper. The picture shows 400 bots on Weft 1.21.4." width="100%">
<!-- versions: written by docs/assets/make.py of the branch main -->
<a href="https://github.com/jayden0903/weft/releases/tag/26.3-test.1"><picture><source media="(prefers-color-scheme: dark)" srcset="docs/assets/version-26.3-dark.svg"><img src="docs/assets/version-26.3-light.svg" alt="Download Weft for Minecraft 26.3. Test version, Java 25." width="100%"></picture></a>
<!-- /versions -->
</p>

<p align="center">
  This branch is Weft for Minecraft 26.3, on top of Paper 26.3 build 278.<br>
  Other versions are on the <a href="https://github.com/jayden0903/weft">main page</a>. The numbers there are from 1.21.4. 26.3 has not been measured yet.
</p>

<p align="center">
  <b>This is a first test version, for test servers only.</b> Tested with bots, never with real players.<br>
  Back up your worlds first: a world that 26.3 has opened cannot go back to an older version, on Weft as on Paper.
</p>

<p align="center">
  <a href="docs/compatibility.md">Compatibility</a> ·
  <a href="docs/options.md">Options</a> ·
  <a href="docs/status.md">Status</a>
</p>

### Install

1. Stop your server and copy it. You need Java 25.
2. Put the Weft jar in the place of the Paper 26.3 jar in the copy, not into `plugins`.
3. Start as before. `/version` says Weft.

Ordinary Paper plugins run unchanged. [Which ones were tried](docs/compatibility.md#plugins-on-263). Skript 2.17.1 and 2.17.2 run as on Paper. The faster ways that Weft has for Skript on other versions are not there yet.

With 4 or more processors the tick runs on several threads. Plugin code stays on the main thread. If something behaves differently than on Paper, write `one-thread=true` into `config/weft.properties` and restart, then start once with `-Dweft.all=false`. Most optimizations also have a switch of their own, see `/weft flags`.

### Build

You need Git and a JDK, version 25.

```sh
git clone --branch ver/26.3 https://github.com/jayden0903/weft.git
cd weft
./gradlew applyAllPatches
./gradlew createPaperclipJar   # the jar is in weft-server/build/libs/

./gradlew test                       # tests of Paper and Weft
./gradlew :weft-server:weftTest      # only those of Weft
```

<p align="center">
  <sub>
    Found a bug or a plugin that does not work? <a href="https://github.com/jayden0903/weft/issues">Open an issue</a> and say that you use 26.3.<br>
    <a href="LICENSE.md">GPL-3.0</a>, based on <a href="https://github.com/PaperMC/Paper">Paper</a>. Not related to <a href="https://github.com/Panda-GGuy/weft">Panda-GGuy/weft</a>, a mod for NeoForge with the same name.<br>
    Not an official Minecraft product. Not approved by or associated with Mojang or Microsoft.
  </sub>
</p>
