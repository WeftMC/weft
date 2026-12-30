package weft.worldgen;

import com.mojang.datafixers.util.Pair;
import java.util.Arrays;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.GeodeBlockSettings;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.feature.GeodeFeature;
import net.minecraft.world.level.levelgen.synth.Noise;
import net.minecraft.world.level.levelgen.synth.NormalNoise;
import net.minecraft.world.level.material.FluidState;
import org.jspecify.annotations.Nullable;
import weft.Switch;
import weft.Verify;
import weft.Weft;

/**
 * The shell of a geode. Paper makes the noise anew for every geode, although it only depends on the seed of the world, and asks it for each of 36,000 blocks, most of which are far away from
 * the geode. Here it is made once and computed by columns, rows that are too far away from all points are left out, and the crack is only looked at where there is a geode. The blocks are set in
 * Paper's order, with the same random numbers.
 */
public final class Geodes {

    public static final Switch SWITCH = Switch.of("gen.geodes", true);
    private static final Direction[] DIRECTIONS = Direction.values();
    private static volatile @Nullable Geodes last;

    private final long seed;
    /** The noise of all geodes of a world, in Paper's form. */
    public final Noise noise;
    private final Octaves octaves;

    private Geodes(final long seed, final Noise noise, final Octaves octaves) {
        this.seed = seed;
        this.noise = noise;
        this.octaves = octaves;
    }

    /** Null: Paper does all of it. */
    public static @Nullable Geodes of(final long seed, final NormalNoise parameters) {
        if (!SWITCH.on()) {
            return null;
        }
        Geodes geodes = last;
        if (geodes == null || geodes.seed != seed) {
            final Noise noise = parameters.create(new WorldgenRandom(new LegacyRandomSource(seed)));
            final Octaves octaves = Octaves.of(noise);
            if (octaves == null) {
                return null;
            }
            last = geodes = new Geodes(seed, noise, octaves);
        }
        return geodes;
    }

