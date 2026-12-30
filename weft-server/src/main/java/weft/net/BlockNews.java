package weft.net;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;

/**
 * In which columns of a chunk clients have been sent a block lately, or have shown one that the server has not sent: whoever digs or uses a block sees at once what comes of it, and gets the old block back if he may not.
 *
 * <p>A client moves items by itself. If the block below one is gone for a moment it falls there and stays too low, while the server's item has not moved and there is nothing to tell. Paper puts that right with the next regular
 * position, every 60 ticks, or as soon as somebody else begins to see the item, because everybody is sent its place then. {@link Newcomers} leaves the others out only where no block has changed for that long.</p>
 */
public final class BlockNews {

    /** From one regular position to the next, and a few for those that go out in the same tick as the block, before it. */
    static final int TICKS = ServerEntity.FORCED_POS_UPDATE_PERIOD + 4;

    /** For each column the lower half of the tick of the last change. That comes round again after 55 minutes: then somebody is sent a position too many. */
    private final short[] ticks = new short[256];

    private BlockNews() {
    }

    /** The clients are sent this block. */
    public static void at(final LevelChunk chunk, final BlockPos pos) {
        if (!Newcomers.SWITCH.enabled()) {
            return;
        }
        BlockNews news = chunk.weft$news;
        if (news == null) {
            synchronized (BlockNews.class) {
                news = chunk.weft$news;
                if (news == null) {
                    chunk.weft$news = news = new BlockNews();
                }
            }
        }
        news.ticks[column(pos.getX(), pos.getZ())] = (short) MinecraftServer.currentTick;
    }

    /** A player does something with this block, and his client does not wait for the answer. */
    public static void at(final ServerLevel level, final BlockPos pos) {
        final LevelChunk chunk = level.getChunkIfLoaded(pos.getX() >> 4, pos.getZ() >> 4);
        if (chunk != null) {
            at(chunk, pos);
        }
    }

    /** The same if he uses the block, or puts another one at this side of it. */
    public static void at(final ServerLevel level, final BlockPos pos, final Direction side) {
        at(level, pos);
        if (side.getAxis() != Direction.Axis.Y) {
            at(level, pos.relative(side));
        }
    }

    /** Whether that was so in one of the columns of this box. */
    public static boolean isRecent(final ServerLevel level, final AABB box) {
        final int lastX = Mth.floor(box.maxX);
        final int lastZ = Mth.floor(box.maxZ);
        for (int x = Mth.floor(box.minX); x <= lastX; ++x) {
            for (int z = Mth.floor(box.minZ); z <= lastZ; ++z) {
                final LevelChunk chunk = level.getChunkIfLoaded(x >> 4, z >> 4);
                if (chunk == null) {
                    return true;
                }
                final BlockNews news = chunk.weft$news;
                if (news != null && (MinecraftServer.currentTick - news.ticks[column(x, z)] & 0xFFFF) < TICKS) {
                    return true;
                }
            }
        }
        return false;
    }

    private static int column(final int x, final int z) {
        return (z & 15) << 4 | x & 15;
    }
}
