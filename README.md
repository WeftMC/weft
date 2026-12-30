<p align="center">
<img src="docs/assets/opening.webp" alt="Weft. Same plugins, shorter ticks. A Minecraft server forked from Paper. The picture shows 400 bots on Weft 1.21.4." width="100%">
<!-- versions: written by docs/assets/make.py, change them there -->
<a href="https://github.com/WeftMC/weft/releases/tag/26.4.1-build.1"><picture><source media="(prefers-color-scheme: dark)" srcset="docs/assets/version-26.4.1-dark.svg"><img src="docs/assets/version-26.4.1-light.svg" alt="Download Weft for Minecraft 26.4.1. Beta, Java 25." width="50%"></picture></a><a href="https://github.com/WeftMC/weft/releases/tag/26.3-build.3"><picture><source media="(prefers-color-scheme: dark)" srcset="docs/assets/version-26.3-dark.svg"><img src="docs/assets/version-26.3-light.svg" alt="Download Weft for Minecraft 26.3. Beta, Java 25." width="50%"></picture></a><a href="https://github.com/WeftMC/weft/releases/tag/26.2-build.2"><picture><source media="(prefers-color-scheme: dark)" srcset="docs/assets/version-26.2-dark.svg"><img src="docs/assets/version-26.2-light.svg" alt="Download Weft for Minecraft 26.2. Beta, Java 25." width="50%"></picture></a><a href="https://github.com/WeftMC/weft/releases/tag/1.21.11-build.2"><picture><source media="(prefers-color-scheme: dark)" srcset="docs/assets/version-1.21.11-dark.svg"><img src="docs/assets/version-1.21.11-light.svg" alt="Download Weft for Minecraft 1.21.11. Beta, Java 21." width="50%"></picture></a><a href="https://github.com/WeftMC/weft/releases/tag/1.21.4-build.8"><picture><source media="(prefers-color-scheme: dark)" srcset="docs/assets/version-1.21.4-dark.svg"><img src="docs/assets/version-1.21.4-light.svg" alt="Download Weft for Minecraft 1.21.4. Beta, Java 21." width="50%"></picture></a><a href="https://github.com/WeftMC/weft/releases/tag/1.20.1-build.7"><picture><source media="(prefers-color-scheme: dark)" srcset="docs/assets/version-1.20.1-dark.svg"><img src="docs/assets/version-1.20.1-light.svg" alt="Download Weft for Minecraft 1.20.1. Beta, Java 17 or newer." width="50%"></picture></a>
<!-- /versions -->
</p>

<p align="center">
  Weft is a fork of Paper for Java Edition.<br>
  Your plugins run unchanged, and <a href="docs/benchmarks.md">in our bot tests</a> the average tick took about a third of the time.
</p>

<!-- sources: written by docs/assets/make.py, change them there -->
<p align="center">
  <sub><a href="https://github.com/WeftMC/weft/releases">All releases</a> · Source:&nbsp;<a href="https://github.com/WeftMC/weft/tree/ver/26.4.1">ver/26.4.1</a>, <a href="https://github.com/WeftMC/weft/tree/ver/26.3">ver/26.3</a>, <a href="https://github.com/WeftMC/weft/tree/ver/26.2">ver/26.2</a>, <a href="https://github.com/WeftMC/weft/tree/ver/1.21.11">ver/1.21.11</a>, <a href="https://github.com/WeftMC/weft/tree/ver/1.21.4">ver/1.21.4</a>, <a href="https://github.com/WeftMC/weft/tree/ver/1.20.1">ver/1.20.1</a></sub>
</p>
<!-- /sources -->

<p align="center">
  <b>These are betas,</b> tested with bots only, not yet with many real players. Back up your worlds first.
</p>

<p align="center">
  <a href="docs/benchmarks.md">Benchmarks</a> ·
  <a href="docs/compatibility.md">Compatibility</a> ·
  <a href="docs/options.md">Options</a> ·
  <a href="docs/status.md">Status</a>
</p>

<h3 align="center">400 players in a town</h3>

<p align="center">
  Ticks per second. 20 is full speed.
</p>

<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/assets/town-dark.svg">
    <img src="docs/assets/town-light.svg" alt="Ticks per second with 400 players in a town: Weft 20, Paper 6, Leaf 6.6, Folia 0.9." width="640">
  </picture>
</p>

