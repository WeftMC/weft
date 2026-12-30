package weft.worldgen.climate;

import java.util.concurrent.atomic.AtomicReferenceArray;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensitySampler;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.synth.SimplexNoise;
import weft.Switch;
import weft.Verify;
import weft.Weft;

/**
 * The islands of the End: {@code EndIslandFunction.Sampler} asks a noise at 25x25 chunks around each place whether there is an island. Few chunks have one, and the answer never changes. So
 * the islands are listed once per square of 32x32 chunks, and a place looks at the lists of the one to four squares around it. Used by all threads at the same time.
 *
 * @param paper the function itself, for the checks
 */
public record EndIslands(SimplexNoise noise, AtomicReferenceArray<Square> squares, DensitySampler paper) implements DensitySampler {

    public static final Switch SWITCH = Switch.of("gen.endislands", true);
    private static final int KEPT = 1024; // squares; one that needs the place of another is listed anew when it is asked for again

    /** @param islands x, z and size of each island */
    record Square(int x, int z, int[] islands) {
    }

    public static DensitySampler of(final SimplexNoise noise, final DensitySampler paper) {
        return SWITCH.enabled() ? new EndIslands(noise, new AtomicReferenceArray<>(KEPT), paper) : paper;
    }

    private Square square(final int x, final int z) {
        final int slot = (x & 31) << 5 | z & 31;
        Square square = this.squares.getAcquire(slot);
        if (square == null || square.x != x || square.z != z) {
            square = new Square(x, z, this.list(x, z));
            this.squares.setRelease(slot, square);
        }
        return square;
    }

    private int[] list(final int x, final int z) {
        final int[] islands = new int[3 * 1024];
        int count = 0;
        for (long chunkX = (long)x << 5, endX = chunkX + 32L; chunkX < endX; ++chunkX) {
            for (long chunkZ = (long)z << 5, endZ = chunkZ + 32L; chunkZ < endZ; ++chunkZ) {
                if (chunkX * chunkX + chunkZ * chunkZ > 4096L && this.noise.get(chunkX, chunkZ) < -0.9F) {
                    islands[count++] = (int)chunkX;
                    islands[count++] = (int)chunkZ;
                    islands[count++] = (int)((Mth.abs((float)chunkX) * 3439.0F + Mth.abs((float)chunkZ) * 147.0F) % 13.0F + 9.0F); // a whole number
                }
            }
        }
        return java.util.Arrays.copyOf(islands, count);
    }

    /** {@code EndIslandFunction.getHeightValue} */
    private float height(final int sectionX, final int sectionZ) {
        final int chunkX = sectionX / 2;
        final int chunkZ = sectionZ / 2;
        final int restX = sectionX % 2;
        final int restZ = sectionZ % 2;
        float height = -100.0F;
        for (int x = chunkX - 12 >> 5; x <= chunkX + 12 >> 5; ++x) {
            for (int z = chunkZ - 12 >> 5; z <= chunkZ + 12 >> 5; ++z) {
                final int[] islands = this.square(x, z).islands;
                for (int i = 0; i < islands.length; i += 3) {
                    final int awayX = islands[i] - chunkX;
                    final int awayZ = islands[i + 1] - chunkZ;
                    if (awayX >= -12 && awayX <= 12 && awayZ >= -12 && awayZ <= 12) {
                        final float dx = restX - awayX * 2;
                        final float dz = restZ - awayZ * 2;
                        height = Math.max(height, Math.clamp(100.0F - Mth.sqrt(dx * dx + dz * dz) * islands[i + 2], -100.0F, 80.0F));
                    }
                }
            }
        }
        return height;
    }

    @Override
    public float sampleValue(final SamplerContext context, final int blockX, final int blockY, final int blockZ) {
        final float value = (this.height(blockX / 8, blockZ / 8) - 8.0F) / 128.0F;
        if (Weft.VERIFY) {
            final float right = this.paper.sampleValue(context, blockX, blockY, blockZ);
            Verify.check("gen.endislands", value == right, () -> "at " + blockX + " " + blockZ + ": " + value + ", Paper " + right);
        }
        return value;
    }

    @Override
    public void sampleVolume(final SamplerContext context, final DensityBuffer out, final DensityVolume volume) {
        for (int z = 0; z < volume.sizeZ(); ++z) {
            for (int x = 0; x < volume.sizeX(); ++x) {
                out.setRange(volume.indexUnchecked(x, 0, z), volume.sizeY(), this.sampleValue(context, volume.blockX(x), 0, volume.blockZ(z)));
            }
        }
    }
}
