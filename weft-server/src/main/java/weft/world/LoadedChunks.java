package weft.world;

import net.minecraft.server.level.FullChunkStatus;
import net.minecraft.world.level.chunk.LevelChunk;
import org.bukkit.Chunk;
import weft.Switch;

/**
 * {@code Chunk.getLoadLevel()}. Plugins that clean up or count ask for all chunks at once, 35,000 of them with 120 players who are spread out, and that lies in one tick.
 * {@code World.getLoadedChunks()} was here too: since 1.21.11 Paper goes over the loaded chunks itself.
 */
public final class LoadedChunks {

    public static final Switch SWITCH = Switch.of("loadedchunks", true);

    private static final Chunk.LoadLevel[] LEVELS = Chunk.LoadLevel.values();

    private LoadedChunks() {
    }

    public static Chunk.LoadLevel level(final LevelChunk chunk) {
        final FullChunkStatus status = chunk.getFullStatus();
        return LEVELS[status.ordinal()];
    }
}
