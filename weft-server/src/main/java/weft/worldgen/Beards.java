package weft.worldgen;

import org.jspecify.annotations.Nullable;
import net.minecraft.world.level.levelgen.Beardifier;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.TerrainAdjustment;
import net.minecraft.world.level.levelgen.structure.pools.JigsawJunction;
import weft.Switch;
import weft.Verify;
import weft.Weft;

/**
 * What the structures around a chunk add to the density of its blocks: {@code Beardifier}, by column and with questions about whole boxes. For one chunk and one thread.
 *
 * <p>The same terms are added up in the same order, pieces first, then junctions. A piece that is too far away adds exactly 0 there, so it is left out. All distances are whole numbers, so
 * the terms come from tables.</p>
 */
public final class Beards {

    public static final Switch SWITCH = Switch.of("gen.beard", true);

    /** Numbers per piece or junction. */
    private static final int SIZE = 14;
    private static final int KIND = 0, MIN_X = 1, MIN_Z = 2, MAX_X = 3, MAX_Z = 4, GROUND = 5, MIN_Y = 6, MAX_Y = 7;
    /** The first and the last block that it changes: least x, y, z, greatest x, y, z. */
    private static final int REACH = 8;
    private static final int BURY = 0, THIN = 1, BOX = 2, ENCAPSULATE = 3, JUNCTION = 4;

    private final Beardifier beard;
    private final int[] items;
    // the items near the 4x4 columns that were asked for last
    private final int[] near;
    private int nearby;
    private int nearX;
    private int nearZ = 1; // no such place: these are multiples of 4
    private float[] sum = new float[0];
    private float low;
    private float high;

    private Beards(final Beardifier beard) {
        this.beard = beard;
        final BoundingBox all = beard.weft$box();
        final Beardifier.Rigid[] pieces = beard.weft$pieces();
        final JigsawJunction[] junctions = beard.weft$junctions();
        final int[] items = new int[(pieces.length + junctions.length) * SIZE];
        int at = 0;
        if (all != null) {
            for (final Beardifier.Rigid piece : pieces) {
                if (piece.terrainAdjustment() != TerrainAdjustment.NONE) {
                    final BoundingBox box = piece.box();
                    final int ground = box.minY() + piece.groundLevelDelta();
                    items[at + KIND] = switch (piece.terrainAdjustment()) {
                        case NONE, BURY -> BURY;
                        case BEARD_THIN -> THIN;
                        case BEARD_BOX -> BOX;
                        case ENCAPSULATE -> ENCAPSULATE;
                    };
                    items[at + MIN_X] = box.minX();
                    items[at + MIN_Z] = box.minZ();
                    items[at + MAX_X] = box.maxX();
                    items[at + MAX_Z] = box.maxZ();
                    items[at + GROUND] = ground;
                    items[at + MIN_Y] = box.minY();
                    items[at + MAX_Y] = box.maxY();
                    final int aside = items[at + KIND] == BURY ? 5 : 11;
                    final int from = switch (items[at + KIND]) {
                        case THIN -> ground - 12;
                        case ENCAPSULATE -> box.minY() - 11;
                        default -> ground - 11;
                    };
                    final int to = (items[at + KIND] == THIN || items[at + KIND] == BURY ? ground : box.maxY()) + 11;
                    at = reach(items, at, all, box.minX() - aside, from, box.minZ() - aside, box.maxX() + aside, to, box.maxZ() + aside);
                }
            }
            for (final JigsawJunction junction : junctions) {
                final int x = junction.getSourceX();
                final int y = junction.getSourceGroundY();
                final int z = junction.getSourceZ();
                items[at + KIND] = JUNCTION;
                items[at + MIN_X] = x;
                items[at + MIN_Z] = z;
                items[at + MAX_X] = x;
                items[at + MAX_Z] = z;
                items[at + GROUND] = y;
                items[at + MIN_Y] = y;
                items[at + MAX_Y] = y;
                at = reach(items, at, all, x - 12, y - 12, z - 12, x + 11, y + 11, z + 11);
            }
        }
        this.items = java.util.Arrays.copyOf(items, at);
        this.near = new int[at / SIZE];
    }

