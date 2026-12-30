package weft.worldgen.climate;

import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.structure.placement.AbstractSpreadingStructurePlacement.FrequencyReductionMethod;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadType;
import org.jspecify.annotations.Nullable;
import weft.Switch;

/**
 * Where structures may start. Each chunk asks this for each set of structures, and Paper makes two random generators, with six objects, for each question. Here the numbers of the same
 * generator ({@code LegacyRandomSource} in {@code WorldgenRandom}) come from one long.
 */
public final class Spread {

    public static final Switch SWITCH = Switch.of("gen.random", true);

    private static final long MULTIPLIER = 25214903917L;
    private static final long MASK = (1L << 48) - 1L;

    private long state;

    private Spread(final long seed) {
        this.state = (seed ^ MULTIPLIER) & MASK;
    }

    /** {@code setLargeFeatureWithSalt} */
    private static Spread salted(final long seed, final int x, final int z, final int salt) {
        return new Spread(x * 341873128712L + z * 132897987541L + seed + salt);
    }

    /** {@code setLargeFeatureSeed} */
    private static Spread large(final long seed, final int chunkX, final int chunkZ) {
        final Spread random = new Spread(seed);
        final long scaleX = random.nextLong();
        final long scaleZ = random.nextLong();
        return new Spread(chunkX * scaleX ^ chunkZ * scaleZ ^ seed);
    }

    private int next(final int bits) {
        this.state = this.state * MULTIPLIER + 11L & MASK;
        return (int)(this.state >> 48 - bits);
    }

    private long nextLong() {
        final int upper = this.next(32);
        final int lower = this.next(32);
        return ((long)upper << 32) + lower;
    }

    private int nextInt(final int bound) {
        if (bound <= 0) {
            throw new IllegalArgumentException("Bound must be positive");
        }
        if ((bound & bound - 1) == 0) {
            return (int)((long)bound * this.next(31) >> 31);
        }
        while (true) {
            final int sample = this.next(31);
            final int rest = sample % bound;
            if (sample - rest + (bound - 1) >= 0) {
                return rest;
            }
        }
    }

    private float nextFloat() {
        return this.next(24) * 5.9604645E-8F;
    }

    private double nextDouble() {
        final int upper = this.next(26);
        final int lower = this.next(27);
        return (((long)upper << 27) + lower) * net.minecraft.world.level.levelgen.BitRandomSource.DOUBLE_MULTIPLIER;
    }

    /** {@code RandomSpreadStructurePlacement.getPotentialStructureChunk} */
    public static ChunkPos place(final long seed, final int chunkX, final int chunkZ, final int salt, final int spacing, final int separation, final RandomSpreadType type) {
        final int x = Math.floorDiv(chunkX, spacing);
        final int z = Math.floorDiv(chunkZ, spacing);
        final Spread random = salted(seed, x, z, salt);
        final int limit = spacing - separation;
        final int inX;
        final int inZ;
        switch (type) {
            case LINEAR -> {
                inX = random.nextInt(limit);
                inZ = random.nextInt(limit);
            }
            case TRIANGULAR -> {
                inX = (random.nextInt(limit) + random.nextInt(limit)) / 2;
                inZ = (random.nextInt(limit) + random.nextInt(limit)) / 2;
            }
            default -> throw new IllegalArgumentException(type.toString());
        }
        return new ChunkPos(x * spacing + inX, z * spacing + inZ);
    }

    /** {@code FrequencyReductionMethod.shouldGenerate}, with the seeds that Paper lets the owner of a server set. */
    public static boolean starts(
        final FrequencyReductionMethod method, final long seed, final int salt, final int chunkX, final int chunkZ, final float chance, final @Nullable Integer saltOverride
    ) {
        return switch (method) {
            case DEFAULT -> salted(seed, salt, chunkX, chunkZ).nextFloat() < chance; // Paper's order
            case LEGACY_TYPE_1 -> {
                final Spread random = new Spread(chunkX >> 4 ^ chunkZ >> 4 << 4 ^ seed);
                random.next(32);
                yield random.nextInt((int)(1.0F / chance)) == 0;
            }
            case LEGACY_TYPE_2 -> salted(seed, chunkX, chunkZ, saltOverride != null ? saltOverride : 10387320).nextFloat() < chance;
            case LEGACY_TYPE_3 -> (saltOverride == null ? large(seed, chunkX, chunkZ) : salted(seed, chunkX, chunkZ, saltOverride)).nextDouble() < chance;
        };
    }
}
