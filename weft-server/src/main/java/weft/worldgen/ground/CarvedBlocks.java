package weft.worldgen.ground;

import java.util.Arrays;
import net.minecraft.util.Mth;
import net.minecraft.world.level.chunk.CarverOutput;
import net.minecraft.world.level.chunk.CarvingMask;

/** The blocks of one chunk that the carvers want to take away: {@code CarvingMask} with bits per column, which an ellipsoid sets a whole piece of a column at a time. For one thread. */
final class CarvedBlocks implements CarverOutput {

    private final int minX;
    private final int minZ;
    private final double middleX;
    private final double middleZ;
    private final int minGenY;
    private final int minY;
    private final int maxY;
    /** Longs per column. */
    final int words;
    /** Index (x * 16 + z) * {@link #words}, the bit 0 is {@link #minY}. */
    final long[] bits;
    /** A bit per column that has any. */
    final long[] columns = new long[4];
    /** A carver has asked for a block outside. What the game does then is not done here. */
    boolean outside;
    // per height of an ellipsoid, from the top down
    private double[] yd = new double[32];
    private double[] yy = new double[32];

    CarvedBlocks(final int minX, final int minZ, final int minGenY, final int minY, final int maxY) {
        this.minX = minX;
        this.minZ = minZ;
        this.middleX = minX + 8;
        this.middleZ = minZ + 8;
        this.minGenY = minGenY;
        this.minY = minY;
        this.maxY = maxY;
        this.words = Math.max(maxY - minY + 64 >> 6, 1);
        this.bits = new long[256 * this.words];
    }

    boolean isEmpty() {
        return (this.columns[0] | this.columns[1] | this.columns[2] | this.columns[3]) == 0L;
    }

    @Override
    public int minY() {
        return this.minY;
    }

    @Override
    public int maxY() {
        return this.maxY;
    }

    /** For carvers that are not known, and to compare with. */
    @Override
    public void carve(final int x, final int y, final int z) {
        if ((x | z) >> 4 != 0 || y < this.minY || y > this.maxY) {
            this.outside = true;
            return;
        }
        this.set(x << 4 | z, y, y);
    }

    private void set(final int column, final int fromY, final int toY) {
        final int from = fromY - this.minY;
        final int to = toY - this.minY;
        this.columns[column >> 6] |= 1L << column;
        final int base = column * this.words;
        final int first = from >> 6;
        final int last = to >> 6;
        final long low = -1L << from;
        final long high = -1L >>> 63 - (to & 63);
        if (first == last) {
            this.bits[base + first] |= low & high;
            return;
        }
        this.bits[base + first] |= low;
        for (int word = first + 1; word < last; ++word) {
            this.bits[base + word] = -1L;
        }
        this.bits[base + last] |= high;
    }

    /** {@code CarvingMask.applyFilter} */
    void filter(final CarvingMask.Filter filter) {
        Arrays.fill(this.columns, 0L);
        for (int column = 0; column < 256; ++column) {
            boolean any = false;
            for (int word = 0; word < this.words; ++word) {
                final int at = column * this.words + word;
                for (long left = this.bits[at]; left != 0L; left &= left - 1L) {
                    final int bit = Long.numberOfTrailingZeros(left);
                    if (!filter.test(column >> 4, (word << 6) + bit + this.minY, column & 15)) {
                        this.bits[at] ^= 1L << bit;
                    }
                }
                any |= this.bits[at] != 0L;
            }
            if (any) {
                this.columns[column >> 6] |= 1L << column;
            }
        }
    }

    /** Whether anything is carved in the column, x * 16 + z. */
    boolean any(final int column) {
        return (this.columns[column >> 6] >>> column & 1L) != 0L;
    }

    boolean has(final int column, final int y) {
        final int up = y - this.minY;
        return up >= 0 && y <= this.maxY && (this.bits[column * this.words + (up >> 6)] >>> up & 1L) != 0L;
    }

