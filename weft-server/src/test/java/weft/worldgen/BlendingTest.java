package weft.worldgen;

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
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.blending.BlendingData;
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
        final double[] heights = new double[16];
        for (int i = 0; i < 16; ++i) {
            heights[i] = random.nextInt(3) == 0 ? Double.MAX_VALUE : random.nextInt(300) - 64;
        }
        final BlendingData data = BlendingData.unpack(new BlendingData.Packed(minSection, maxSection, Optional.of(heights)));
        for (int i = 0; i < 16; ++i) {
            if (random.nextInt(3) != 0) {
                final double[] densities = new double[(maxSection - minSection) * 2];
                for (int y = 0; y < densities.length; ++y) {
                    densities[y] = random.nextInt(4) == 0 ? random.nextInt(3) - 1 : random.nextDouble() * 2.0 - 1.0;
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
        final Constructor<Blender> constructor = Blender.class.getDeclaredConstructor(Long2ObjectOpenHashMap.class, Long2ObjectOpenHashMap.class);
        constructor.setAccessible(true);
        final Field own = Blender.class.getDeclaredField("weft$own");
        own.setAccessible(true);
        final Random random = new Random(11L + Long.getLong("weft.test.seed", 0L));
        final List<Holder<Biome>> biomes = List.of(Holder.direct(null), Holder.direct(null), Holder.direct(null));
        final Holder<Biome> base = Holder.direct(null);
        int changed = 0;
        int blended = 0;
        int heights = 0;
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
            final Blender fast = constructor.newInstance(all, near);
            final Blender paper = constructor.newInstance(all, near);
            own.set(paper, null);
            assertEquals(Blending.SWITCH.enabled(), own.get(fast) != null);
            final int blockX = chunkX << 4;
            final int blockZ = chunkZ << 4;
            for (int i = 0; i < 400; ++i) {
                final int x = blockX + (i < 256 ? i & 15 : random.nextInt(400) - 200);
                final int z = blockZ + (i < 256 ? i >> 4 : random.nextInt(400) - 200);
                assertEquals(paper.blendOffsetAndFactor(x, z), fast.blendOffsetAndFactor(x, z), "height at " + x + " " + z); // a record of two doubles, compared by their bits
                heights += paper.blendOffsetAndFactor(x, z).alpha() < 1.0 ? 1 : 0;
            }
            for (int i = 0; i < 6000; ++i) {
                final int x = blockX + (i % 7 == 0 ? random.nextInt(80) - 32 : random.nextInt(5) * 4);
                final int y = i % 5 == 0 ? random.nextInt(700) - 200 : random.nextInt(49) * 8 - 64;
                final int z = blockZ + (i % 7 == 0 ? random.nextInt(80) - 32 : random.nextInt(5) * 4);
                final double noise = random.nextDouble() - 0.5;
                final DensityFunction.FunctionContext at = new DensityFunction.SinglePointContext(x, y, z);
                final double right = paper.blendDensity(at, noise);
                assertEquals(Double.doubleToLongBits(right), Double.doubleToLongBits(fast.blendDensity(at, noise)), "density at " + x + " " + y + " " + z);
                blended += right != noise ? 1 : 0;
            }
            final BiomeResolver right = paper.getBiomeResolver((x, y, z, sampler) -> base);
            final BiomeResolver fastBiomes = fast.getBiomeResolver((x, y, z, sampler) -> base);
            for (int i = 0; i < 1500; ++i) {
                final int x = (chunkX << 2) + (i % 9 == 0 ? random.nextInt(60) - 28 : random.nextInt(4));
                final int y = random.nextInt(120) - 24;
                final int z = (chunkZ << 2) + (i % 9 == 0 ? random.nextInt(60) - 28 : random.nextInt(4));
                assertSame(right.getNoiseBiome(x, y, z, null), fastBiomes.getNoiseBiome(x, y, z, null), "biome at " + x + " " + y + " " + z);
                changed += right.getNoiseBiome(x, y, z, null) != base ? 1 : 0;
            }
        }
        assertTrue(blended > 20_000 && changed > 10_000 && heights > 5_000, blended + " " + changed + " " + heights);
    }
}
