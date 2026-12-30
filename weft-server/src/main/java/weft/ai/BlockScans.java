package weft.ai;

import it.unimi.dsi.fastutil.longs.Long2LongMap;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import weft.Verify;
import weft.Weft;

/** Block searches of sensors, behaviours and bees that end before they start when {@link SectionInterest} rules a hit out. */
public final class BlockScans {

    private BlockScans() {
    }

    /** True only if the box is loaded and has no block with the bit. Other cases are left to the original search. */
    public static boolean none(final ServerLevel level, final BlockPos center, final int width, final int height, final long bit) {
        final int x = center.getX();
        final int y = center.getY();
        final int z = center.getZ();
        if (SectionInterest.search(level, x - width, y - height, z - width, x + width, y + height, z + width, bit) != SectionInterest.Answer.NONE) {
            return false;
        }
        if (Weft.VERIFY) {
            boolean found = false;
            for (final BlockPos pos : BlockPos.betweenClosed(x - width, y - height, z - width, x + width, y + height, z + width)) {
                found |= (StateFacts.of(level.getBlockState(pos)).interest() & bit) != 0L;
            }
            Verify.check("scan." + Long.numberOfTrailingZeros(bit), !found, () -> "bit " + Long.toHexString(bit) + " around " + center.toShortString());
        }
        return true;
    }

    /** True only if {@code SecondaryPoiSensor} would find nothing and load no chunk. */
    public static boolean noSecondarySite(final ServerLevel level, final Villager villager, final BlockPos center) {
        if (!villager.weft$classInfo.serverClass()) {
            return false;
        }
        final Set<Block> sites = villager.getVillagerData().profession().value().secondaryPoi();
        final long bit;
        if (sites.isEmpty()) {
            bit = SectionInterest.NOTHING;
        } else if (sites.size() == 1 && sites.contains(Blocks.FARMLAND)) {
            bit = SectionInterest.FARMLAND;
        } else {
            return false; // a profession of a plugin
        }
        final int x = center.getX();
        final int y = center.getY();
        final int z = center.getZ();
        if (SectionInterest.search(level, x - 4, y - 2, z - 4, x + 4, y + 2, z + 4, bit) != SectionInterest.Answer.NONE) {
            return false;
        }
        if (Weft.VERIFY) {
            boolean found = false;
            for (final BlockPos pos : BlockPos.betweenClosed(x - 4, y - 2, z - 4, x + 4, y + 2, z + 4)) {
                final BlockState state = level.getBlockState(pos);
                found |= sites.contains(state.getBlock());
            }
            Verify.check("poi.secondary", !found, () -> villager + " at " + center.toShortString());
        }
        return true;
    }

    /**
     * For the searches of Minecraft through a box around a place, from near to far: true only if the box is loaded and none of its sections has such a state in its palette. The search
     * itself goes through all positions of the box one by one.
     */
    public static boolean nothing(final BlockGetter reader, final BlockPos center, final int width, final int height, final Predicate<BlockState> wanted) {
        if (!AiSwitches.BLOCK_SCAN.on() || !(reader instanceof final ServerLevel level)) {
            return false;
        }
        final int minY = center.getY() - height;
        final int maxY = center.getY() + height;
        if ((minY < level.getMinY() || maxY > level.getMaxY()) && wanted.test(Blocks.AIR.defaultBlockState())) {
            return false;
        }
        final int minSection = Math.max(minY >> 4, level.getMinSectionY()) - level.getMinSectionY();
        final int maxSection = Math.min(maxY >> 4, level.getMaxSectionY()) - level.getMinSectionY();
        for (int chunkZ = center.getZ() - width >> 4; chunkZ <= center.getZ() + width >> 4; ++chunkZ) {
            for (int chunkX = center.getX() - width >> 4; chunkX <= center.getX() + width >> 4; ++chunkX) {
                final LevelChunk chunk = level.weft$chunk(chunkX, chunkZ);
                if (chunk == null) {
                    return false;
                }
                final LevelChunkSection[] sections = chunk.getSections();
                for (int section = minSection; section <= maxSection; ++section) {
                    if (sections[section].maybeHas(wanted)) {
                        return false;
                    }
                }
            }
        }
        if (Weft.VERIFY) {
            boolean found = false;
            for (final BlockPos pos : BlockPos.betweenClosed(center.getX() - width, minY, center.getZ() - width, center.getX() + width, maxY, center.getZ() + width)) {
                found |= wanted.test(level.getBlockState(pos));
            }
            Verify.check("scan.box", !found, () -> wanted + " around " + center.toShortString());
        }
        return true;
    }

    /** The cache a bee's search leaves behind when it finds no flower: what is in its box and has not run out. */
    public static Long2LongOpenHashMap stillUnreachable(final Long2LongOpenHashMap cache, final BlockPos center, final int range, final long now) {
        final Long2LongOpenHashMap kept = new Long2LongOpenHashMap();
        for (final Long2LongMap.Entry entry : cache.long2LongEntrySet()) {
            final long pos = entry.getLongKey();
            if (now < entry.getLongValue()
                && Math.abs(BlockPos.getX(pos) - center.getX()) <= range
                && Math.abs(BlockPos.getY(pos) - center.getY()) <= range
                && Math.abs(BlockPos.getZ(pos) - center.getZ()) <= range) {
                kept.put(pos, entry.getLongValue());
            }
        }
        if (Weft.VERIFY) {
            final Long2LongOpenHashMap original = new Long2LongOpenHashMap();
            for (final BlockPos pos : BlockPos.withinManhattan(center, range, range, range)) {
                final long until = cache.getOrDefault(pos.asLong(), Long.MIN_VALUE);
                if (now < until) {
                    original.put(pos.asLong(), until);
                }
            }
            Verify.check("scan.beecache", original.equals(kept), () -> kept + " instead of " + original);
        }
        return kept;
    }
}