    /** Paper gives 0 outside of the box around all pieces. Returns the place for the next item. */
    private static int reach(final int[] items, final int at, final BoundingBox all, final int minX, final int minY, final int minZ, final int maxX, final int maxY, final int maxZ) {
        items[at + REACH] = Math.max(minX, all.minX());
        items[at + REACH + 1] = Math.max(minY, all.minY());
        items[at + REACH + 2] = Math.max(minZ, all.minZ());
        items[at + REACH + 3] = Math.min(maxX, all.maxX());
        items[at + REACH + 4] = Math.min(maxY, all.maxY());
        items[at + REACH + 5] = Math.min(maxZ, all.maxZ());
        return items[at + REACH] <= items[at + REACH + 3] && items[at + REACH + 1] <= items[at + REACH + 4] && items[at + REACH + 2] <= items[at + REACH + 5] ? at + SIZE : at;
    }

    /** Null if nothing is near: then it is 0 at every block. */
    public static @Nullable Beards of(final Beardifier beard) {
        if (beard == Beardifier.EMPTY) {
            return null;
        }
        final Beards beards = new Beards(beard);
        return beards.items.length == 0 && SWITCH.enabled() ? null : beards;
    }

    // ---- tables

    /** For THIN: |x|, |z| from 0 to 12, y from -12 to 11; times 0.8. */
    private static final float[] THIN_BEARD = new float[13 * 13 * 24];
    /** For JUNCTION, the same times 0.4. */
    private static final float[] JUNCTION_BEARD = new float[13 * 13 * 24];
    /** By the square of the distance times 4. */
    private static final float[] BURY_BEARD = new float[145];
    private static final float[] ENCAPSULATE_BEARD = new float[145];
    /** Per least |x| and |z| of a box and its lowest y + 19: the most that a beard before its weight adds and takes away in 8 layers. */
    private static final float[] MOST_UP = new float[13 * 13 * 31];
    private static final float[] MOST_DOWN = new float[13 * 13 * 31];
    /** e ^ (-i / 16), which the kernel of the beards does not exceed at a squared distance of i. */
    private static final float[] FADE = new float[12 * 12 * 3 + 1];

    static {
        final float[] beard = new float[13 * 13 * 24];
        for (int x = 0; x <= 12; ++x) {
            for (int z = 0; z <= 12; ++z) {
                for (int y = -12; y < 12; ++y) {
                    final int i = (x * 13 + z) * 24 + y + 12;
                    beard[i] = Beardifier.weft$beard(-x, y, -z, y);
                    THIN_BEARD[i] = beard[i] * 0.8F;
                    JUNCTION_BEARD[i] = beard[i] * 0.4F;
                }
            }
        }
        for (int i = 0; i <= 144; ++i) {
            BURY_BEARD[i] = Beardifier.weft$bury(i / 4.0F);
            ENCAPSULATE_BEARD[i] = BURY_BEARD[i] * 0.8F;
        }
        for (int x = 12; x >= 0; --x) {
            for (int z = 12; z >= 0; --z) {
                for (int from = -19; from < 12; ++from) {
                    final int right = ((x + 1) * 13 + z) * 31 + from + 19;
                    final int below = (x * 13 + z + 1) * 31 + from + 19;
                    float up = Math.max(x == 12 ? 0.0F : MOST_UP[right], z == 12 ? 0.0F : MOST_UP[below]);
                    float down = Math.max(x == 12 ? 0.0F : MOST_DOWN[right], z == 12 ? 0.0F : MOST_DOWN[below]);
                    for (int y = Math.max(-12, from); y < Math.min(12, from + 8); ++y) {
                        up = Math.max(up, beard[(x * 13 + z) * 24 + y + 12]);
                        down = Math.max(down, -beard[(x * 13 + z) * 24 + y + 12]);
                    }
                    MOST_UP[(x * 13 + z) * 31 + from + 19] = up;
                    MOST_DOWN[(x * 13 + z) * 31 + from + 19] = down;
                }
            }
        }
        for (int i = 0; i < FADE.length; ++i) {
            FADE[i] = (float)Math.exp(-i / 16.0) * 1.00001F;
        }
    }

    // ---- questions

    /** The items that reach some of these columns, in their order. */
    private int near(final int minX, final int minZ, final int maxX, final int maxZ) {
        if (minX >> 2 == maxX >> 2 && minZ >> 2 == maxZ >> 2 && this.nearX == (minX & -4) && this.nearZ == (minZ & -4)) {
            return this.nearby;
        }
        final int fromX = minX & -4;
        final int fromZ = minZ & -4;
        final int toX = maxX | 3;
        final int toZ = maxZ | 3;
        final int[] items = this.items;
        int count = 0;
        for (int at = 0; at < items.length; at += SIZE) {
            if (toX >= items[at + REACH] && fromX <= items[at + REACH + 3] && toZ >= items[at + REACH + 2] && fromZ <= items[at + REACH + 5]) {
                this.near[count++] = at;
            }
        }
        this.nearby = count;
        this.nearX = fromX;
        this.nearZ = toX - fromX == 3 && toZ - fromZ == 3 ? fromZ : 1;
        return count;
    }

