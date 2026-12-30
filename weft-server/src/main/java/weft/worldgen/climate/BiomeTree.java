package weft.worldgen.climate;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import net.minecraft.world.level.biome.Climate;

/**
 * The entries of a list of climates ({@code Climate.RTree}) for faster searches with the same answer. That is, whatever the form of the tree: the entry that this thread found last if no
 * other is nearer, else the first of the nearest ones in the order in which Paper walks its tree. So here every entry knows its place in that order, and the tree may have another form:
 * two children per node, in one array in the order of the walk.
 *
 * <p>Entries with the same range of depth are one group and lie together. In a column of the world all but the depth is the same, so the nearest entry of a group is the same for all
 * heights: one search per group and column instead of one per cell. Read-only.</p>
 */
public final class BiomeTree {

    /** More groups than this are not searched by column. */
    static final int MOST_GROUPS = 16;
    /** Numbers up to this size have squares whose sum fits in a long. */
    private static final long MOST = 100_000_000L;
    private static final int SIZE = 12;

    /** Places of the entries in Paper's order. */
    private final int entries;
    final int groups;
    final int[] minDepth;
    final int[] maxDepth;
    private final int[] start; // first node of a group, and one more
    // per node: ranges of temperature, humidity, continentalness, erosion, weirdness, depth; square of the least offset; the node after all below this one; the first entry below; the entry or -1
    private final int[] box;
    private final long[] base;
    private final int[] skip;
    private final int[] low;
    private final int[] entry;
    private final int[] nodeOf; // the node of an entry
    private int nodes;

    /** @param spaces the seven ranges of each entry in Paper's order. Null if there are numbers that are too large. */
    public static @Nullable BiomeTree of(final List<Climate.Parameter[]> spaces) {
        for (final Climate.Parameter[] space : spaces) {
            if (space.length != 7) {
                return null;
            }
            for (final Climate.Parameter range : space) {
                if (range.min() < -MOST || range.max() > MOST || range.min() > range.max()) {
                    return null;
                }
            }
        }
        return new BiomeTree(spaces);
    }

    private BiomeTree(final List<Climate.Parameter[]> spaces) {
        this.entries = spaces.size();
        final Map<Climate.Parameter, List<Integer>> groups = new LinkedHashMap<>();
        for (int i = 0; i < this.entries; ++i) {
            groups.computeIfAbsent(spaces.get(i)[4], depth -> new ArrayList<>()).add(i);
        }
        this.groups = groups.size();
        this.minDepth = new int[this.groups];
        this.maxDepth = new int[this.groups];
        this.start = new int[this.groups + 1];
        final int size = 2 * this.entries - this.groups;
        this.box = new int[size * SIZE];
        this.base = new long[size];
        this.skip = new int[size];
        this.low = new int[size];
        this.entry = new int[size];
        this.nodeOf = new int[this.entries];
        int group = 0;
        for (final Map.Entry<Climate.Parameter, List<Integer>> each : groups.entrySet()) {
            this.minDepth[group] = (int)each.getKey().min();
            this.maxDepth[group] = (int)each.getKey().max();
            this.start[group++] = this.nodes;
            this.build(spaces, each.getValue().stream().mapToInt(Integer::intValue).toArray());
        }
        this.start[group] = this.nodes;
    }

    private static final int[] ORDER = {0, 1, 2, 3, 5, 4}; // depth last

    private void build(final List<Climate.Parameter[]> spaces, final int[] of) {
        final int node = this.nodes++;
        final long[] min = new long[7];
        final long[] max = new long[7];
        Arrays.fill(min, Long.MAX_VALUE);
        Arrays.fill(max, Long.MIN_VALUE);
        int first = Integer.MAX_VALUE;
        long base = Long.MAX_VALUE;
        for (final int i : of) {
            final Climate.Parameter[] space = spaces.get(i);
            for (int d = 0; d < 7; ++d) {
                min[d] = Math.min(min[d], space[d].min());
                max[d] = Math.max(max[d], space[d].max());
            }
            final long offset = space[6].distance(0L);
            base = Math.min(base, offset * offset);
            first = Math.min(first, i);
        }
        for (int d = 0; d < 6; ++d) {
            this.box[node * SIZE + 2 * d] = (int)min[ORDER[d]];
            this.box[node * SIZE + 2 * d + 1] = (int)max[ORDER[d]];
        }
        this.base[node] = base;
        this.low[node] = first;
        this.entry[node] = -1;
        if (of.length == 1) {
            this.entry[node] = first;
            this.nodeOf[first] = node;
        } else {
            // two halves along the direction that makes the smallest boxes
            int[] best = of;
            long least = Long.MAX_VALUE;
            for (int d = 0; d < 7; ++d) {
                final long[] keys = new long[of.length];
                for (int i = 0; i < keys.length; ++i) {
                    keys[i] = spaces.get(of[i])[d].min() + spaces.get(of[i])[d].max() << 32 | of[i];
                }
                Arrays.sort(keys);
                final int[] sorted = new int[keys.length];
                for (int i = 0; i < keys.length; ++i) {
                    sorted[i] = (int)keys[i];
                }
                final long cost = cost(spaces, sorted, 0, of.length / 2) + cost(spaces, sorted, of.length / 2, of.length);
                if (cost < least) {
                    least = cost;
                    best = sorted;
                }
            }
            this.build(spaces, Arrays.copyOfRange(best, 0, of.length / 2));
            this.build(spaces, Arrays.copyOfRange(best, of.length / 2, of.length));
        }
        this.skip[node] = this.nodes;
    }

