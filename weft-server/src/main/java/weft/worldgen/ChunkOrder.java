package weft.worldgen;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import weft.Switch;

/**
 * Which chunk is generated next. Paper's queue is first in, first out, and each of the eleven steps of a chunk goes to its end again: so the chunks of the whole view
 * become ready together, late, and chunks a flying player has left behind come before those in front of him. Here every step goes some places further back in the queue for each chunk
 * of distance to the nearest player. Near chunks are finished first, and a chunk far away waits longer, but not for ever.
 *
 * <p>Places are what Paper's queues count: every task of generating, loading, packing and saving takes the next number, and all of them share the threads. So this is no time.</p>
 */
public final class ChunkOrder {

    public static final Switch SWITCH = Switch.of("gen.near", true);
    /** As many as eight busy threads take in two seconds. */
    private static final long PLACES_PER_CHUNK = 4096L;
    private static final double NOBODY = 4.0; // a chunk that no player is near to: a plugin has asked for it, somebody may wait for the answer
    private static final int MARGIN = 17; // chunks around the view that are started for it
    private static final double AHEAD = 40.0; // ticks

    private double[] seen = {}; // main thread: x, z of the last tick and the mean speed, by number of the player
    private volatile int[] centres = {}; // x, z, radius

    /** Main thread, once per tick. */
    public void players(final java.util.List<ServerPlayer> players, final int radius) {
        final int n = players.size();
        if (this.seen.length != n * 4) {
            this.seen = java.util.Arrays.copyOf(this.seen, n * 4);
        }
        final int[] next = new int[n * 6];
        int used = 0;
        for (int i = 0; i < n; ++i) {
            final Vec3 pos = players.get(i).position();
            final int at = i * 4;
            final double dx = pos.x - this.seen[at];
            final double dz = pos.z - this.seen[at + 1];
            this.seen[at] = pos.x;
            this.seen[at + 1] = pos.z;
            final boolean walked = dx * dx + dz * dz < 100.0; // else a teleport or another player
            this.seen[at + 2] = walked ? this.seen[at + 2] * 0.9 + dx * 0.1 : 0.0;
            this.seen[at + 3] = walked ? this.seen[at + 3] * 0.9 + dz * 0.1 : 0.0;
            final int x = (int) Math.floor(pos.x) >> 4;
            final int z = (int) Math.floor(pos.z) >> 4;
            next[used++] = x;
            next[used++] = z;
            next[used++] = radius;
            final int aheadX = (int) Math.floor(pos.x + this.seen[at + 2] * AHEAD) >> 4;
            final int aheadZ = (int) Math.floor(pos.z + this.seen[at + 3] * AHEAD) >> 4;
            if (aheadX != x || aheadZ != z) {
                next[used++] = aheadX;
                next[used++] = aheadZ;
                next[used++] = radius;
            }
        }
        if (!java.util.Arrays.equals(this.centres, 0, this.centres.length, next, 0, used)) {
            this.centres = java.util.Arrays.copyOf(next, used);
        }
    }

    /** Any thread. How many places a step of this chunk goes back. */
    public long later(final int chunkX, final int chunkZ) {
        final int[] centres = this.centres;
        double best = Double.MAX_VALUE;
        for (int i = 0; i < centres.length; i += 3) {
            final double dx = chunkX - centres[i];
            final double dz = chunkZ - centres[i + 1];
            final double distance = dx * dx + dz * dz;
            final double reach = centres[i + 2] * 1.5 + MARGIN;
            if (distance < best && distance <= reach * reach) {
                best = distance;
            }
        }
        final double distance = best == Double.MAX_VALUE ? NOBODY : Math.sqrt(best);
        return (long) (distance * PLACES_PER_CHUNK);
    }
}