    /** False only if the value is 0 at all blocks from one corner to the other, both included. */
    public boolean reaches(final int minX, final int minY, final int minZ, final int maxX, final int maxY, final int maxZ) {
        if (!SWITCH.on()) {
            return this.beard.weft$reaches(minX, minY, minZ, maxX, maxY, maxZ);
        }
        final int[] items = this.items;
        for (int n = 0, count = this.near(minX, minZ, maxX, maxZ); n < count; ++n) {
            final int at = this.near[n];
            if (maxX >= items[at + REACH] && minX <= items[at + REACH + 3] && maxZ >= items[at + REACH + 2] && minZ <= items[at + REACH + 5] && maxY >= items[at + REACH + 1] && minY <= items[at + REACH + 4]) {
                return true;
            }
        }
        return false;
    }

    /**
     * Like {@link #reaches}, and after it {@link #low} and {@link #high} hold for all blocks of the box. The rounding of the sum is in them.
     */
    public boolean limits(final int minX, final int minY, final int minZ, final int maxX, final int maxY, final int maxZ) {
        if (maxY - minY > 7) { // the tables are for 8 layers
            boolean some = this.limits(minX, minY, minZ, maxX, minY + 7, maxZ);
            final float low = this.low;
            final float high = this.high;
            some |= this.limits(minX, minY + 8, minZ, maxX, maxY, maxZ);
            this.low = Math.min(low, this.low);
            this.high = Math.max(high, this.high);
            return some;
        }
        float low = 0.0F;
        float high = 0.0F;
        boolean some = false;
        final int[] items = this.items;
        for (int n = 0, count = this.near(minX, minZ, maxX, maxZ); n < count; ++n) {
            final int at = this.near[n];
            if (maxX < items[at + REACH] || minX > items[at + REACH + 3] || maxZ < items[at + REACH + 2] || minZ > items[at + REACH + 5] || maxY < items[at + REACH + 1] || minY > items[at + REACH + 4]) {
                continue;
            }
            some = true;
            // the least distances
            final int dx = Math.max(0, Math.max(items[at + MIN_X] - maxX, minX - items[at + MAX_X]));
            final int dz = Math.max(0, Math.max(items[at + MIN_Z] - maxZ, minZ - items[at + MAX_Z]));
            final int ground = items[at + GROUND];
            switch (items[at + KIND]) {
                case THIN, JUNCTION -> {
                    final int from = minY - ground;
                    if (from >= -19) {
                        final float weight = items[at + KIND] == THIN ? 0.8F : 0.4F;
                        low -= MOST_DOWN[(dx * 13 + dz) * 31 + from + 19] * weight;
                        high += MOST_UP[(dx * 13 + dz) * 31 + from + 19] * weight;
                    }
                }
                case BOX -> {
                    // half the square root of 2, a little more because of the fast root, times 0.8; up below the ground and down above it
                    final int dy = Math.max(0, Math.max(ground - maxY, minY - items[at + MAX_Y]));
                    final float most = 0.58F * FADE[dx * dx + dz * dz + dy * dy];
                    low -= maxY >= ground ? most : 0.0F;
                    high += minY < ground ? most : 0.0F;
                }
                case BURY -> {
                    final int dy = Math.max(0, Math.max(ground - maxY, minY - ground));
                    high += BURY_BEARD[Math.min(144, (dx * dx + dz * dz) * 4 + dy * dy)];
                }
                case ENCAPSULATE -> {
                    final int dy = Math.max(0, Math.max(items[at + MIN_Y] - maxY, minY - items[at + MAX_Y]));
                    high += ENCAPSULATE_BEARD[Math.min(144, dx * dx + dz * dz + dy * dy)];
                    // the greatest distances; only for boxes that the box around all pieces does not cut
                    if (minX >= items[at + REACH] && maxX <= items[at + REACH + 3] && minZ >= items[at + REACH + 2] && maxZ <= items[at + REACH + 5] && minY >= items[at + REACH + 1] && maxY <= items[at + REACH + 4]) {
                        final int farX = Math.max(0, Math.max(items[at + MIN_X] - minX, maxX - items[at + MAX_X]));
                        final int farZ = Math.max(0, Math.max(items[at + MIN_Z] - minZ, maxZ - items[at + MAX_Z]));
                        final int farY = Math.max(0, Math.max(items[at + MIN_Y] - minY, maxY - items[at + MAX_Y]));
                        low += ENCAPSULATE_BEARD[Math.min(144, farX * farX + farZ * farZ + farY * farY)];
                    }
                }
                default -> throw new IllegalStateException();
            }
        }
        final float rounding = (high - low) * 1.0E-4F + (some ? 1.0E-5F : 0.0F) + Math.abs(low) * 1.0E-4F;
        this.low = low - rounding;
        this.high = high + rounding;
        return some;
    }