    /** The lowest height down to which the blocks from y on are all carved, or all not, but not below lowest. */
    int sameDownTo(final int column, final int y, final int lowest) {
        if (y < this.minY) {
            return lowest;
        }
        final boolean carved = this.has(column, y);
        if (y > this.maxY) {
            return this.sameBelow(column, this.maxY + 1, lowest, 0L);
        }
        return this.sameBelow(column, y, lowest, carved ? -1L : 0L);
    }

    private int sameBelow(final int column, final int y, final int lowest, final long flip) {
        final int end = Math.max(lowest, this.minY) - this.minY;
        for (int at = y - 1 - this.minY; at >= end; at = (at & ~63) - 1) {
            final long different = (this.bits[column * this.words + (at >> 6)] ^ flip) & -1L >>> 63 - (at & 63);
            if (different != 0L) {
                return Math.max((at & ~63) + 64 - Long.numberOfLeadingZeros(different) + this.minY, lowest);
            }
        }
        return flip == 0L ? lowest : Math.max(lowest, this.minY);
    }

    CarvingMask mask() {
        final CarvingMask mask = new CarvingMask(this.minY, this.maxY);
        for (int column = 0; column < 256; ++column) {
            for (int word = 0; word < this.words; ++word) {
                for (long left = this.bits[column * this.words + word]; left != 0L; left &= left - 1L) {
                    mask.carve(column >> 4, (word << 6) + Long.numberOfTrailingZeros(left) + this.minY, column & 15);
                }
            }
        }
        return mask;
    }

    /** From Paper's mask, which is filtered already. */
    static CarvedBlocks of(final CarvingMask mask, final int minX, final int minZ, final int minGenY) {
        final CarvedBlocks carved = new CarvedBlocks(minX, minZ, minGenY, mask.minY(), mask.maxY());
        for (int column = 0; column < 256; ++column) {
            final CarvingMask.Column of = mask.getColumn(column >> 4, column & 15);
            for (int y = mask.minY(); y <= mask.maxY(); ++y) {
                if (of.isCarved(y)) {
                    carved.set(column, y, y);
                }
            }
        }
        return carved;
    }

    /** What the carvers of a chunk do in this one. */
    void add(final CarverPaths paths) {
        if (paths.count == 0 || !paths.touches(paths.count, this.minX, this.minZ)) {
            return;
        }
        long over = 0L; // tunnels that ended before their branches, and are known to: bits of the last 64
        long whole = 0L;
        for (int tunnel = 0; tunnel < paths.count; ++tunnel) {
            over &= ~(1L << tunnel);
            whole &= ~(1L << tunnel);
            if (!paths.touches(tunnel, this.minX, this.minZ)) {
                continue;
            }
            final int parent = paths.parent[tunnel];
            if (parent >= 0) {
                final long bit = 1L << parent;
                if ((over & bit) == 0L && (whole & bit) == 0L) {
                    if (this.reachesItsEnd(paths, parent)) {
                        whole |= bit;
                    } else {
                        over |= bit;
                    }
                }
                if ((over & bit) != 0L) {
                    continue;
                }
            }
            if (this.tunnel(paths, tunnel)) {
                whole |= 1L << tunnel;
            } else {
                over |= 1L << tunnel;
            }
        }
    }

    private boolean reachesItsEnd(final CarverPaths paths, final int tunnel) {
        final double reach = paths.reach[tunnel];
        for (int i = paths.first[tunnel]; i < paths.first[tunnel + 1]; ++i) {
            if (!this.canReach(paths.at[i * CarverPaths.STRIDE], paths.at[i * CarverPaths.STRIDE + 2], paths.left[i], reach)) {
                return false;
            }
        }
        return true;
    }

    /** {@code WorldCarver.canReach} */
    private boolean canReach(final double x, final double z, final double left, final double reach) {
        final double dx = x - this.middleX;
        final double dz = z - this.middleZ;
        return dx * dx + dz * dz - left * left <= reach * reach;
    }

