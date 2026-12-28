package weft.worldgen;

import org.jspecify.annotations.Nullable;
import net.minecraft.core.Holder;
import net.minecraft.util.LinearCongruentialGenerator;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import weft.Switch;
import weft.Verify;
import weft.Weft;

/**
 * The biomes of the blocks of one chunk, as {@code BiomeManager.getBiome} gives them. For one chunk and one thread.
 *
 * <p>A block has the biome of one of the eight cells of 4x4x4 blocks around it, which one depends on a hash of their places. Where all eight have the same biome the hash does not matter;
 * elsewhere the hash of a cell is computed once.</p>
 */
public final class BlockBiomes {

    public static final Switch SWITCH = Switch.of("gen.surfacebiome", true);
    private static final int WIDTH = 6; // the cells that the blocks of a chunk can ask for along x and z: one before the chunk, one behind it
    private static final int LOWEST = -520; // cells; no world reaches further
    private static final int LAYERS = 1040;

    private final BiomeManager biomes;
    private final int minX;
    private final int minZ;
    private final @Nullable Layer[] layers = new Layer[LAYERS];

    /** The cells of one height. */
    private static final class Layer {
        @SuppressWarnings("unchecked")
        final @Nullable Holder<Biome>[] cells = new Holder[WIDTH * WIDTH];
        /** For the eight cells from here on, to the next layer: their one biome. */
        @SuppressWarnings("unchecked")
        final @Nullable Holder<Biome>[] same = new Holder[WIDTH * WIDTH];
        final boolean[] mixed = new boolean[WIDTH * WIDTH];
        /** Three numbers of 10 bits each, or 0 for not known yet. */
        final int[] hashes = new int[WIDTH * WIDTH];
    }

    private BlockBiomes(final BiomeManager biomes, final int chunkX, final int chunkZ) {
        this.biomes = biomes;
        this.minX = (chunkX << 2) - 1;
        this.minZ = (chunkZ << 2) - 1;
    }

    /**
     * What the biomes around the blocks are is asked at the source of the manager, in any order, each cell once or never. So the source must give stored biomes, not search for them: the
     * search of a climate remembers what it found last.
     */
    public static BlockBiomes of(final BiomeManager biomes, final int chunkX, final int chunkZ) {
        return new BlockBiomes(biomes, chunkX, chunkZ);
    }

    /** Positions in the world, x and z in the chunk. */
    public Holder<Biome> at(final int blockX, final int blockY, final int blockZ) {
        final int cellX = (blockX - 2 >> 2) - this.minX;
        final int cellY = (blockY - 2 >> 2) - LOWEST;
        final int cellZ = (blockZ - 2 >> 2) - this.minZ;
        if (cellX < 0 || cellZ < 0 || cellX + 1 >= WIDTH || cellZ + 1 >= WIDTH || cellY < 0 || cellY + 1 >= LAYERS || !SWITCH.on()) {
            return this.biomes.getBiome(blockX, blockY, blockZ);
        }
        final int at = cellZ * WIDTH + cellX;
        Holder<Biome> biome = this.same(cellY, at);
        if (biome == null) {
            biome = this.nearest(cellY, at, blockX - 2 & 3, blockY - 2 & 3, blockZ - 2 & 3);
        }
        if (Weft.VERIFY) {
            final Holder<Biome> right = this.biomes.getBiome(blockX, blockY, blockZ);
            Verify.check("gen.surfacebiome", right == biome, () -> "at " + blockX + " " + blockY + " " + blockZ + ": Paper " + right);
        }
        return biome;
    }

    /** A height not below lowest and not above blockY: from blockY down to it the biome of this column is the same. */
    public int sameDownTo(final int blockX, final int blockY, final int blockZ, final int lowest) {
        final int cellX = (blockX - 2 >> 2) - this.minX;
        final int cellZ = (blockZ - 2 >> 2) - this.minZ;
        int cellY = (blockY - 2 >> 2) - LOWEST;
        if (cellX < 0 || cellZ < 0 || cellX + 1 >= WIDTH || cellZ + 1 >= WIDTH || cellY < 0 || cellY + 1 >= LAYERS || !SWITCH.on()) {
            return blockY;
        }
        final int at = cellZ * WIDTH + cellX;
        final Holder<Biome> biome = this.same(cellY, at);
        if (biome == null) {
            return blockY;
        }
        int end = (cellY + LOWEST << 2) + 2; // the lowest block that these eight cells decide
        while (end > lowest && --cellY >= 0 && this.same(cellY, at) == biome) {
            end -= 4;
        }
        return Math.max(end, lowest);
    }

