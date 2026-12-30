package weft.worldgen;

import java.util.Arrays;
import org.jspecify.annotations.Nullable;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.util.LinearCongruentialGenerator;
import net.minecraft.util.Mth;
import net.minecraft.util.StaticCache2D;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.biome.CachedChunkBiomeResolver;
import net.minecraft.world.level.biome.NoiseBiomeChunk;
import net.minecraft.world.level.biome.NoiseBiomeResolver;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.PalettedContainerRO;
import weft.Switch;
import weft.Verify;
import weft.Weft;

/**
 * The biomes of the blocks of one chunk from those of the cells of 4x4x4 blocks: what {@code CachedChunkBiomeResolver} gives. For one chunk and one thread.
 *
 * <p>A block has the biome of one of the eight cells around it, which one depends on a hash of their places. Where all eight have the same biome the hash does not matter; elsewhere the hash
 * of a cell is computed once. Most sections have one biome in all cells that they can ask for, then not even the cells are looked at.</p>
 */
public final class BlockBiomes implements BiomeResolver {

    public static final Switch SWITCH = Switch.of("gen.surfacebiome", true);
    private static final int WIDTH = 6; // the cells that the blocks of a chunk can ask for along x and z: one before the chunk, one behind it
    private static final int LAYER = WIDTH * WIDTH;

    /** The cells of 3x3 chunks. */
    public record Around(StaticCache2D<NoiseBiomeResolver> chunks) implements NoiseBiomeResolver {
        @Override
        public Holder<Biome> getNoiseBiome(final int quartX, final int quartY, final int quartZ) {
            return this.chunks.get(QuartPos.toSection(quartX), QuartPos.toSection(quartZ)).getNoiseBiome(quartX, quartY, quartZ);
        }
    }

    private final NoiseBiomeResolver biomes;
    private final long seed;
    private final int chunkX;
    private final int chunkZ;
    private final int minX;
    private final int minY; // cells, one below the chunk
    private final int minZ;
    private final int layers;
    /** Index (y * 6 + z) * 6 + x. */
    private final @Nullable Holder<Biome>[] cells;
    /** Per cell three numbers, x, y, z, and per cell whether they are there. */
    private final double[] fiddles;
    private final boolean[] known;
    /** Per section the only biome of all cells of 3x3 chunks, or null. */
    private final @Nullable Holder<Biome>[] only;
    private final short[] ids = new short[4096]; // y, then z, then x
    private final @Nullable CachedChunkBiomeResolver paper;

    @SuppressWarnings("unchecked")
    private BlockBiomes(final ChunkAccess chunk, final NoiseBiomeResolver biomes, final long seed) {
        this.biomes = biomes;
        this.seed = seed;
        this.chunkX = chunk.getPos().x();
        this.chunkZ = chunk.getPos().z();
        this.minX = (this.chunkX << 2) - 1;
        this.minY = (chunk.getMinSectionY() << 2) - 1;
        this.minZ = (this.chunkZ << 2) - 1;
        this.layers = chunk.getSectionsCount() * 4 + 2;
        this.cells = new Holder[this.layers * LAYER];
        this.fiddles = new double[this.cells.length * 3];
        this.known = new boolean[this.cells.length];
        this.only = new Holder[chunk.getSectionsCount()];
        if (biomes instanceof final Around around) {
            for (int i = 0; i < this.only.length; ++i) {
                this.only[i] = this.only(around, chunk.getMinSectionY() + i);
            }
        }
        this.paper = Weft.VERIFY ? new CachedChunkBiomeResolver(chunk, biomes, seed) : null;
    }

    /** @param biomes stored biomes: asked in any order, each cell once or never */
    public static BiomeResolver of(final ChunkAccess chunk, final NoiseBiomeResolver biomes, final long seed) {
        return SWITCH.on() ? new BlockBiomes(chunk, biomes, seed) : new CachedChunkBiomeResolver(chunk, biomes, seed);
    }

    private @Nullable Holder<Biome> only(final Around around, final int sectionY) {
        Holder<Biome> only = null;
        for (int x = -1; x <= 1; ++x) {
            for (int z = -1; z <= 1; ++z) {
                if (!(around.chunks.get(this.chunkX + x, this.chunkZ + z) instanceof final NoiseBiomeChunk chunk)
                    || !(chunk.getSection(sectionY) instanceof final PalettedContainer<Holder<Biome>> section) || section.data.palette().getSize() != 1) {
                    return null;
                }
                final Holder<Biome> here = section.data.palette().valueFor(0);
                if (only != null && here != only) {
                    return null;
                }
                only = here;
            }
        }
        return only;
    }

    private Holder<Biome> cell(final int at) {
        Holder<Biome> biome = this.cells[at];
        if (biome == null) {
            this.cells[at] = biome = this.biomes.getNoiseBiome(this.minX + at % WIDTH, this.minY + at / LAYER, this.minZ + at / WIDTH % WIDTH);
        }
        return biome;
    }

