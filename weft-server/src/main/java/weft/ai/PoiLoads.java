package weft.ai;

import ca.spottedleaf.moonrise.patches.chunk_system.scheduling.ChunkHolderManager;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import weft.Switch;
import weft.area.Areas;
import weft.area.Gate;

/**
 * Searches for points of interest around a place, also in chunks that are not loaded: a villager without a bed, bell or job within 48 blocks, that is 49 chunks, a raid within 64, that is 81.
 * The chunk system reads the points of one chunk after the other, and the tick stands still all the time: a third of a second and more while the workers are busy with the land of players who have just
 * joined. Here all that are missing are read beside each other, and it waits once.
 */
public final class PoiLoads {

    private static final Switch TOGETHER = Switch.of("poi.together", true);
    private static final Switch LATER = Switch.of("poi.later", true);
    /** Ticks after which a search waits for a chunk that it has asked for. */
    private static final int PATIENCE = 60;
    /** Ticks after which it is asked for again. The chunk system keeps it a little longer. */
    private static final int KEPT = 90;
    private static final int MANY_ASKED = 1 << 12;

    private final ServerLevel level;
    /** Chunks that are read beside the tick, with the tick in which that began. By all threads that search. */
    private final Long2IntOpenHashMap asked = new Long2IntOpenHashMap();

    public PoiLoads(final ServerLevel level) {
        this.level = level;
    }

    /**
     * Before a section of this chunk is looked at by a search through everything within the distance of a place, see {@code PoiAccess}: if the chunk has to come from the disk, all that are missing in the
     * square are read beside each other. The search goes from near to far or has to look at all, so the others are most likely wanted too.
     */
    public void together(final int chunkX, final int chunkZ, final BlockPos center, final int distance) {
        if (distance < 16 || !TOGETHER.on()) {
            return;
        }
        Gate.looksAtPoints();
        final ChunkHolderManager chunks = this.level.moonrise$getChunkTaskScheduler().chunkHolderManager;
        if (chunks.getPoiChunkIfLoaded(chunkX, chunkZ, true) != null) {
            return;
        }
        final List<ChunkPos> missing = new ArrayList<>();
        for (int z = center.getZ() - distance >> 4; z <= center.getZ() + distance >> 4; ++z) {
            for (int x = center.getX() - distance >> 4; x <= center.getX() + distance >> 4; ++x) {
                if (chunks.getPoiChunkIfLoaded(x, z, true) == null) {
                    missing.add(new ChunkPos(x, z));
                }
            }
        }
        if (missing.size() > 1) {
            Gate.outside(weft.area.Cause.POI);
            chunks.weft$loadPoiChunks(missing);
        }
    }

    /**
     * With areas, before a search that can also be made in a later tick: whether something for it still has to come from the disk. Then it is read beside the tick, and nobody stands still for it.
     * Without areas the tick waits as in Paper.
     */
    public boolean comesLater(final BlockPos center, final int distance) {
        if (!Areas.ENABLED || !LATER.on()) {
            return false;
        }
        Gate.looksAtPoints();
        final ChunkHolderManager chunks = this.level.moonrise$getChunkTaskScheduler().chunkHolderManager;
        final int now = MinecraftServer.currentTick;
        List<ChunkPos> unasked = null;
        boolean later = false;
        for (int z = center.getZ() - distance >> 4; z <= center.getZ() + distance >> 4; ++z) { // as in PoiAccess
            for (int x = center.getX() - distance >> 4; x <= center.getX() + distance >> 4; ++x) {
                if (chunks.weft$hasPoiData(x, z)) {
                    continue;
                }
                final int age;
                synchronized (this.asked) {
                    age = now - this.asked.getOrDefault(ChunkPos.pack(x, z), now - KEPT);
                    if (age >= KEPT) {
                        this.asked.put(ChunkPos.pack(x, z), now);
                    }
                }
                if (age >= KEPT) {
                    if (unasked == null) {
                        unasked = new ArrayList<>();
                    }
                    unasked.add(new ChunkPos(x, z));
                } else if (age >= PATIENCE) {
                    continue; // the search waits for it
                }
                later = true;
            }
        }
        if (unasked != null) {
            Gate.outside(weft.area.Cause.POI);
            unasked.forEach(pos -> chunks.weft$readPoiAhead(pos.x(), pos.z()));
            synchronized (this.asked) {
                if (this.asked.size() > MANY_ASKED) {
                    this.asked.values().removeIf(tick -> now - tick >= KEPT);
                }
            }
        }
        return later;
    }
}