    private Layer layer(final int cellY) {
        Layer layer = this.layers[cellY];
        if (layer == null) {
            this.layers[cellY] = layer = new Layer();
        }
        return layer;
    }

    /** The one biome of the eight cells, or null. */
    private @Nullable Holder<Biome> same(final int cellY, final int at) {
        final Layer layer = this.layer(cellY);
        final Holder<Biome> same = layer.same[at];
        if (same != null || layer.mixed[at]) {
            return same;
        }
        final Holder<Biome> first = this.cell(cellY, at);
        for (int i = 1; i < 8; ++i) {
            if (this.cell(cellY + (i >> 2), at + (i >> 1 & 1) * WIDTH + (i & 1)) != first) {
                layer.mixed[at] = true;
                return null;
            }
        }
        layer.same[at] = first;
        return first;
    }

    private Holder<Biome> cell(final int cellY, final int at) {
        final Layer layer = this.layer(cellY);
        Holder<Biome> biome = layer.cells[at];
        if (biome == null) {
            layer.cells[at] = biome = this.biomes.getNoiseBiomeAtQuart(this.minX + at % WIDTH, cellY + LOWEST, this.minZ + at / WIDTH);
        }
        return biome;
    }

    /** {@code BiomeManager.getBiome} from the hashes of the cells. */
    private Holder<Biome> nearest(final int cellY, final int at, final int restX, final int restY, final int restZ) {
        final double x = restX / 4.0;
        final double y = restY / 4.0;
        final double z = restZ / 4.0;
        double least = Double.POSITIVE_INFINITY;
        int nearest = 0;
        for (int i = 0; i < 8; ++i) { // x first, then y, then z: of equal ones the first wins
            final int hash = this.hash(cellY + (i >> 1 & 1), at + (i & 1) * WIDTH + (i >> 2));
            final double dx = ((i & 4) == 0 ? x : x - 1.0) + FIDDLE[hash & 1023];
            final double dy = ((i & 2) == 0 ? y : y - 1.0) + FIDDLE[hash >> 10 & 1023];
            final double dz = ((i & 1) == 0 ? z : z - 1.0) + FIDDLE[hash >> 20 & 1023];
            final double distance = dz * dz + dy * dy + dx * dx;
            if (least > distance) {
                least = distance;
                nearest = i;
            }
        }
        return this.cell(cellY + (nearest >> 1 & 1), at + (nearest & 1) * WIDTH + (nearest >> 2));
    }

    /** {@code BiomeManager.getFiddle} for its 1024 values. */
    private static final double[] FIDDLE = new double[1024];

    static {
        for (int i = 0; i < 1024; ++i) {
            FIDDLE[i] = (double)(i - 512) * (0.9 / 1024.0);
        }
    }

    private int hash(final int cellY, final int at) {
        final Layer layer = this.layer(cellY);
        int hash = layer.hashes[at];
        if (hash == 0) {
            final long seed = this.biomes.weft$seed();
            final int x = this.minX + at % WIDTH;
            final int y = cellY + LOWEST;
            final int z = this.minZ + at / WIDTH;
            long value = seed;
            value = LinearCongruentialGenerator.next(value, x);
            value = LinearCongruentialGenerator.next(value, y);
            value = LinearCongruentialGenerator.next(value, z);
            value = LinearCongruentialGenerator.next(value, x);
            value = LinearCongruentialGenerator.next(value, y);
            value = LinearCongruentialGenerator.next(value, z);
            hash = 1 << 30 | (int)(value >> 24) & 1023;
            value = LinearCongruentialGenerator.next(value, seed);
            hash |= ((int)(value >> 24) & 1023) << 10;
            value = LinearCongruentialGenerator.next(value, seed);
            hash |= ((int)(value >> 24) & 1023) << 20;
            layer.hashes[at] = hash;
        }
        return hash;
    }
}