    @Override
    public PalettedContainer<Holder<Biome>> fillSection(final PalettedContainerRO<Holder<Biome>> biomes, final int minX, final int minY, final int minZ) {
        final PalettedContainer<Holder<Biome>> filled = this.fill(biomes, (minY >> 2) - this.minY - 1);
        if (this.paper != null) {
            final PalettedContainer<Holder<Biome>> right = this.paper.fillSection(biomes, minX, minY, minZ);
            String different = right.data.storage().getBits() != filled.data.storage().getBits() || right.data.palette().getSize() != filled.data.palette().getSize() ? "the palettes" : null;
            for (int i = 0; i < 4096; ++i) {
                if (right.get(i & 15, i >> 8, i >> 4 & 15) != filled.get(i & 15, i >> 8, i >> 4 & 15) || different == null && right.data.storage().get(i) != filled.data.storage().get(i)) {
                    different = (minX + (i & 15)) + " " + (minY + (i >> 8)) + " " + (minZ + (i >> 4 & 15));
                }
            }
            final String at = different;
            Verify.check("gen.surfacebiome", at == null, () -> "section " + minX + " " + minY + " " + minZ + ": " + at);
        }
        return filled;
    }

    /** @param low the layer of cells below the section */
    private PalettedContainer<Holder<Biome>> fill(final PalettedContainerRO<Holder<Biome>> old, final int low) {
        final int section = low >> 2;
        final Holder<Biome> only = this.only[section];
        if (only != null && this.only[Math.max(section - 1, 0)] == only && this.only[Math.min(section + 1, this.only.length - 1)] == only) {
            return old.recreate(only, 0);
        }
        // how many there are decides the size of the palette
        Holder<Biome>[] present = new Holder[4];
        int count = 0;
        Holder<Biome> last = null;
        next:
        for (int at = low * LAYER, end = at + 6 * LAYER; at < end; ++at) {
            final Holder<Biome> biome = this.cell(at);
            if (biome == last) {
                continue;
            }
            last = biome;
            for (int i = 0; i < count; ++i) {
                if (present[i] == biome) {
                    continue next;
                }
            }
            if (count == present.length) {
                present = Arrays.copyOf(present, count * 2);
            }
            present[count++] = biome;
        }
        final PalettedContainer<Holder<Biome>> filled = old.recreate(this.cells[(low + 1) * LAYER + WIDTH + 1], Mth.ceillog2(count));
        if (count == 1) {
            return filled;
        }
        // the numbers come into the palette in the order in which the game writes its boxes
        for (int x = 0; x < 5; ++x) {
            for (int z = 0; z < 5; ++z) {
                for (int y = 0; y < 5; ++y) {
                    this.box(filled, low, x, y, z);
                }
            }
        }
        this.pack(filled.data.storage().getRaw(), filled.data.storage().getBits());
        return filled;
    }

    /** The blocks between eight cells. */
    private void box(final PalettedContainer<Holder<Biome>> to, final int low, final int x, final int y, final int z) {
        final int at = ((low + y) * WIDTH + z) * WIDTH + x;
        final int fromX = Math.max(x * 4 - 2, 0);
        final int toX = Math.min(x * 4 + 2, 16);
        final int fromY = Math.max(y * 4 - 2, 0);
        final int toY = Math.min(y * 4 + 2, 16);
        final int fromZ = Math.max(z * 4 - 2, 0);
        final int toZ = Math.min(z * 4 + 2, 16);
        final Holder<Biome> first = this.cells[at];
        boolean same = true;
        for (int i = 1; i < 8 && same; ++i) {
            same = this.cells[corner(at, i)] == first;
        }
        if (same) {
            final short id = (short)to.weft$idFor(first);
            for (int blockY = fromY; blockY < toY; ++blockY) {
                for (int blockZ = fromZ; blockZ < toZ; ++blockZ) {
                    final int row = blockY << 8 | blockZ << 4;
                    Arrays.fill(this.ids, row + fromX, row + toX, id);
                }
            }
            return;
        }
        // the distance of a block to a cell is a sum of three squares, and each of them has only four values here
        final double[] squares = this.squares;
        for (int i = 0; i < 8; ++i) {
            final int cell = corner(at, i);
            if (!this.known[cell]) {
                this.hash(cell);
            }
            final double fiddleX = this.fiddles[cell * 3];
            final double fiddleY = this.fiddles[cell * 3 + 1];
            final double fiddleZ = this.fiddles[cell * 3 + 2];
            for (int rest = 0; rest < 4; ++rest) {
                final double part = rest / 4.0;
                final double dx = ((i & 4) == 0 ? part : part - 1.0) + fiddleX;
                final double dy = ((i & 2) == 0 ? part : part - 1.0) + fiddleY;
                final double dz = ((i & 1) == 0 ? part : part - 1.0) + fiddleZ;
                squares[i * 12 + rest] = dx * dx;
                squares[i * 12 + 4 + rest] = dy * dy;
                squares[i * 12 + 8 + rest] = dz * dz;
            }
        }
        Holder<Biome> last = null;
        short id = 0;
        for (int blockX = fromX; blockX < toX; ++blockX) {
            for (int blockZ = fromZ; blockZ < toZ; ++blockZ) {
                for (int blockY = fromY; blockY < toY; ++blockY) {
                    final Holder<Biome> biome = this.cells[corner(at, nearest(squares, blockX + 2 & 3, blockY + 2 & 3, blockZ + 2 & 3))];
                    if (biome != last) {
                        last = biome;
                        id = (short)to.weft$idFor(biome);
                    }
                    this.ids[blockY << 8 | blockZ << 4 | blockX] = id;
                }
            }
        }
    }