    private static long cost(final List<Climate.Parameter[]> spaces, final int[] of, final int from, final int to) {
        long cost = 0L;
        for (int d = 0; d < 7; ++d) {
            long min = Long.MAX_VALUE;
            long max = Long.MIN_VALUE;
            for (int i = from; i < to; ++i) {
                min = Math.min(min, spaces.get(of[i])[d].min());
                max = Math.max(max, spaces.get(of[i])[d].max());
            }
            cost += max - min;
        }
        return cost;
    }

    /** Whether the distances to this place can be computed here. */
    static boolean fits(final long value) {
        return value >= -MOST && value <= MOST;
    }

    static boolean fits(final Climate.TargetPoint at) {
        return fits(at.temperature()) && fits(at.humidity()) && fits(at.continentalness()) && fits(at.erosion()) && fits(at.depth()) && fits(at.weirdness());
    }

    /** The square of the distance to a range, whose upper end does not belong to it: {@code Climate.Parameter.distance}. */
    static long square(final int min, final int max, final int at) {
        final long away = Math.max(Math.max(min - at, at - max + 1), 0);
        return away * away;
    }

    private long distance(final int node, final int t, final int h, final int c, final int e, final int w, final int d) {
        final int i = node * SIZE;
        return this.flat(node, t, h, c, e, w) + square(this.box[i + 10], this.box[i + 11], d);
    }

    /** The same without the depth. */
    private long flat(final int node, final int t, final int h, final int c, final int e, final int w) {
        final int[] box = this.box;
        final int i = node * SIZE;
        return this.base[node] + square(box[i], box[i + 1], t) + square(box[i + 2], box[i + 3], h) + square(box[i + 4], box[i + 5], c)
            + square(box[i + 6], box[i + 7], e) + square(box[i + 8], box[i + 9], w);
    }

    long flatDistanceOf(final int entry, final int t, final int h, final int c, final int e, final int w) {
        return this.flat(this.nodeOf[entry], t, h, c, e, w);
    }

    long distanceOf(final int entry, final int t, final int h, final int c, final int e, final int w, final int d) {
        return this.distance(this.nodeOf[entry], t, h, c, e, w, d);
    }

    /** An entry that is near, but perhaps not the nearest: always down into the nearer half. */
    private int near(int node, final int t, final int h, final int c, final int e, final int w, final int d) {
        while (this.entry[node] < 0) {
            final int one = node + 1;
            final int two = this.skip[one];
            node = this.distance(two, t, h, c, e, w, d) < this.distance(one, t, h, c, e, w, d) ? two : one;
        }
        return this.entry[node];
    }

    /** What {@code RTree.findNearest} finds, by place. @param last the entry found last, or -1 */
    public int nearest(final int last, final Climate.TargetPoint at) {
        final int t = (int)at.temperature();
        final int h = (int)at.humidity();
        final int c = (int)at.continentalness();
        final int e = (int)at.erosion();
        final int w = (int)at.weirdness();
        final int d = (int)at.depth();
        long best = Long.MAX_VALUE;
        if (last >= 0) {
            best = this.distanceOf(last, t, h, c, e, w, d);
            if (best == 0L) {
                return last; // nothing is nearer
            }
            --best; // only what is nearer counts
        }
        int found = Integer.MAX_VALUE;
        for (int group = 0; group < this.groups; ++group) {
            final int from = this.start[group];
            if (this.distance(from, t, h, c, e, w, d) > best) {
                continue;
            }
            final int near = this.near(from, t, h, c, e, w, d);
            final long distance = this.distanceOf(near, t, h, c, e, w, d);
            if (distance < best || distance == best && near < found) {
                best = distance;
                found = near;
            }
            for (int node = from, end = this.start[group + 1]; node < end; ) {
                final long there = this.distance(node, t, h, c, e, w, d);
                if (there > best || there == best && this.low[node] >= found) {
                    node = this.skip[node];
                    continue;
                }
                if (this.entry[node] >= 0) {
                    best = there;
                    found = this.entry[node];
                }
                ++node;
            }
        }
        return found == Integer.MAX_VALUE ? last : found;
    }

    /**
     * The nearest entry of a group without regard to the depth, the first one if several are equally near: its place, or if there are several {@code -1 - place}.
     *
     * @param guess an entry of the group that may be near, or -1
     */
    int nearestOf(final int group, final int guess, final int t, final int h, final int c, final int e, final int w) {
        final int d = this.minDepth[group];
        final int from = this.start[group];
        int found = guess;
        long best = guess < 0 ? Long.MAX_VALUE : this.flatDistanceOf(guess, t, h, c, e, w);
        if (best != 0L) {
            final int near = this.near(from, t, h, c, e, w, d);
            final long distance = this.flatDistanceOf(near, t, h, c, e, w);
            if (distance < best) {
                best = distance;
                found = near;
            }
        }
        boolean several = false;
        for (int node = from, end = this.start[group + 1]; node < end; ) {
            final long there = this.flat(node, t, h, c, e, w);
            if (there > best) {
                node = this.skip[node];
                continue;
            }
            final int entry = this.entry[node];
            if (entry >= 0) {
                if (there < best) {
                    best = there;
                    found = entry;
                    several = false;
                } else if (entry != found) {
                    several = true;
                    found = Math.min(found, entry);
                }
            }
            ++node;
        }
        return several ? -1 - found : found;
    }
}