    public float low() {
        return this.low;
    }

    public float high() {
        return this.high;
    }

    /** {@code Beardifier.sampleValue} */
    public float at(final int blockX, final int blockY, final int blockZ) {
        if (!SWITCH.on()) {
            return this.beard.weft$at(blockX, blockY, blockZ);
        }
        this.sum(blockX, blockZ, blockY, 1);
        return this.sum[0];
    }

    /** Adds the values of count blocks, from minBlockY upwards, to out: {@code out[from + i] = out[from + i] + beard}, where the sign of a 0 may stay. */
    public void add(final float[] out, final int from, final int blockX, final int blockZ, final int minBlockY, final int count) {
        if (!SWITCH.on()) {
            for (int i = 0; i < count; ++i) {
                out[from + i] += this.beard.weft$at(blockX, minBlockY + i, blockZ);
            }
        } else if (this.sum(blockX, blockZ, minBlockY, count)) {
            final float[] sum = this.sum;
            for (int i = 0; i < count; ++i) {
                out[from + i] += sum[i];
            }
        }
    }

    /** The sum of all items for the blocks of a column, into the first places of sum. False if all are 0. */
    private boolean sum(final int x, final int z, final int minY, final int count) {
        if (this.sum.length < count) {
            this.sum = new float[count];
        }
        final float[] sum = this.sum;
        java.util.Arrays.fill(sum, 0, count, 0.0F);
        final int[] items = this.items;
        boolean some = false;
        for (int n = 0, nearby = this.near(x, z, x, z); n < nearby; ++n) {
            final int at = this.near[n];
            final int from = Math.max(0, items[at + REACH + 1] - minY);
            final int to = Math.min(count, items[at + REACH + 4] + 1 - minY);
            if (from >= to || x < items[at + REACH] || x > items[at + REACH + 3] || z < items[at + REACH + 2] || z > items[at + REACH + 5]) {
                continue;
            }
            some = true;
            final int dx = Math.max(items[at + MIN_X] - x, x - items[at + MAX_X]);
            final int dz = Math.max(items[at + MIN_Z] - z, z - items[at + MAX_Z]);
            final int ground = items[at + GROUND] - minY;
            final int bottom = items[at + MIN_Y] - minY;
            final int top = items[at + MAX_Y] - minY;
            switch (items[at + KIND]) {
                case THIN -> add(sum, THIN_BEARD, (Math.max(0, dx) * 13 + Math.max(0, dz)) * 24 + 12 - ground, from, to);
                case JUNCTION -> add(sum, JUNCTION_BEARD, (dx * 13 + dz) * 24 + 12 - ground, from, to); // these are |x| and |z|
                case BOX -> {
                    for (int y = from; y < to; ++y) {
                        sum[y] += Beardifier.weft$beard(Math.max(0, dx), Math.max(0, Math.max(ground - y, y - top)), Math.max(0, dz), y - ground) * 0.8F;
                    }
                }
                case BURY -> {
                    final int aside = (square(dx) + square(dz)) * 4;
                    for (int y = from; y < to; ++y) {
                        sum[y] += BURY_BEARD[Math.min(144, aside + (y - ground) * (y - ground))];
                    }
                }
                case ENCAPSULATE -> {
                    final int aside = square(dx) + square(dz);
                    for (int y = from; y < to; ++y) {
                        sum[y] += ENCAPSULATE_BEARD[Math.min(144, aside + square(Math.max(bottom - y, y - top)))];
                    }
                }
                default -> throw new IllegalStateException();
            }
        }
        if (Weft.VERIFY) {
            boolean same = true;
            for (int i = 0; i < count; ++i) {
                same &= sum[i] == this.beard.weft$at(x, minY + i, z);
            }
            Verify.check("gen.beard", same, () -> "at " + x + " " + minY + " " + z);
        }
        return some;
    }

    private static int square(final int distance) {
        return distance <= 0 ? 0 : distance * distance;
    }

    private static void add(final float[] sum, final float[] beard, final int at, final int from, final int to) {
        for (int y = from; y < to; ++y) {
            sum[y] += beard[at + y];
        }
    }
}
