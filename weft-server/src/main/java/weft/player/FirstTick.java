package weft.player;

import ca.spottedleaf.moonrise.common.util.TickThread;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import weft.Switch;
import weft.area.Areas;

/**
 * The first tick of a player reads the block at his eyes. {@link JoinChunks} asks for that chunk early, but when many join on a busy machine it is not always there, and then the server thread stands still until
 * it is, up to 200 ms, and all areas with it. With areas his first tick comes when the chunk is there: he does not see anything yet, and nobody else needs his tick. Without areas it is as in Paper.
 */
public final class FirstTick {

    private static final Switch SWITCH = Switch.of("join.later", true);
    /** After so many ticks the server waits for the chunk as in Paper. */
    private static final int MOST_TICKS = 40;
    /** The last tick in which somebody joined or had to wait. */
    private static volatile int lastWait = -1000;

    private FirstTick() {
    }

    /** @param waited for how many ticks he has waited already */
    public static boolean isLater(final ServerPlayer player, final int waited) {
        final boolean later = Areas.ENABLED && waited < MOST_TICKS && SWITCH.on() && player.serverLevel().weft$chunk(player.getBlockX() >> 4, player.getBlockZ() >> 4) == null;
        if (later) {
            lastWait = MinecraftServer.currentTick;
        }
        return later;
    }

    /** Somebody has joined and has not had a tick yet. */
    public static void joins() {
        lastWait = MinecraftServer.currentTick;
    }

    /**
     * Before a plugin puts something into this chunk or asks whether it is loaded. If somebody waits for it, his first tick would have loaded it in Paper, so now the server thread waits as well: what a plugin
     * spawns beside a player who has just joined would not be valid otherwise until the chunk comes, and there are plugins that then spawn a second one. If his first tick is still to come, it comes in time: the
     * chunk may be there now only because of a ticket for one tick.
     */
    public static void bringChunk(final ServerLevel level, final int chunkX, final int chunkZ) {
        if (MinecraftServer.currentTick - lastWait > 1 || !TickThread.isTickThread()) {
            return;
        }
        for (final ServerPlayer player : level.players()) {
            final ServerGamePacketListenerImpl connection = player.connection;
            if (connection != null && connection.weft$isNew() && player.getBlockX() >> 4 == chunkX && player.getBlockZ() >> 4 == chunkZ) {
                if (connection.weft$comesInTime() && level.weft$chunk(chunkX, chunkZ) == null) {
                    weft.lane.Api.at(level, player.getX(), player.getZ());
                    level.getChunk(chunkX, chunkZ);
                }
                return;
            }
        }
    }
}