    /**
     * The blocks in the order of the original, x first.
     *
     * @param placements receives the places for buds
     */
    public void shell(
        final GeodeFeature geode, final WorldGenLevel level, final RandomSource random, final BlockPos origin, final List<Pair<BlockPos, Integer>> points, final List<BlockPos> cracks,
        final boolean crack, final double filling, final double inner, final double middle, final double outer, final double crackSize, final Predicate<BlockState> replaceable,
        final List<BlockPos> placements
    ) {
        final GeodeBlockSettings blocks = geode.blockSettings();
        final double crackOffset = geode.crackSettings().crackPointOffset;
        final int n = geode.maxGenOffset() - geode.minGenOffset() + 1;
        final int minX = origin.getX() + geode.minGenOffset();
        final int minY = origin.getY() + geode.minGenOffset();
        final int minZ = origin.getZ() + geode.minGenOffset();
        final Octaves.Columns columns = this.octaves.columns(1.0, 1.0, minY, 1, n);
        final double[] noise = new double[n * n * n]; // z, y, x
        final float[] column = new float[n];
        double most = Double.NEGATIVE_INFINITY;
        for (int z = 0; z < n; ++z) {
            for (int x = 0; x < n; ++x) {
                Arrays.fill(column, 0.0F);
                columns.add(column, 0, minX + x, minZ + z, null, 1.0F);
                for (int y = 0; y < n; ++y) {
                    final double value = column[y] * geode.noiseMultiplier();
                    noise[(z * n + y) * n + x] = value;
                    most = Math.max(most, value);
                }
            }
        }
        final int count = points.size();
        final int[] px = new int[count];
        final int[] py = new int[count];
        final int[] pz = new int[count];
        final double[] offset = new double[count];
        int p = 0;
        for (final Pair<BlockPos, Integer> point : points) {
            px[p] = point.getFirst().getX();
            py[p] = point.getFirst().getY();
            pz[p] = point.getFirst().getZ();
            offset[p++] = point.getSecond().intValue();
        }
        final double[] sum = new double[n];
        final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int z = minZ; z < minZ + n; ++z) {
            for (int y = minY; y < minY + n; ++y) {
                double bound = 0.0; // the same sum with the points in this row and the largest noise
                for (int i = 0; i < count; ++i) {
                    final double dy = y - py[i];
                    final double dz = z - pz[i];
                    bound += 1.0 / Math.sqrt(dy * dy + dz * dz + offset[i]) + most;
                }
                final boolean near = !(bound < outer);
                if (!near && !Weft.VERIFY) {
                    continue;
                }
                final int row = ((z - minZ) * n + y - minY) * n;
                Arrays.fill(sum, 0.0);
                for (int i = 0; i < count; ++i) {
                    final double dy = y - py[i];
                    final double dz = z - pz[i];
                    final double dy2 = dy * dy;
                    final double dz2 = dz * dz;
                    final int first = minX - px[i];
                    final double off = offset[i];
                    for (int x = 0; x < n; ++x) {
                        final double dx = first + x;
                        sum[x] += 1.0 / Math.sqrt(dx * dx + dy2 + dz2 + off) + noise[row + x]; // whole numbers: the order of these does not matter
                    }
                }
                if (Weft.VERIFY) {
                    this.check(geode, points, sum, minX, y, z, near, outer);
                }
                if (!near) {
                    continue;
                }
                for (int x = 0; x < n; ++x) {
                    final double shell = sum[x];
                    if (shell < outer) {
                        continue;
                    }
                    pos.set(minX + x, y, z);
                    if (shell >= filling) {
                        geode.safeSetBlock(level, pos, blocks.fillingProvider().value().getState(level, random, pos), replaceable);
                        continue;
                    }
                    double open = 0.0;
                    for (final BlockPos point : cracks) {
                        open += Mth.invSqrt(pos.distSqr(point) + crackOffset) + noise[row + x];
                    }
                    if (crack && open >= crackSize) {
                        geode.safeSetBlock(level, pos, Blocks.AIR.defaultBlockState(), replaceable);
                        for (final Direction direction : DIRECTIONS) {
                            final BlockPos beside = pos.relative(direction);
                            final FluidState fluid = level.getFluidState(beside);
                            if (!fluid.isEmpty()) {
                                level.scheduleTick(beside, fluid.getType(), 0);
                            }
                        }
                    } else if (shell >= inner) {
                        final boolean alternate = random.nextFloat() < geode.useAlternateLayer0Chance();
                        geode.safeSetBlock(level, pos, (alternate ? blocks.alternateInnerLayerProvider() : blocks.innerLayerProvider()).value().getState(level, random, pos), replaceable);
                        if ((!geode.placementsRequireLayer0Alternate() || alternate) && random.nextFloat() < geode.usePotentialPlacementsChance()) {
                            placements.add(pos.immutable());
                        }
                    } else if (shell >= middle) {
                        geode.safeSetBlock(level, pos, blocks.middleLayerProvider().value().getState(level, random, pos), replaceable);
                    } else {
                        geode.safeSetBlock(level, pos, blocks.outerLayerProvider().value().getState(level, random, pos), replaceable);
                    }
                }
            }
        }
    }

    /** What Paper computes for the blocks of a row. */
    private void check(final GeodeFeature geode, final List<Pair<BlockPos, Integer>> points, final double[] sum, final int minX, final int y, final int z, final boolean near, final double outer) {
        boolean same = true;
        for (int x = 0; x < sum.length; ++x) {
            final BlockPos pos = new BlockPos(minX + x, y, z);
            final double offset = this.noise.get(pos.getX(), pos.getY(), pos.getZ()) * geode.noiseMultiplier();
            double paper = 0.0;
            for (final Pair<BlockPos, Integer> point : points) {
                paper += Mth.invSqrt(pos.distSqr(point.getFirst()) + point.getSecond().intValue()) + offset;
            }
            same &= paper == sum[x] && (near || paper < outer);
        }
        final boolean right = same;
        Verify.check("gen.geodes", right, () -> "row " + minX + " " + y + " " + z);
    }
}
