package weft.worldgen;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.NoiseBiomeResolver;
import net.minecraft.world.level.chunk.CarvingMask;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.blending.BlendingData;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import weft.worldgen.climate.Blending;

/** {@link Blending} against the loops of the game over random old chunks. */
class BlendingTest {

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static BlendingData old(final Random random, final int minSection, final int maxSection, final List<Holder<Biome>> biomes) {
        final float[] heights = new float[16];
        for (int i = 0; i < 16; ++i) {
            heights[i] = random.nextInt(3) == 0 ? Float.MAX_VALUE : random.nextInt(300) - 64;
        }
        final BlendingData data = BlendingData.unpack(new BlendingData.Packed(minSection, maxSection, Optional.of(heights)));
        for (int i = 0; i < 16; ++i) {
            if (random.nextInt(3) != 0) {
                final float[] densities = new float[(maxSection - minSection) * 2];
                for (int y = 0; y < densities.length; ++y) {
                    densities[y] = random.nextInt(4) == 0 ? random.nextInt(3) - 1 : random.nextFloat() * 2.0F - 1.0F;
                }
                data.weft$densities()[i] = densities;
            }
            if (random.nextInt(3) != 0) {
                final List<Holder<Biome>> column = new ArrayList<>();
                for (int y = 0; y < (maxSection - minSection) * 4; ++y) {
                    column.add(biomes.get(random.nextInt(biomes.size())));
                }
                data.weft$biomes().set(i, column);
            }
        }
        return data;
    }

    @Test
    void theSameBlending() throws Exception {
        final Constructor<Blender> constructor = Blender.class.getDeclaredConstructor(Long2ObjectOpenHashMap.class, Long2ObjectOpenHashMap.class, CarvingMask.Filter.class);
        constructor.setAccessible(true);
        final Field own = Blender.class.getDeclaredField("weft$own");
        own.setAccessible(true);
        final Random random = new Random(11L + Long.getLong("weft.test.seed", 0L));
        final List<Holder<Biome>> biomes = List.of(Holder.direct(null), Holder.direct(null), Holder.direct(null));
        final Holder<Biome> base = Holder.direct(null);
        int changed = 0;
        int blended = 0;
        for (int n = 0; n < 60; ++n) {
            final int chunkX = random.nextInt(4) == 0 ? -1_874_990 : random.nextInt(2000) - 1000;
            final int chunkZ = random.nextInt(4) == 0 ? 1_874_990 : random.nextInt(2000) - 1000;
            final Long2ObjectOpenHashMap<BlendingData> all = new Long2ObjectOpenHashMap<>();
            final Long2ObjectOpenHashMap<BlendingData> near = new Long2ObjectOpenHashMap<>();
            final boolean equal = random.nextInt(4) != 0;
            for (int i = 1 + random.nextInt(random.nextBoolean() ? 4 : 60); i > 0; --i) {
                final int dx = random.nextInt(random.nextBoolean() ? 3 : 15) - (random.nextBoolean() ? 1 : 7);
                final int dz = random.nextInt(random.nextBoolean() ? 3 : 15) - (random.nextBoolean() ? 1 : 7);
                final BlendingData data = old(random, equal ? 0 : random.nextInt(3) - 4, equal ? 16 : 14 + random.nextInt(4), biomes);
                all.put(ChunkPos.pack(chunkX + dx, chunkZ + dz), data);
                near.remove(ChunkPos.pack(chunkX + dx, chunkZ + dz));
                if (Math.abs(dx) <= 1 && Math.abs(dz) <= 1) {
                    near.put(ChunkPos.pack(chunkX + dx, chunkZ + dz), data);
                }
            }
            final Blender fast = constructor.newInstance(all, near, null);
            final Blender paper = constructor.newInstance(all, near, null);
            own.set(paper, null);
            assertEquals(Blending.SWITCH.enabled(), own.get(fast) != null);
            final int blockX = chunkX << 4;
            final int blockZ = chunkZ << 4;
            final DensityVolume volume = new DensityVolume(16, 384, 16, blockX, -64, blockZ);
            assertArrayEquals(paper.blendOffsetAndFactor(volume).alphas(), fast.blendOffsetAndFactor(volume).alphas());
            assertArrayEquals(paper.blendOffsetAndFactor(volume).offsets(), fast.blendOffsetAndFactor(volume).offsets());
            for (int i = 0; i < 6000; ++i) {
                final int x = blockX + (i % 7 == 0 ? random.nextInt(80) - 32 : random.nextInt(5) * 4);
                final int y = i % 5 == 0 ? random.nextInt(700) - 200 : random.nextInt(49) * 8 - 64;
                final int z = blockZ + (i % 7 == 0 ? random.nextInt(80) - 32 : random.nextInt(5) * 4);
                final float noise = random.nextFloat() - 0.5F;
                final float right = paper.blendDensity(x, y, z, noise);
                assertEquals(Float.floatToIntBits(right), Float.floatToIntBits(fast.blendDensity(x, y, z, noise)), "density at " + x + " " + y + " " + z);
                blended += right != noise ? 1 : 0;
            }
            final NoiseBiomeResolver right = paper.getBiomeResolver((x, y, z) -> base);
            final NoiseBiomeResolver fastBiomes = fast.getBiomeResolver((x, y, z) -> base);
            for (int i = 0; i < 1500; ++i) {
                final int x = (chunkX << 2) + (i % 9 == 0 ? random.nextInt(60) - 28 : random.nextInt(4));
                final int y = random.nextInt(120) - 24;
                final int z = (chunkZ << 2) + (i % 9 == 0 ? random.nextInt(60) - 28 : random.nextInt(4));
                assertSame(right.getNoiseBiome(x, y, z), fastBiomes.getNoiseBiome(x, y, z), "biome at " + x + " " + y + " " + z);
                changed += right.getNoiseBiome(x, y, z) != base ? 1 : 0;
            }
        }
        assertTrue(blended > 20_000 && changed > 10_000, blended + " " + changed);
    }
}