    /** False if it ended on the way because it was too far from this chunk. */
    private boolean tunnel(final CarverPaths paths, final int tunnel) {
        final double[] at = paths.at;
        final double reach = paths.reach[tunnel];
        for (int i = paths.first[tunnel]; i < paths.first[tunnel + 1]; ++i) {
            final double x = at[i * CarverPaths.STRIDE];
            final double z = at[i * CarverPaths.STRIDE + 2];
            if (!(reach < 0.0) && !this.canReach(x, z, paths.left[i], reach)) {
                return false;
            }
            this.ellipsoid(x, at[i * CarverPaths.STRIDE + 1], z, at[i * CarverPaths.STRIDE + 3], at[i * CarverPaths.STRIDE + 4], paths.floor[tunnel], paths.widths[tunnel]);
        }
        return true;
    }

    /** {@code WorldCarver.carveEllipsoid} */
    private void ellipsoid(final double x, final double y, final double z, final double horizontal, final double vertical, final double floor, final float[] widths) {
        final double away = 16.0 + horizontal * 2.0;
        if (Math.abs(x - this.middleX) > away || Math.abs(z - this.middleZ) > away) {
            return;
        }
        final int fromX = Math.max(Mth.floor(x - horizontal) - this.minX - 1, 0);
        final int toX = Math.min(Mth.floor(x + horizontal) - this.minX, 15);
        final int fromZ = Math.max(Mth.floor(z - horizontal) - this.minZ - 1, 0);
        final int toZ = Math.min(Mth.floor(z + horizontal) - this.minZ, 15);
        if (fromX > toX || fromZ > toZ) {
            return;
        }
        final int below = Math.max(Mth.floor(y - vertical) - 1, this.minY);
        final int top = Math.min(Mth.floor(y + vertical) + 1, this.maxY);
        if (top <= below) {
            return;
        }
        final int count = top - below;
        if (this.yd.length < count) {
            this.yd = new double[count * 2];
            this.yy = new double[count * 2];
        }
        final double[] yd = this.yd;
        final double[] yy = this.yy;
        for (int i = 0; i < count; ++i) {
            yd[i] = (top - i - 0.5 - y) / vertical;
            yy[i] = yd[i] * yd[i];
        }
        int start = 0;
        int end = count;
        if (widths == null && horizontal != 0.0 && Double.isFinite(x + z + horizontal)) { // else a column may be no number away, and has all heights over the floor
            // heights that no column can have: above and below the ellipsoid, or under its floor
            while (start < end && (yd[start] <= floor || yy[start] >= 1.0)) {
                ++start;
            }
            while (end > start && (yd[end - 1] <= floor || yy[end - 1] >= 1.0)) {
                --end;
            }
            if (start == end) {
                return;
            }
        }
        for (int i = fromX; i <= toX; ++i) {
            final double xd = (this.minX + i + 0.5 - x) / horizontal;
            final double xx = xd * xd;
            for (int k = fromZ; k <= toZ; ++k) {
                final double zd = (this.minZ + k + 0.5 - z) / horizontal;
                final double zz = zd * zd;
                if (xx + zz >= 1.0) {
                    continue;
                }
                final int column = i << 4 | k;
                if (widths != null) {
                    this.canyon(column, (xx + zz), top, count, widths);
                    continue;
                }
                // the heights inside are in one piece, because the distance only grows upwards and downwards from the middle
                int high = start;
                while (high < end && (yd[high] <= floor || xx + yy[high] + zz >= 1.0)) {
                    ++high;
                }
                if (high == end) {
                    continue;
                }
                int low = end - 1;
                while (yd[low] <= floor || xx + yy[low] + zz >= 1.0) {
                    --low;
                }
                this.set(column, top - low, top - high);
            }
        }
    }

    private void canyon(final int column, final double away, final int top, final int count, final float[] widths) {
        int high = -1;
        for (int i = 0; i <= count; ++i) {
            if (i < count && !(away * widths[top - i - this.minGenY - 1] + this.yy[i] / 6.0 >= 1.0)) { // CanyonWorldCarver.shouldSkip
                if (high < 0) {
                    high = i;
                }
            } else if (high >= 0) {
                this.set(column, top - i + 1, top - high);
                high = -1;
            }
        }
    }

    /** For checks. */
    boolean same(final CarvedBlocks other) {
        return Arrays.equals(this.bits, other.bits);
    }
}
