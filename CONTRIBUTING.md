# Contributing

A good bug report helps as much as code. The most useful line in it is whether the problem is still there with `-Dweft.all=false`.

## Where things are

`main` is Weft for 1.21.4. Every other Minecraft version has its own branch, such as [`ver/1.20.1`](https://github.com/jayden0903/weft/tree/ver/1.20.1), and says there how it is built.

| Folder | What is in it |
|---|---|
| `weft-server/src/main/java/weft` | Weft's own code |
| `weft-server/minecraft-patches` | changes to Minecraft |
| `weft-server/paper-patches` | changes to Paper's server |
| `weft-api/paper-patches` | changes to Paper's API |

## Changing something

You need Git and Java 21.

```sh
./gradlew applyAllPatches
```

Minecraft is then in `weft-server/src/minecraft/java` and Paper's server in `paper-server`. Edit the files there. To write the edits back into the patches:

```sh
# Minecraft
./gradlew fixupMinecraftSourcePatches
./gradlew rebuildMinecraftFilePatches

# Paper's server
./gradlew fixupPaperServerFilePatches
./gradlew rebuildPaperServerFilePatches
```

Then run `./gradlew test` and send a pull request.

## What a change has to keep

- **It behaves as on Paper.** Plugins see the same events, in the same order, on the main thread.
- **It has a switch.** An optimization can be turned off with `-Dweft.<name>=false`, and then Paper's code runs. See `weft/Switch.java`.
- **It is tested against Paper's way**, in `weft-server/src/test`.
- **It is not copied from Minecraft.** Only patches are allowed here, no whole files of Mojang.
