package weft.worldgen.climate;

import org.jspecify.annotations.Nullable;
import ca.spottedleaf.moonrise.patches.chunk_gen.climate_rtree.RTreeLeafDistance;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.NoiseBiomeResolver;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.biome.FixedBiomeSource;
import net.minecraft.world.level.biome.MultiNoiseBiomeSource;
import net.minecraft.world.level.biome.TheEndBiomeSource;
import net.minecraft.world.level.chunk.PalettedContainerFactory;
import net.minecraft.world.level.chunk.PalettedContainerRO;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensitySampler;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.densityfunction.generator.ConstantFunction;
import net.minecraft.world.level.levelgen.densityfunction.op.SliceFunction;
import weft.Switch;
import weft.Verify;
import weft.Weft;
import weft.worldgen.NoiseStep;
import weft.worldgen.Steps;

/**
 * The biomes of some columns of cells: what {@code MultiNoiseBiomeSource.createResolverForChunk} gives, for worlds in which only the depth changes with the height. The other five numbers are
 * computed once per column, and per column and group of entries with the same range of depth there is one search ({@link BiomeTree}); what is left per cell is to compare the few groups.
 *
 * <p>If two entries are equally near, Paper takes the one that the thread found last. So the last one is kept up to date here as well, cell by cell in the order of the questions.</p>
 */
public final class BiomeColumns implements WholeSections {

    /** The other form of the tree, for all searches. */
    public static final Switch TREE = Switch.of("gen.biometree", true);
    /** Searches by column, biomes of whole sections at once. */
    public static final Switch SWITCH = Switch.of("gen.biomecolumns", true, TREE);

    private final Climate.RTree<Holder<Biome>> index;
    private final BiomeTree tree;
    private final int minX;
    private final int minY;
    private final int minZ;
    private final int sizeX;
    private final int sizeY;
    private final int sizeZ;
    private final int[] climate; // five numbers per column: temperature, humidity, continentalness, erosion, weirdness
    private final int[] depth; // per cell, column after column
    private final int groups;
    // per column, filled when it is asked for
    private final boolean[] searched;
    private final int[] nearest; // per group its nearest entry
    private final boolean[] several; // there are others that are as near
    private final long[] away; // the square of its distance without the depth
    private final int[] top; // from this depth on upwards, to smaller numbers, it is always the same entry
    private final int[] topEntry;

    private BiomeColumns(final Climate.RTree<Holder<Biome>> index, final BiomeTree tree, final int minX, final int minY, final int minZ, final int sizeX, final int sizeY, final int sizeZ) {
        this.index = index;
        this.tree = tree;
        this.minX = minX;
        this.minY = minY;
        this.minZ = minZ;
        this.sizeX = sizeX;
        this.sizeY = sizeY;
        this.sizeZ = sizeZ;
        final int columns = sizeX * sizeZ;
        this.climate = new int[columns * 5];
        this.depth = new int[columns * sizeY];
        this.groups = tree.groups;
        this.searched = new boolean[columns];
        this.nearest = new int[columns * this.groups];
        this.several = new boolean[columns * this.groups];
        this.away = new long[columns * this.groups];
        this.top = new int[columns];
        this.topEntry = new int[columns];
    }

    /** Null: Paper has to do it. Everything in cells of 4 blocks. The answers are for the thread that asks here. */
    public static @Nullable NoiseBiomeResolver of(final BiomeSource source, final Climate.Sampler sampler, final RandomState random, final int minX, final int minY, final int minZ, final int sizeX, final int sizeY, final int sizeZ) {
        if (!SWITCH.on()) {
            return null;
        }
        if (source.getClass() == FixedBiomeSource.class) {
            return new One(source.createResolver(sampler).getNoiseBiome(minX, minY, minZ));
        }
        if (source instanceof final TheEndBiomeSource end && end.getClass() == TheEndBiomeSource.class) {
            // one biome per chunk, if what it looks at does not depend on the height
            return minX >> 2 == minX + sizeX - 1 >> 2 && minZ >> 2 == minZ + sizeZ - 1 >> 2 && heightOf(sampler.erosion()) != CHANGES ? new One(end.weft$biome(minX, minZ, sampler)) : null;
        }
        if (!(source instanceof final MultiNoiseBiomeSource list) || list.getClass() != MultiNoiseBiomeSource.class) {
            return null;
        }
        final Climate.RTree<Holder<Biome>> index = list.weft$index();
        final BiomeTree tree = index.weft$tree();
        if (tree == null || tree.groups > BiomeTree.MOST_GROUPS) {
            return null;
        }
        final BiomeColumns columns = new BiomeColumns(index, tree, minX, minY, minZ, sizeX, sizeY, sizeZ);
        final Steps steps = Steps.of(random);
        final NoiseStep noise = steps == null ? null : steps.noise();
        final boolean known = noise != null && columns.compute(noise);
        if (!known && !columns.sample(sampler)) {
            return null;
        }
        if (Weft.VERIFY && known) {
            final BiomeColumns asked = new BiomeColumns(index, tree, minX, minY, minZ, sizeX, sizeY, sizeZ);
            if (asked.sample(sampler)) {
                Verify.check("gen.climate", java.util.Arrays.equals(asked.climate, columns.climate) && java.util.Arrays.equals(asked.depth, columns.depth), () -> "at cell " + minX + " " + minY + " " + minZ);
            }
        }
        return columns;
    }

