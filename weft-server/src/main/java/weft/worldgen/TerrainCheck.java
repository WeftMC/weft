package weft.worldgen;

import it.unimi.dsi.fastutil.shorts.ShortList;
import java.util.Arrays;
import java.util.Objects;
import java.util.Set;
import org.bukkit.craftbukkit.generator.CustomChunkGenerator;
import org.jspecify.annotations.Nullable;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.ticks.ProtoChunkTicks;
import weft.Verify;
import weft.Weft;

/** With -Dweft.verify=true: the terrain of each new chunk once more, all of it Paper's way, and everything compared. */
public final class TerrainCheck {

    private TerrainCheck() {
    }

    /** {@link Terrain#of} says no to it. */
    static final class Twin extends ProtoChunk {
        Twin(final ProtoChunk chunk, final ServerLevel level, final LevelChunkSection[] sections) {
            super(chunk.getPos(), UpgradeData.EMPTY, sections, new ProtoChunkTicks<>(), new ProtoChunkTicks<>(), level, level.palettedContainerFactory(), null);
            this.setPersistedStatus(chunk.getPersistedStatus());
        }
    }

    public static ChunkAccess check(final NoiseBasedChunkGenerator generator, final ChunkAccess chunk, final Blender blender, final RandomState random, final StructureManager structures,
        final BiomeManager biomes, final @Nullable WorldGenRegion region, final Set<Holder<Biome>> possibleBiomes, final @Nullable CustomChunkGenerator plugin) {
        if (!Weft.VERIFY || plugin != null || chunk instanceof Twin || !(chunk instanceof final ProtoChunk proto) || proto.isUpgrading() || !(structures.level.getMinecraftWorld() instanceof final ServerLevel level)) {
            return chunk;
        }
        final Steps steps = Steps.of(random);
        if (steps == null || steps.noise() == null && steps.ground() == null && !Terrain.REWRITE) {
            return chunk;
        }
        final LevelChunkSection[] sections = new LevelChunkSection[chunk.getSectionsCount()];
        for (int i = 0; i < sections.length; ++i) {
            sections[i] = new LevelChunkSection(level.palettedContainerFactory().createForBlockStates(level, chunk.getPos(), chunk.getSectionYFromSectionIndex(i)),
                ((PalettedContainer<Holder<Biome>>)chunk.getSection(i).getBiomes()).copy());
        }
        final Twin twin = new Twin(proto, level, sections);
        generator.buildTerrain(twin, blender, random, structures, biomes, region, possibleBiomes).join();
        final String where = "chunk " + chunk.getPos().x() + " " + chunk.getPos().z() + ": ";
        String blocks = null;
        String counts = null;
        for (int i = 0; i < sections.length; ++i) {
            final var ours = chunk.getSection(i).getStates();
            final var paper = sections[i].getStates();
            for (int j = 0; j < 4096 && blocks == null; ++j) {
                final BlockState state = ours.get(j);
                final BlockState right = paper.get(j);
                if (state != right) {
                    blocks = where + (chunk.getPos().getMinBlockX() + (j & 15)) + " " + (chunk.getMinY() + (i << 4 | j >> 8)) + " " + (chunk.getPos().getMinBlockZ() + (j >> 4 & 15)) + " is " + state + ", Paper " + right;
                }
            }
            if (counts == null && !chunk.getSection(i).weft$sameCounts(sections[i])) {
                counts = where + "section " + i;
            }
        }
        say("gen.blocks", blocks);
        if (blender.weft$changes() == Blender.Changes.HEIGHTS) {
            say("gen.blendnoise", blocks); // the same, only to see that there were some
        }
        say("gen.counts", counts);
        String heights = null;
        for (final Heightmap.Types type : new Heightmap.Types[]{Heightmap.Types.OCEAN_FLOOR_WG, Heightmap.Types.WORLD_SURFACE_WG}) {
            if (!Arrays.equals(chunk.getOrCreateHeightmapUnprimed(type).getRawData(), twin.getOrCreateHeightmapUnprimed(type).getRawData())) {
                heights = where + type;
            }
            for (int i = 0; i < 256; ++i) {
                if (chunk.getHeight(type, i & 15, i >> 4) != twin.getHeight(type, i & 15, i >> 4)) {
                    heights = where + type + " at " + (i & 15) + " " + (i >> 4);
                }
            }
        }
        say("gen.heights", heights);
        String marks = null;
        for (int i = 0; i < sections.length; ++i) {
            if (!Objects.equals(list(chunk.getPostProcessing()[i]), list(twin.getPostProcessing()[i]))) {
                marks = where + "section " + i;
            }
        }
        say("gen.marks", marks);
        return chunk;
    }

    private static @Nullable ShortList list(final @Nullable ShortList marks) {
        return marks == null || marks.isEmpty() ? null : marks;
    }

    private static void say(final String what, final @Nullable String different) {
        Verify.check(what, different == null, () -> different);
    }
}
