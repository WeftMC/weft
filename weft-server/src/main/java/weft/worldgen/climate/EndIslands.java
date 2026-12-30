package weft.worldgen.climate;

import ca.spottedleaf.moonrise.common.PlatformHooks;
import java.util.concurrent.atomic.AtomicReferenceArray;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.synth.SimplexNoise;
import org.jspecify.annotations.Nullable;
import weft.Switch;

/**
 * The islands of the End: {@code EndIslandDensityFunction} asks at 25x25 chunks around each place whether there is an island, by a noise or by Paper's memory of it. Few chunks have one, and
 * the answer never changes. So the islands are listed once per square of 32x32 chunks, and a place looks at the lists of the one to four squares around it. Used by all threads at the same time.
 */
public final class EndIslands {

    public static final Switch SWITCH = Switch.of("gen.endislands", true);
    private static final int KEPT = 1024; // squares; one that needs the place of another is listed anew when it is asked for again

    /** @param islands x, z and size of each island */
    private record Square(int x, int z, int[] islands) {
    }

    private final SimplexNoise noise;
    private volatile @Nullable AtomicReferenceArray<Square> squares;

    public EndIslands(final SimplexNoise noise) {
        this.noise = noise;
    }

    private Square square(final int x, final int z) {
        AtomicReferenceArray<Square> squares = this.squares;
        if (squares == null) { // two threads can both make one, then what is in the other one is lost
            this.squares = squares = new AtomicReferenceArray<>(KEPT);
        }
        final int slot = (x & 31) << 5 | z & 31;
        Square square = squares.getAcquire(slot);
        if (square == null || square.x != x || square.z != z) {
            square = new Square(x, z, this.list(x, z));
            squares.setRelease(slot, square);
        }
        return square;
    }

    private int[] list(final int x, final int z) {
        final int[] islands = new int[3 * 1024];
        int count = 0;
        for (long chunkX = (long)x << 5, endX = chunkX + 32L; chunkX < endX; ++chunkX) {
            for (long chunkZ = (long)z << 5, endZ = chunkZ + 32L; chunkZ < endZ; ++chunkZ) {
                if (chunkX * chunkX + chunkZ * chunkZ > 4096L && this.noise.getValue(chunkX, chunkZ) < -0.9F) {
                    islands[count++] = (int)chunkX;
                    islands[count++] = (int)chunkZ;
                    islands[count++] = (int)((Mth.abs((float)chunkX) * 3439.0F + Mth.abs((float)chunkZ) * 147.0F) % 13.0F + 9.0F); // a whole number
                }
            }
        }
        return java.util.Arrays.copyOf(islands, count);
    }

    /** {@code EndIslandDensityFunction.getHeightValue}. The setting is asked each time, as there: a reload can change it. */
    public float height(final int sectionX, final int sectionZ) {
        final int chunkX = sectionX / 2;
        final int chunkZ = sectionZ / 2;
        final int restX = sectionX % 2;
        final int restZ = sectionZ % 2;
        float height = 100.0F - (PlatformHooks.get().configFixMC159283() ? Mth.sqrt((long)sectionX * (long)sectionX + (long)sectionZ * (long)sectionZ) : Mth.sqrt(sectionX * sectionX + sectionZ * sectionZ)) * 8.0F;
        height = Mth.clamp(height, -100.0F, 80.0F);
        for (int x = chunkX - 12 >> 5; x <= chunkX + 12 >> 5; ++x) {
            for (int z = chunkZ - 12 >> 5; z <= chunkZ + 12 >> 5; ++z) {
                final int[] islands = this.square(x, z).islands;
                for (int i = 0; i < islands.length; i += 3) {
                    final int awayX = islands[i] - chunkX;
                    final int awayZ = islands[i + 1] - chunkZ;
                    if (awayX >= -12 && awayX <= 12 && awayZ >= -12 && awayZ <= 12) {
                        final float dx = restX - awayX * 2;
                        final float dz = restZ - awayZ * 2;
                        height = Math.max(height, Mth.clamp(100.0F - Mth.sqrt(dx * dx + dz * dz) * islands[i + 2], -100.0F, 80.0F));
                    }
                }
            }
        }
        return height;
    }
}
