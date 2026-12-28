<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/assets/logo-dark.svg">
    <img src="docs/assets/logo-light.svg" alt="Weft" height="100">
  </picture>
</p>

<p align="center">
  <b>Your Paper plugins, the tick on several processors.</b><br>
  A Minecraft server forked from Paper 26.3
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Minecraft-26.3-e5481f?style=flat-square" alt="Minecraft 26.3">
  <img src="https://img.shields.io/badge/Java-25-59636e?style=flat-square" alt="Java 25">
  <a href="LICENSE.md"><img src="https://img.shields.io/badge/license-GPL--3.0-59636e?style=flat-square" alt="GPL-3.0"></a>
  <img src="https://img.shields.io/badge/status-test_version-59636e?style=flat-square" alt="Test version">
</p>

<p align="center">
  <a href="#getting-started">Getting started</a> ·
  <a href="docs/compatibility.md">Compatibility</a> ·
  <a href="docs/options.md">Options</a> ·
  <a href="docs/status.md">Status</a>
</p>

<br>

This branch is Weft for **Minecraft 26.3**, made from Paper 26.3 build 278. It is the first **test version**.

> [!WARNING]
> **For test servers only.** This version has been tested with bots only, never with real players. Back up your worlds before you try it: a world that Minecraft 26.3 has opened cannot go back to an older version, on Weft as on Paper.

## What it is

- **Your plugins stay as they are.** Drop in ordinary Paper plugins. As on Paper, plugin code runs on the main thread only.
- **The main tick on several threads.** Always on with 4 or more processors, from the start of the server to its end. One line in a file turns it off. [Details](docs/options.md#several-threads)
- **Less work on every thread.** Weft leaves out work that Paper repeats every tick for nothing.
- **Checked against Paper.** The same scenes and the same new land came out the same as on Paper 26.3, with the switches named there. [What was checked, and what not](docs/compatibility.md)
- **Optimizations can be switched off.** Most have a switch of their own. Turn a suspicious one off with `-Dweft.<name>=false`, or all of them with `-Dweft.all=false`.

**How fast is it?** Nobody has measured that with 26.3 yet. The numbers for Minecraft 1.21.4 are on [its branch](https://github.com/jayden0903/weft/tree/ver/1.21.4), and they do not carry over.

**What is not there yet:** the faster ways for Skript. Skript 2.17.1 and 2.17.2, the releases for 26.3, run unchanged, as on Paper. [Status](docs/status.md)

## Getting started

1. Get **Java 25**, the same as for Paper 26.3.
2. Copy your server, or at least back up your worlds.
3. Download the jar from the [releases](https://github.com/jayden0903/weft/releases) and put it in the place of your Paper jar, not into `plugins`. Plugins, worlds and settings stay as they are.
4. Start it as you start Paper:

```sh
java -Xms4G -Xmx4G -jar weft-26.3-test.1.jar nogui
```

`/version` then says Weft. At the first start it downloads the original Minecraft server from Mojang, as Paper does.

**To build it yourself**, you need Git and Java 25:

```sh
git clone --branch ver/26.3 https://github.com/jayden0903/weft.git
cd weft
./gradlew applyAllPatches
./gradlew createPaperclipJar
```

The jar is in `weft-server/build/libs/`.

<details>
<summary>Running the tests</summary>

<br>

```sh
./gradlew test                    # Paper's tests and Weft's tests
./gradlew :weft-server:weftTest   # only Weft's tests
```

</details>

## Documentation

| Page | What it covers |
|---|---|
| [Compatibility](docs/compatibility.md) | What is the same as on Paper and what is not, plugins, what was checked, known problems |
| [Options](docs/options.md) | Several threads, turning optimizations off, checks |
| [Status](docs/status.md) | What is in the test version, and what is missing |

Found a bug or a plugin that does not work? Please open an [issue](https://github.com/jayden0903/weft/issues) and say that you use 26.3.

## License

Weft is based on [Paper](https://github.com/PaperMC/Paper) and inherits its GPL-3.0 license. See [LICENSE.md](LICENSE.md).

This project is not related to [Panda-GGuy/weft](https://github.com/Panda-GGuy/weft), a mod for NeoForge with the same name.
