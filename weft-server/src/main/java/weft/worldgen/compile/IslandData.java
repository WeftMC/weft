package weft.worldgen.compile;

import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.synth.SimplexNoise;

/** The islands of the end (EndIslandDensityFunction). The noise is read-only. */
public final class IslandData {
    private final SimplexNoise noise;
    /**
     * Paper's fix for the end beyond 370,000 blocks ({@code misc.fix-far-end-terrain-generation}). Without it the square of the distance does not fit into an
     * int there, and the height is no number.
     */
    final boolean far;

    public IslandData(final SimplexNoise noise, final boolean far) {
        this.noise = noise;
        this.far = far;
    }

    /** What the setting says now: a reload can change it. */
    public static boolean fixed() {
        return io.papermc.paper.configuration.GlobalConfiguration.get().misc.fixFarEndTerrainGeneration;
    }

    /** What the islands around one place are, without the noise: 0 for none. */
    private float island(final int x, final int z) {
        final long lx = x;
        final long lz = z;
        return lx * lx + lz * lz > 4096L && this.noise.getValue(lx, lz) < -0.9F ? (Mth.abs((float) lx) * 3439.0F + Mth.abs((float) lz) * 147.0F) % 13.0F + 9.0F : 0.0F;
    }

    double at(final int blockX, final int blockZ) {
        return this.at(blockX, blockZ, new Work());
    }

    /** Memory of one thread: the islands last asked for. */
    static final class Work {
        final long[] keys = new long[4096];
        final float[] sizes = new float[4096];
        final float[] distance = distances();

        Work() {
            java.util.Arrays.fill(this.keys, Long.MIN_VALUE);
        }

        private static float[] distances() {
            final float[] distance = new float[52 * 52];
            for (int x = 0; x < 52; ++x) {
                for (int z = 0; z < 52; ++z) {
                    final float dx = x - 25;
                    final float dz = z - 25;
                    distance[x * 52 + z] = Mth.sqrt(dx * dx + dz * dz);
                }
            }
            return distance;
        }
    }

    double at(final int blockX, final int blockZ, final Work work) {
        final int x = blockX / 8;
        final int z = blockZ / 8;
        final int chunkX = x / 2;
        final int chunkZ = z / 2;
        final int restX = x % 2;
        final int restZ = z % 2;
        float height = 100.0F - (this.far ? Mth.sqrt((long) x * (long) x + (long) z * (long) z) : Mth.sqrt(x * x + z * z)) * 8.0F;
        height = Mth.clamp(height, -100.0F, 80.0F);
        final long[] keys = work.keys;
        final float[] sizes = work.sizes;
        for (int i = -12; i <= 12; ++i) {
            for (int j = -12; j <= 12; ++j) {
                final int atX = chunkX + i;
                final int atZ = chunkZ + j;
                final long key = (long) atX << 32 | atZ & 0xFFFFFFFFL;
                final int slot = (atX & 63) << 6 | atZ & 63;
                final float size;
                if (keys[slot] == key) {
                    size = sizes[slot];
                } else {
                    size = this.island(atX, atZ);
                    keys[slot] = key;
                    sizes[slot] = size;
                }
                if (size != 0.0F) {
                    final float island = Mth.clamp(100.0F - work.distance[(restX - i * 2 + 25) * 52 + restZ - j * 2 + 25] * size, -100.0F, 80.0F);
                    height = Math.max(height, island);
                }
            }
        }
        return (height - 8.0) / 128.0;
    }
}
