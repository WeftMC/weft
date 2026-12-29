package weft.spawn;

import ca.spottedleaf.moonrise.common.misc.NearbyPlayers;
import com.destroystokyo.paper.event.entity.PlayerNaturallySpawnCreaturesEvent;
import java.util.Arrays;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.chunk.LevelChunk;
import weft.Switch;
import weft.Verify;
import weft.Weft;

/**
 * What the players around it mean for a chunk: whether one is close enough to tick it or to spawn mobs in it, and which mob
 * categories are full. Paper asks every chunk for its players and looks at each of them. Here every player marks
 * the chunks around him, with the same distance expression, and a chunk is one look into a table.
 */
public final class PlayerGrid {

    public static final Switch SWITCH = Switch.of("spawngrid", true);

    /** A player is close enough. */
    public static final long NEAR = 1L;
    /** Some player counts the mobs of this chunk. Without one nothing spawns. */
    static final long COUNTED = 2L;
    /** The first of the bits that say which mob categories are full for one of these players, by ordinal. */
    static final int FULL_SHIFT = 2;

    private static final int GROUP = 32;

    private final boolean withCaps;
    private final ChunkCells cells = new ChunkCells();

    // where the chunks are that collectNear works on
    private final int[] groupX = new int[GROUP];
    private final int[] groupZ = new int[GROUP];

    // Everything that was read from the players for the last build, but not the players: some of them leave before the next one.
    private Entry[] entries = new Entry[0];
    private int count;
    private boolean changed;

    private static final class Entry {
        int nearX, nearZ, nearRadius;
        int countX, countZ, countRadius;
        double x, z, range;
        int full;
    }

    /** @param withCaps also mark which categories are full, otherwise only who is close enough */
    public PlayerGrid(final boolean withCaps) {
        this.withCaps = withCaps;
    }

    /** The marks of a chunk, 0 if there are none. */
    public long marks(final int chunkX, final int chunkZ) {
        return this.cells.get(chunkX, chunkZ);
    }

    /**
     * Adds the chunks that are {@link #NEAR} to the output, in order: ChunkMap.collectSpawningChunks. Works on a group of chunks at a time, so that the
     * processor waits for the memory of the whole group at once.
     *
     * @param paper the same question for Paper's code, only asked in the verify mode
     */
    public void collectNear(final LevelChunk[] chunks, final int size, final List<LevelChunk> output, final Predicate<LevelChunk> paper) {
        for (int from = 0; from < size; from += GROUP) {
            final int count = Math.min(GROUP, size - from);
            for (int i = 0; i < count; ++i) {
                this.groupX[i] = chunks[from + i].locX;
                this.groupZ[i] = chunks[from + i].locZ;
            }
            for (int i = 0; i < count; ++i) {
                final LevelChunk chunk = chunks[from + i];
                final boolean near = (this.marks(this.groupX[i], this.groupZ[i]) & NEAR) != 0L;
                if (Weft.VERIFY) {
                    Verify.check("spawngrid.spawn", near == paper.test(chunk), () -> chunk.getPos().toString());
                }
                if (near) {
                    output.add(chunk);
                }
            }
        }
    }

    /** Reads the players again, and marks the chunks again if one of them changed. Call it whenever they may have changed. */
    public void update(final NearbyPlayers nearbyPlayers) {
        final int before = this.count;
        this.count = 0;
        this.changed = false;
        nearbyPlayers.weft$forEachPlayer(this::read);
        if (!this.changed && this.count == before) {
            return;
        }
        this.cells.clear();
        for (int i = 0; i < this.count; ++i) {
            this.mark(this.entries[i]);
        }
    }

    private void read(final ServerPlayer player, final int nearX, final int nearZ, final int nearRadius, final int countX, final int countZ, final int countRadius) {
        if (this.count == this.entries.length) {
            this.entries = Arrays.copyOf(this.entries, this.count + 16);
            for (int i = this.count; i < this.entries.length; ++i) {
                this.entries[i] = new Entry();
            }
        }
        final Entry entry = this.entries[this.count++];
        final double x = player.getX();
        final double z = player.getZ();
        final double range = this.range(player);
        final int full = this.withCaps ? player.weft$fullCategories : 0;
        if (entry.x == x && entry.z == z && entry.range == range && entry.full == full
            && entry.nearX == nearX && entry.nearZ == nearZ && entry.nearRadius == nearRadius
            && entry.countX == countX && entry.countZ == countZ && entry.countRadius == countRadius) {
            return;
        }
        this.changed = true;
        entry.x = x;
        entry.z = z;
        entry.range = range;
        entry.full = full;
        entry.nearX = nearX;
        entry.nearZ = nearZ;
        entry.nearRadius = nearRadius;
        entry.countX = countX;
        entry.countZ = countZ;
        entry.countRadius = countRadius;
    }

    /** Squared, in blocks. Nothing is closer than 0. */
    private double range(final ServerPlayer player) {
        if (player.isSpectator()) {
            return 0.0;
        }
        // as in ChunkMap.isChunkNearPlayer
        final PlayerNaturallySpawnCreaturesEvent event = player.playerNaturallySpawnedEvent;
        if (event == null || event.isCancelled()) {
            return 0.0;
        }
        return (double)((event.getSpawnRadius() << 4) * (event.getSpawnRadius() << 4));
    }

    private void mark(final Entry entry) {
        for (int chunkZ = entry.nearZ - entry.nearRadius; chunkZ <= entry.nearZ + entry.nearRadius; ++chunkZ) {
            // as in ChunkMap.euclideanDistanceSquared
            final double distanceZ = (double)((chunkZ << 4) + 8) - entry.z;
            for (int chunkX = entry.nearX - entry.nearRadius; chunkX <= entry.nearX + entry.nearRadius; ++chunkX) {
                final double distanceX = (double)((chunkX << 4) + 8) - entry.x;
                if (distanceX * distanceX + distanceZ * distanceZ < entry.range) {
                    this.add(chunkX, chunkZ, NEAR);
                }
            }
        }
        if (this.withCaps) {
            final long marks = COUNTED | (long)entry.full << FULL_SHIFT;
            for (int chunkZ = entry.countZ - entry.countRadius; chunkZ <= entry.countZ + entry.countRadius; ++chunkZ) {
                for (int chunkX = entry.countX - entry.countRadius; chunkX <= entry.countX + entry.countRadius; ++chunkX) {
                    this.add(chunkX, chunkZ, marks);
                }
            }
        }
    }

    private void add(final int chunkX, final int chunkZ, final long marks) {
        final int cell = this.cells.cell(chunkX, chunkZ);
        this.cells.set(cell, this.cells.value(cell) | marks);
    }
}
