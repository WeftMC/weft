package weft.worldgen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.levelgen.Beardifier;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.TerrainAdjustment;
import net.minecraft.world.level.levelgen.structure.pools.JigsawJunction;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** {@link Beards} against the sum that Paper computes for each block. */
class BeardsTest {

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static Beardifier beard(final Random random, final int x, final int z) {
        final List<Beardifier.Rigid> pieces = new ArrayList<>();
        final List<JigsawJunction> junctions = new ArrayList<>();
        BoundingBox all = null;
        final TerrainAdjustment one = random.nextBoolean() ? TerrainAdjustment.values()[random.nextInt(5)] : null;
        for (int i = random.nextInt(random.nextInt(4) == 0 ? 50 : 6); i >= 0; --i) {
            final int minX = x + random.nextInt(56) - 28;
            final int minY = random.nextInt(110) - 70;
            final int minZ = z + random.nextInt(56) - 28;
            final BoundingBox box = new BoundingBox(minX, minY, minZ, minX + random.nextInt(20), minY + random.nextInt(random.nextInt(5) == 0 ? 60 : 8), minZ + random.nextInt(20));
            final int ground = random.nextInt(4) == 0 ? random.nextInt(80) - 40 : random.nextInt(3); // also grounds outside of the box around all pieces
            pieces.add(new Beardifier.Rigid(box, one != null ? one : TerrainAdjustment.values()[random.nextInt(5)], ground));
            all = all == null ? box : BoundingBox.encapsulating(all, box);
        }
        for (int i = random.nextInt(8); i > 0; --i) {
            final BlockPos at = new BlockPos(x + random.nextInt(38) - 11, random.nextInt(90) - 60, z + random.nextInt(38) - 11);
            junctions.add(new JigsawJunction(at.getX(), at.getY(), at.getZ(), 0, StructureTemplatePool.Projection.RIGID));
            all = BoundingBox.encapsulating(all, new BoundingBox(at));
        }
        return new Beardifier(pieces, junctions, random.nextInt(5) == 0 ? all : all.inflatedBy(24));
    }

    @Test
    void theSameSumAndTrueLimits() {
        final Random random = new Random(3L + Long.getLong("weft.test.seed", 0L));
        int reached = 0;
        int boxes = 0;
        for (int n = 0; n < 150; ++n) {
            final int x0 = (random.nextInt(4000) - 2000) * 16;
            final int z0 = (random.nextInt(4000) - 2000) * 16;
            final Beardifier beard = beard(random, x0, z0);
            final Beards beards = Beards.of(beard);
            final int minY = -80;
            final int height = 160;
            final float[] right = new float[256 * height];
            for (int i = 0; i < right.length; ++i) {
                right[i] = beard.sampleValue(SamplerContext.EMPTY_UNCACHED, x0 + (i / height >> 4), minY + i % height, z0 + (i / height & 15));
            }
            final DensityBuffer volume = DensityBuffer.createUnpooled(right.length);
            beard.sampleVolume(SamplerContext.EMPTY_UNCACHED, volume, new DensityVolume(16, height, 16, x0, minY, z0));
            for (int i = 0; i < right.length; ++i) {
                assertEquals(right[i], volume.values[i]);
            }
            if (beards == null) {
                for (final float value : right) {
                    assertEquals(0.0F, value);
                }
                continue;
            }
            for (int column = 0; column < 256; ++column) {
                final int at = random.nextInt(256);
                final int from = random.nextInt(height);
                final int count = 1 + random.nextInt(height - from);
                final float before = random.nextFloat() - 0.5F;
                final float[] out = new float[count];
                java.util.Arrays.fill(out, before);
                beards.add(out, 0, x0 + (at >> 4), z0 + (at & 15), minY + from, count);
                for (int i = 0; i < count; ++i) {
                    assertEquals(before + right[at * height + from + i], out[i]);
                }
                assertEquals(right[at * height + from], beards.at(x0 + (at >> 4), minY + from, z0 + (at & 15)));
            }
            for (int t = 0; t < 600; ++t) {
                final int sizeX = t % 3 == 0 ? 1 + random.nextInt(16) : 4;
                final int sizeZ = t % 3 == 0 ? 1 + random.nextInt(16) : 4;
                final int sizeY = t % 3 == 0 ? 1 + random.nextInt(40) : t % 3 == 1 ? 8 : 4;
                final int x = t % 3 == 0 ? random.nextInt(17 - sizeX) : random.nextInt(4) * 4;
                final int z = t % 3 == 0 ? random.nextInt(17 - sizeZ) : random.nextInt(4) * 4;
                final int y = random.nextInt(height - sizeY + 1);
                float low = Float.MAX_VALUE;
                float high = -Float.MAX_VALUE;
                boolean some = false;
                for (int zz = z; zz < z + sizeZ; ++zz) {
                    for (int xx = x; xx < x + sizeX; ++xx) {
                        for (int yy = y; yy < y + sizeY; ++yy) {
                            final float value = right[(xx << 4 | zz) * height + yy];
                            some |= value != 0.0F;
                            low = Math.min(low, value);
                            high = Math.max(high, value);
                        }
                    }
                }
                final boolean reaches = beards.reaches(x0 + x, minY + y, z0 + z, x0 + x + sizeX - 1, minY + y + sizeY - 1, z0 + z + sizeZ - 1);
                assertTrue(reaches || !some);
                final boolean limits = beards.limits(x0 + x, minY + y, z0 + z, x0 + x + sizeX - 1, minY + y + sizeY - 1, z0 + z + sizeZ - 1);
                assertTrue(limits == reaches || reaches && !Beards.SWITCH.enabled());
                assertTrue(beards.low() <= low && high <= beards.high(), beards.low() + " <= " + low + ", " + high + " <= " + beards.high());
                ++boxes;
                reached += reaches ? 1 : 0;
            }
        }
        assertTrue(reached > boxes / 10 && reached < boxes);
    }
}