<p align="center">
  <sub>Folia and Leaf as delivered. With their threads set by hand they may do better.</sub>
</p>

<div align="center">
<table>
<tr><th align="left">Average tick in ms</th><th align="right">Paper</th><th align="right">Weft</th></tr>
<tr><td>20 players spread out</td><td align="right">36.7</td><td align="right"><b>11.8</b></td></tr>
<tr><td>100 players in a town</td><td align="right">27.2</td><td align="right"><b>8.2</b></td></tr>
<tr><td>65 fighters in PvP with 18&nbsp;plugins</td><td align="right">23.8</td><td align="right"><b>9.3</b></td></tr>
<tr><th align="left">Other numbers</th><th align="right">Paper</th><th align="right">Weft</th></tr>
<tr><td>120 players spread out, ticks per second</td><td align="right">4</td><td align="right"><b>20</b></td></tr>
<tr><td>Most fighters in PvP at 20 ticks per second</td><td align="right">65</td><td align="right"><b>170</b></td></tr>
<tr><td>20 players spread out, processor cores in use</td><td align="right">1.0</td><td align="right"><b>0.5</b></td></tr>
</table>
</div>

<p align="center">
  <sub>Bots on a rented EPYC server, 4 vCPUs, Minecraft 1.21.4, two runs each, with beta 4 and older. One tick thread, except for the 120 players. Some things are slower: <a href="docs/benchmarks.md">numbers and method</a></sub>
</p>

### What is different

- **Plugins stay as they are.** Their code stays on the main thread. Weft has no plugin API of its own: build against Paper's.
- **Less repeated work.** Weft leaves out what Paper does again every tick for nothing.
- **Several tick threads** with 4 or more processors. `one-thread=true` in `config/weft.properties` turns them off.
- **Skript runs faster.** On 1.21.4 with Skript 2.10.0 to 2.16.2, on 1.20.1 with 2.9.1 to 2.12.2, on 1.21.11 with 2.10.0 to 2.17.2, on 26.2 with 2.15.0 to 2.17.2, on 26.3 with 2.17.1 and 2.17.2. On 26.4.1 Skript needs [a small change](https://github.com/WeftMC/weft/blob/ver/26.4.1/docs/compatibility.md#skript-on-2641) first, on Paper too. Other releases run unchanged.
- **Optimizations have switches** (`/weft flags`). `-Dweft.<name>=false` turns one off, `-Dweft.all=false` turns all of them off.
- **Checked against Paper.** [What differs](docs/compatibility.md)

<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/assets/sketch-dark.svg">
    <img src="docs/assets/sketch-light.svg" alt="The work of one tick, drawn as small pieces. On Paper one core does all of them in a row and is not done after 50 ms. About half of the pieces are repeated for nothing, and Weft leaves them out. Plugins stay on the first core, three more cores take a part of the rest, and the tick is done long before 50 ms." width="640">
  </picture>
</p>

<p align="center">
  <sub>A sketch, not a measurement. Limit for one tick: 50&nbsp;ms.</sub>
</p>

### Install

1. Stop your server.
2. Put the Weft jar in the place of the Paper jar, not into `plugins`.
3. Start as before. `/version` says Weft.

<details>
<summary>Build it from source</summary>

<br>

This is for 1.21.4, the version on `main`. You need Git and Java 21. The other versions say it on their own branch.

```sh
git clone https://github.com/WeftMC/weft.git
cd weft
./gradlew applyAllPatches
./gradlew createMojmapPaperclipJar   # the jar is in weft-server/build/libs/

./gradlew test                       # tests of Paper and Weft
./gradlew :weft-server:weftTest      # only those of Weft
```

</details>

<p align="center">
  <sub>
    Something does not work? <a href="https://github.com/WeftMC/weft/issues/new/choose">Open an issue</a>. Want to help? <a href="CONTRIBUTING.md">Contributing</a>.<br>
    <a href="LICENSE.md">GPL-3.0</a>, based on <a href="https://github.com/PaperMC/Paper">Paper</a>. Not related to <a href="https://github.com/Panda-GGuy/weft">Panda-GGuy/weft</a>, a mod for NeoForge with the same name.<br>
    Not related to the Weft voxel engine by <a href="https://www.youtube.com/@Vortex_So3">Vortex So3</a>.<br>
    Not an official Minecraft product. Not approved by or associated with Mojang or Microsoft.
  </sub>
</p>