    // ---- the climate

    /** {@code Climate.quantizeCoord}. False if it is too large for this search. */
    private boolean set(final int[] to, final int at, final float value) {
        final long whole = Climate.quantizeCoord(value);
        to[at] = (int)whole;
        return BiomeTree.fits(whole);
    }

    private boolean compute(final NoiseStep noise) {
        final float[] out = new float[5 + this.sizeY];
        for (int z = 0; z < this.sizeZ; ++z) {
            for (int x = 0; x < this.sizeX; ++x) {
                if (!noise.climate(this.minX + x, this.minZ + z, this.minY, this.sizeY, out)) {
                    return false;
                }
                final int column = z * this.sizeX + x;
                for (int i = 0; i < 5; ++i) {
                    if (!this.set(this.climate, column * 5 + i, out[i])) {
                        return false;
                    }
                }
                for (int y = 0; y < this.sizeY; ++y) {
                    if (!this.set(this.depth, column * this.sizeY + y, out[5 + y])) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    private static final int CHANGES = Integer.MIN_VALUE;

    /** The height at which a sampler looks whatever the height of the question is. */
    private static int heightOf(final DensitySampler.Bound bound) {
        return bound.sampler() instanceof final SliceFunction.YSampler slice ? slice.y() : bound.sampler() instanceof ConstantFunction.Sampler ? 0 : CHANGES;
    }

    /** Whether all of the climate, the depth too, is the same at all heights: then so are the biomes of a column. */
    static boolean isFlat(final Climate.Sampler sampler) {
        return heightOf(sampler.temperature()) != CHANGES && heightOf(sampler.humidity()) != CHANGES && heightOf(sampler.continentalness()) != CHANGES
            && heightOf(sampler.erosion()) != CHANGES && heightOf(sampler.depth()) != CHANGES && heightOf(sampler.weirdness()) != CHANGES;
    }

    /** From the samplers, those that do not depend on the height for one cell per column. */
    private boolean sample(final Climate.Sampler sampler) {
        final DensitySampler.Bound[] flat = {sampler.temperature(), sampler.humidity(), sampler.continentalness(), sampler.erosion(), sampler.weirdness()};
        for (final DensitySampler.Bound bound : flat) {
            if (heightOf(bound) == CHANGES) {
                return false;
            }
        }
        boolean fits = true;
        for (int i = 0; i < 5; ++i) {
            final DensityVolume volume = new DensityVolume(this.sizeX, 1, this.sizeZ, this.minX << 2, heightOf(flat[i]), this.minZ << 2, 4, 4, 4);
            final DensityBuffer buffer = DensityBuffer.createUnpooled(volume.size());
            flat[i].sampleVolume(buffer, volume);
            for (int column = 0; column < this.sizeX * this.sizeZ; ++column) {
                fits &= this.set(this.climate, column * 5 + i, buffer.get(volume.indexUnchecked(column % this.sizeX, 0, column / this.sizeX)));
            }
        }
        final DensityVolume volume = new DensityVolume(this.sizeX, this.sizeY, this.sizeZ, this.minX << 2, this.minY << 2, this.minZ << 2, 4, 4, 4);
        final DensityBuffer buffer = DensityBuffer.createUnpooled(volume.size());
        sampler.depth().sampleVolume(buffer, volume);
        for (int cell = 0; cell < this.depth.length; ++cell) {
            final int column = cell / this.sizeY;
            fits &= this.set(this.depth, cell, buffer.get(volume.indexUnchecked(column % this.sizeX, cell % this.sizeY, column / this.sizeX)));
        }
        return fits;
    }

    // ---- the search

    private void search(final int column) {
        this.searched[column] = true;
        final int at = column * 5;
        final int t = this.climate[at];
        final int h = this.climate[at + 1];
        final int c = this.climate[at + 2];
        final int e = this.climate[at + 3];
        final int w = this.climate[at + 4];
        int highest = 0;
        for (int group = 0; group < this.groups; ++group) {
            final int slot = column * this.groups + group;
            // the column before is a good guess
            final int guess = column > 0 && this.searched[column - 1] ? this.nearest[slot - this.groups] : -1;
            final int found = this.tree.nearestOf(group, guess, t, h, c, e, w);
            final int entry = found < 0 ? -1 - found : found;
            this.nearest[slot] = entry;
            this.several[slot] = found < 0;
            this.away[slot] = this.tree.flatDistanceOf(entry, t, h, c, e, w);
            highest = this.tree.minDepth[group] < this.tree.minDepth[highest] ? group : highest;
        }
        // Above all ranges the distances grow by twice the way to the lower end of a range. So if the group with the least lower end is the nearest somewhere there, it is so all the way up.
        // The lower end itself is left out: a range without extent is one away from its only number.
        final int from = this.tree.minDepth[highest];
        final int slot = column * this.groups;
        final long best = this.away[slot + highest];
        boolean alone = !this.several[slot + highest];
        for (int group = 0; group < this.groups; ++group) {
            final long down = this.tree.minDepth[group] - from;
            alone &= group == highest || this.away[slot + group] + down * down > best;
        }
        this.top[column] = alone ? from - 1 : Integer.MIN_VALUE;
        this.topEntry[column] = this.nearest[slot + highest];
    }

    /** What {@code RTree.findNearest} would find for this cell. @param last what it found before, or -1 */
    private int find(final int column, final int y, final int last) {
        if (!this.searched[column]) {
            this.search(column);
        }
        final int depth = this.depth[column * this.sizeY + y];
        if (depth <= this.top[column]) {
            return this.topEntry[column];
        }
        int found = Integer.MAX_VALUE;
        long best = Long.MAX_VALUE;
        boolean several = false;
        for (int group = 0, slot = column * this.groups; group < this.groups; ++group, ++slot) {
            final long there = this.away[slot] + BiomeTree.square(this.tree.minDepth[group], this.tree.maxDepth[group], depth);
            if (there < best) {
                best = there;
                found = this.nearest[slot];
                several = this.several[slot];
            } else if (there == best) {
                several = true;
                found = Math.min(found, this.nearest[slot]);
            }
        }
        if (several && last >= 0 && last != found) {
            final int at = column * 5;
            if (this.tree.distanceOf(last, this.climate[at], this.climate[at + 1], this.climate[at + 2], this.climate[at + 3], this.climate[at + 4], depth) == best) {
                return last;
            }
        }
        return found;
    }

    private int check(final int column, final int y, final int last, final int found) {
        if (Weft.VERIFY) {
            final int at = column * 5;
            final Climate.TargetPoint point = new Climate.TargetPoint(this.climate[at], this.climate[at + 1], this.climate[at + 2], this.climate[at + 3], this.depth[column * this.sizeY + y], this.climate[at + 4]);
            final int right = this.index.weft$paper(point, last < 0 ? null : this.index.weft$leaf(last)).weft$place;
            Verify.check("gen.biomecolumns", right == found, () -> "at cell " + (this.minX + column % this.sizeX) + " " + (this.minY + y) + " " + (this.minZ + column / this.sizeX) + ", entry " + found + ", Paper " + right);
        }
        return found;
    }

    @Override
    public Holder<Biome> getNoiseBiome(final int quartX, final int quartY, final int quartZ) {
        final int column = (quartZ - this.minZ) * this.sizeX + quartX - this.minX;
        final RTreeLeafDistance<Holder<Biome>> memory = this.index.weft$last();
        final int last = memory.leaf == null ? -1 : memory.leaf.weft$place;
        final int found = this.check(column, quartY - this.minY, last, this.find(column, quartY - this.minY, last));
        if (found != last) {
            memory.leaf = this.index.weft$leaf(found);
        }
        return memory.leaf.weft$value();
    }

    @Override
    public void fill(final PalettedContainerFactory factory, final PalettedContainerRO<Holder<Biome>>[] sections, final int from, final int to, final int minQuartY) {
        final RTreeLeafDistance<Holder<Biome>> memory = this.index.weft$last();
        int last = memory.leaf == null ? -1 : memory.leaf.weft$place;
        Holder<Biome> biome = null;
        @SuppressWarnings("unchecked")
        final Holder<Biome>[] cells = new Holder[64];
        for (int section = from; section < to; ++section) {
            final int y0 = minQuartY + (section << 2) - this.minY;
            boolean one = true;
            // the order of PalettedContainer.fromInitializer
            for (int x = 0; x < 4; ++x) {
                for (int y = 0; y < 4; ++y) {
                    for (int z = 0; z < 4; ++z) {
                        final int found = this.check(z << 2 | x, y0 + y, last, this.find(z << 2 | x, y0 + y, last));
                        if (found != last || biome == null) {
                            last = found;
                            biome = this.index.weft$leaf(found).weft$value();
                        }
                        cells[(y << 2 | z) << 2 | x] = biome;
                        one &= biome == cells[0];
                    }
                }
            }
            sections[section] = WholeSections.section(factory, cells, one);
        }
        memory.leaf = this.index.weft$leaf(last);
    }

    public static boolean fits(final Climate.TargetPoint at) {
        return BiomeTree.fits(at);
    }
}
