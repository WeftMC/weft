package weft.worldgen.ground;

import it.unimi.dsi.fastutil.doubles.DoubleArrayList;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;
import net.minecraft.core.Holder;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.CarverOutput;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.WorldGenerationContext;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.carver.CanyonWorldCarver;
import net.minecraft.world.level.levelgen.carver.CaveWorldCarver;
import net.minecraft.world.level.levelgen.carver.WorldCarver;

/**
 * What the carvers that start in one chunk do, before anybody asks which blocks of which chunk. Each of the 289 chunks around has to know it, and in the game each of them goes the whole way
 * again, with all of its random numbers. Here the way is gone once and kept as a list of ellipsoids: {@link CarvedBlocks#add} takes from it what reaches into a chunk.
 *
 * <p>A tunnel ends where it cannot reach the chunk any more. That is the only thing that depends on the chunk, and it decides nothing else: each tunnel has a random of its own, so the others
 * stay as they are, but for the two branches of a tunnel, which are only there if it got so far. The list has all steps, and the end is looked for per chunk.</p>
 *
 * <p>Never changed once it is made, so all threads may use it.</p>
 */
final class CarverPaths {

    private static final int MOST = 100_000;
    /** Numbers per ellipsoid in {@link #at}: x, y, z, horizontal and vertical radius. */
    static final int STRIDE = 5;

    // which carvers of which chunk these are
    final int chunkX;
    final int chunkZ;
    private final Object carvers;
    private final int minGenY;
    private final int genDepth;

    /** The carvers are not all known, or do too much to keep it: they have to run for each chunk. */
    final boolean direct;
    /** Of the tunnels. A room is a tunnel of one ellipsoid. */
    final int count;
    /** Per tunnel: the first of its ellipsoids, then the one after the last of the last tunnel. */
    final int[] first;
    /** Per tunnel: the one of which it is a branch, or -1. */
    final int[] parent;
    /** Per tunnel: the blocks that it can touch, from and to, x and then z. After the last one those of all together. */
    final int[] box;
    /** Per tunnel, for the end: how far a chunk may be away besides the steps that are left. -1: it does not ask. */
    final double[] reach;
    /** Per tunnel: the inside of a cave. */
    final double[] floor;
    /** Per tunnel: the inside of a canyon, or null. */
    final float[] @Nullable [] widths;
    final double[] at;
    /** Per ellipsoid: the steps that are left. */
    final int[] left;

    private CarverPaths(final int chunkX, final int chunkZ, final Object carvers, final WorldGenerationContext context, final @Nullable Recorder way, final boolean direct) {
        this.chunkX = chunkX;
        this.chunkZ = chunkZ;
        this.carvers = carvers;
        this.minGenY = context.getMinGenY();
        this.genDepth = context.getGenDepth();
        this.direct = direct;
        if (way == null || direct) {
            this.count = 0;
            this.first = this.parent = this.box = this.left = null;
            this.reach = this.floor = this.at = null;
            this.widths = null;
            return;
        }
        this.count = way.parent.size();
        way.first.add(way.left.size());
        this.first = way.first.toIntArray();
        this.parent = way.parent.toIntArray();
        this.reach = way.reach.toDoubleArray();
        this.floor = way.floor.toDoubleArray();
        this.widths = way.widths.toArray(new float[0][]);
        this.at = way.at.toDoubleArray();
        this.left = way.left.toIntArray();
        this.box = new int[(this.count + 1) * 4];
        this.boxes();
    }

    private void boxes() {
        final int all = this.count * 4;
        this.box[all] = this.box[all + 2] = Integer.MAX_VALUE;
        this.box[all + 1] = this.box[all + 3] = Integer.MIN_VALUE;
        for (int tunnel = 0; tunnel < this.count; ++tunnel) {
            final boolean none = this.first[tunnel] == this.first[tunnel + 1];
            for (int axis = 0; axis < 2; ++axis) {
                double from = Double.POSITIVE_INFINITY;
                double to = Double.NEGATIVE_INFINITY;
                for (int i = this.first[tunnel]; i < this.first[tunnel + 1]; ++i) {
                    final double middle = this.at[i * STRIDE + axis * 2];
                    final double radius = this.at[i * STRIDE + 3];
                    if (!(Math.abs(middle) + Math.abs(radius) < 1.0e9)) { // endless or no number: whoever wants to know has to look
                        from = Double.NEGATIVE_INFINITY;
                        to = Double.POSITIVE_INFINITY;
                        break;
                    }
                    from = Math.min(from, middle - radius);
                    to = Math.max(to, middle + radius);
                }
                final int place = tunnel * 4 + axis * 2;
                this.box[place] = none ? Integer.MAX_VALUE : Mth.floor(Math.max(from, -2.0e9)) - 1;
                this.box[place + 1] = none ? Integer.MIN_VALUE : Mth.floor(Math.min(to, 2.0e9));
                this.box[all + axis * 2] = Math.min(this.box[all + axis * 2], this.box[place]);
                this.box[all + axis * 2 + 1] = Math.max(this.box[all + axis * 2 + 1], this.box[place + 1]);
            }
        }
    }