    private final double[] squares = new double[8 * 12];

    /** Of equally near cells the first. */
    private static int nearest(final double[] squares, final int restX, final int restY, final int restZ) {
        double least = Double.POSITIVE_INFINITY;
        int nearest = 0;
        for (int i = 0, at = 0; i < 8; ++i, at += 12) {
            final double distance = squares[at + restX] + squares[at + 4 + restY] + squares[at + 8 + restZ];
            if (least > distance) {
                least = distance;
                nearest = i;
            }
        }
        return nearest;
    }

    /** The place of one of eight cells: x is the highest bit, then y, then z. */
    private static int corner(final int at, final int i) {
        return at + (i >> 2) + (i >> 1 & 1) * LAYER + (i & 1) * WIDTH;
    }

    private void pack(final long[] words, final int bits) {
        final int perWord = 64 / bits;
        for (int word = 0, i = 0; i < 4096; ++word) {
            long packed = 0L;
            for (int j = 0; j < perWord && i < 4096; ++j, ++i) {
                packed |= (long)this.ids[i] << j * bits;
            }
            words[word] = packed;
        }
    }

    /** For single questions, which nobody asks when a chunk is made. */
    @Override
    public Holder<Biome> getBiome(final int x, final int y, final int z) {
        final int at = (((y - 2 >> 2) - this.minY) * WIDTH + (z - 2 >> 2) - this.minZ) * WIDTH + (x - 2 >> 2) - this.minX;
        final double restX = (x - 2 & 3) / 4.0;
        final double restY = (y - 2 & 3) / 4.0;
        final double restZ = (z - 2 & 3) / 4.0;
        double least = Double.POSITIVE_INFINITY;
        int nearest = 0;
        for (int i = 0; i < 8; ++i) {
            final int cell = corner(at, i);
            if (!this.known[cell]) {
                this.hash(cell);
            }
            final double dx = ((i & 4) == 0 ? restX : restX - 1.0) + this.fiddles[cell * 3];
            final double dy = ((i & 2) == 0 ? restY : restY - 1.0) + this.fiddles[cell * 3 + 1];
            final double dz = ((i & 1) == 0 ? restZ : restZ - 1.0) + this.fiddles[cell * 3 + 2];
            final double distance = dx * dx + dy * dy + dz * dz;
            if (least > distance) {
                least = distance;
                nearest = i;
            }
        }
        return this.cell(corner(at, nearest));
    }

    /** {@code BiomeManager.getFiddle} for its 1024 values. */
    private static final double[] FIDDLE = new double[1024];

    static {
        for (int i = 0; i < 1024; ++i) {
            FIDDLE[i] = (double)(i - 512) * (0.9 / 1024.0);
        }
    }

    /** {@code BiomeManager.prepareFiddleSeed} and {@code nextFiddleSeed} */
    private void hash(final int cell) {
        final int x = this.minX + cell % WIDTH;
        final int y = this.minY + cell / LAYER;
        final int z = this.minZ + cell / WIDTH % WIDTH;
        long value = this.seed;
        value = LinearCongruentialGenerator.next(value, x);
        value = LinearCongruentialGenerator.next(value, y);
        value = LinearCongruentialGenerator.next(value, z);
        value = LinearCongruentialGenerator.next(value, x);
        value = LinearCongruentialGenerator.next(value, y);
        value = LinearCongruentialGenerator.next(value, z);
        this.fiddles[cell * 3] = FIDDLE[(int)(value >> 24) & 1023];
        value = LinearCongruentialGenerator.next(value, this.seed);
        this.fiddles[cell * 3 + 1] = FIDDLE[(int)(value >> 24) & 1023];
        value = LinearCongruentialGenerator.next(value, this.seed);
        this.fiddles[cell * 3 + 2] = FIDDLE[(int)(value >> 24) & 1023];
        this.known[cell] = true;
    }
}
