package weft.worldgen;

import it.unimi.dsi.fastutil.objects.ReferenceOpenHashSet;
import java.util.Collection;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderSet;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.blockpredicates.BlockPredicate;
import net.minecraft.world.level.levelgen.feature.SteppedColumnClusterFeature;
import net.minecraft.world.level.levelgen.feature.stateproviders.BlockStateProvider;
import weft.Switch;

/** Columns and lakes of the basalt deltas: the same questions as in Paper, but no block is asked for twice in a row and no list of blocks is searched from its start. */
public final class Deltas {

    public static final Switch SWITCH = Switch.of("gen.deltas", true);
    private static final Direction[] SIDES = {Direction.UP, Direction.DOWN, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST};

    private Deltas() {
    }

    public static Set<Block> set(final Collection<Block> blocks) {
        return new ReferenceOpenHashSet<>(blocks);
    }

    /** {@code SteppedColumnClusterFeature.placeColumn}. */
    public static boolean placeColumn(final WorldGenLevel level, final RandomSource random, final SteppedColumnClusterFeature columns, final BlockPos middle, final int height, final int reach) {
        final BlockPredicate open = columns.canReplace();
        final BlockPredicate through = columns.continueThrough();
        final BlockStateProvider block = columns.block().value();
        final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        boolean placed = false;
        // the order of BlockPos.betweenClosed: x first
        for (int offsetZ = -reach; offsetZ <= reach; ++offsetZ) {
            for (int offsetX = -reach; offsetX <= reach; ++offsetX) {
                final int far = Math.abs(offsetX) + Math.abs(offsetZ);
                pos.set(middle.getX() + offsetX, middle.getY(), middle.getZ() + offsetZ);
                final BlockState at = level.getBlockState(pos);
                if (!(open.weft$test(level, pos, at) ? findSurface(level, open, columns.cannotPlaceOn(), pos, at, far) : findAir(level, columns.cannotPlaceOn(), pos, at, far))) {
                    continue;
                }
                for (int left = height - far / 2; left >= 0; --left) {
                    final BlockState state = level.getBlockState(pos);
                    if (open.weft$test(level, pos, state)) {
                        columns.setBlock(level, pos, block.getState(level, random, pos));
                        placed = true;
                    } else if (!through.weft$test(level, pos, state)) {
                        break;
                    }
                    pos.move(Direction.UP);
                }
            }
        }
        return placed;
    }

    private static boolean findSurface(final LevelAccessor level, final BlockPredicate open, final HolderSet<Block> not, final BlockPos.MutableBlockPos pos, final BlockState first, final int distance) {
        final int lowest = level.getMinY() + 1;
        BlockState at = first;
        for (int left = distance; pos.getY() > lowest && left > 0; --left) {
            final boolean mayStand = open.weft$test(level, pos, at);
            final BlockState below = level.getBlockState(pos.move(Direction.DOWN));
            if (mayStand && !below.isAir() && !below.is(not)) {
                pos.move(Direction.UP);
                return true;
            }
            at = below;
        }
        return false;
    }

    private static boolean findAir(final LevelAccessor level, final HolderSet<Block> not, final BlockPos.MutableBlockPos pos, final BlockState first, final int distance) {
        final int highest = level.getMaxY();
        BlockState at = first;
        for (int left = distance; pos.getY() <= highest && left > 0; --left) {
            if (at.is(not)) {
                return false;
            }
            if (at.isAir()) {
                return true;
            }
            at = level.getBlockState(pos.move(Direction.UP));
        }
        return false;
    }

    /** {@code DeltaFeature.isClear}. */
    public static boolean isClear(final LevelAccessor level, final Set<Block> not, final Block contents, final BlockPos pos) {
        final Block block = level.getBlockState(pos).getBlock();
        if (block == contents || not.contains(block)) {
            return false;
        }
        final BlockPos.MutableBlockPos beside = new BlockPos.MutableBlockPos();
        for (final Direction side : SIDES) {
            if (level.getBlockState(beside.setWithOffset(pos, side)).isAir() != (side == Direction.UP)) {
                return false;
            }
        }
        return true;
    }
}