    /** Whether a tunnel, or with {@link #count} anything here, can touch the chunk whose lowest block is this. */
    boolean touches(final int tunnel, final int minX, final int minZ) {
        final int place = tunnel * 4;
        return this.box[place] <= minX + 15 && this.box[place + 1] >= minX && this.box[place + 2] <= minZ + 15 && this.box[place + 3] >= minZ;
    }

    boolean is(final int chunkX, final int chunkZ, final Object carvers, final WorldGenerationContext context) {
        return this.chunkX == chunkX && this.chunkZ == chunkZ && this.carvers == carvers && this.minGenY == context.getMinGenY() && this.genDepth == context.getGenDepth();
    }

    /** @param carvers those of the biome of the chunk, in their order. The object itself is part of what this is found by */
    static CarverPaths of(final long seed, final int chunkX, final int chunkZ, final Iterable<Holder<WorldCarver>> carvers, final WorldGenerationContext context) {
        Recorder way = null;
        WorldgenRandom random = null;
        int index = 0;
        for (final Holder<WorldCarver> holder : carvers) {
            final WorldCarver carver = holder.value();
            if (carver.getClass() != CaveWorldCarver.class && carver.getClass() != CanyonWorldCarver.class) {
                return new CarverPaths(chunkX, chunkZ, carvers, context, null, true);
            }
            if (random == null) {
                random = new WorldgenRandom(new LegacyRandomSource(0L));
            }
            random.setLargeFeatureSeed(seed + index, chunkX, chunkZ);
            if (carver.isStartChunk(random)) {
                if (way == null) {
                    way = new Recorder();
                }
                final ChunkPos start = new ChunkPos(chunkX, chunkZ);
                try {
                    carver.carve(context, random, start, start, way);
                } catch (final TooMuch e) {
                    return new CarverPaths(chunkX, chunkZ, carvers, context, null, true);
                }
            }
            ++index;
        }
        return new CarverPaths(chunkX, chunkZ, carvers, context, way, false);
    }

    private static final class TooMuch extends RuntimeException {
        TooMuch() {
            super(null, null, false, false);
        }
    }

    /** Takes the way of a carver of the game instead of the blocks. */
    private static final class Recorder implements CarverOutput {
        final IntArrayList first = new IntArrayList();
        final IntArrayList parent = new IntArrayList();
        final DoubleArrayList reach = new DoubleArrayList();
        final DoubleArrayList floor = new DoubleArrayList();
        final List<float @Nullable []> widths = new ArrayList<>();
        final DoubleArrayList at = new DoubleArrayList();
        final IntArrayList left = new IntArrayList();
        private double floorLevel;
        private float @Nullable [] widthFactorPerHeight;
        private int root = -1;
        private boolean asked; // about the next ellipsoid
        private int stepsLeft;

        private void begin(final int parent) {
            this.first.add(this.left.size());
            this.parent.add(parent);
            this.reach.add(-1.0);
            this.floor.add(this.floorLevel);
            this.widths.add(this.widthFactorPerHeight);
        }

        @Override
        public void weft$shape(final double floorLevel, final float @Nullable [] widthFactorPerHeight) {
            this.floorLevel = floorLevel;
            this.widthFactorPerHeight = widthFactorPerHeight;
        }

        @Override
        public void weft$tunnel(final int step) {
            // only a tunnel of more than 1 in thickness splits, and its branches are thinner: they have no branches
            this.begin(step == 0 ? -1 : this.root);
            if (step == 0) {
                this.root = this.parent.size() - 1;
            }
        }

        @Override
        public boolean weft$canReach(final ChunkPos chunkPos, final double x, final double z, final int currentStep, final int totalSteps, final float thickness) {
            this.asked = true;
            this.stepsLeft = totalSteps - currentStep;
            this.reach.set(this.reach.size() - 1, (double)Math.abs(thickness + 2.0F + 16.0F)); // WorldCarver.canReach, which takes the square
            return true;
        }

        @Override
        public boolean weft$ellipsoid(final double x, final double y, final double z, final double horizontalRadius, final double verticalRadius) {
            if (!this.asked) { // the room of a cave
                this.begin(-1);
            }
            if (this.left.size() >= MOST) {
                throw new TooMuch();
            }
            this.at.add(x);
            this.at.add(y);
            this.at.add(z);
            this.at.add(horizontalRadius);
            this.at.add(verticalRadius);
            this.left.add(this.asked ? this.stepsLeft : 0);
            this.asked = false;
            return true;
        }

        @Override
        public void carve(final int x, final int y, final int z) {
            throw new IllegalStateException("a carver of the game that does not say where it goes");
        }

        @Override
        public int minY() {
            throw new IllegalStateException();
        }

        @Override
        public int maxY() {
            throw new IllegalStateException();
        }
    }
}
