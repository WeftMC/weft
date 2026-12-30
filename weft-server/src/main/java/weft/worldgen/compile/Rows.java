package weft.worldgen.compile;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.util.Mth;

/**
 * What a world has once per column of 4x4 blocks: climate, the height and shape of the ground, preliminary levels. A chunk asks for the corners of its cells and for the levels around it,
 * neighbour chunks and the biome step ask for the same places again, so the values stay in a table by position. Two chunks that write to the same place of the table at the same time only
 * lose work: a row and its parts do not change after they are made.
 */
final class Rows {

    /** Values that are computed together: everybody who needs one of them needs all. */
    static final class Group {

        final Node[] nodes;

        Group(final Node[] nodes) {
            this.nodes = nodes;
        }

        int place(final Node node) {
            for (int i = 0; i < this.nodes.length; ++i) {
                if (this.nodes[i] == node) {
                    return i;
                }
            }
            return -1;
        }
    }

    record Part(float[] values) {
    }

    static final class Row {

        final int quartX;
        final int quartZ;
        final Part[] parts;

        Row(final int quartX, final int quartZ, final int groups) {
            this.quartX = quartX;
            this.quartZ = quartZ;
            this.parts = new Part[groups];
        }
    }

    /** The groups of a world. A node that several of them need and that is not computed in a moment is a value of the first one, and the others take it from there if it is there. */
    static final class Layout {

        final Group[] groups;
        private final int[][] taken; // for each group: triples of an earlier group, a place in it, and the node

        Layout(final List<List<Node>> wanted) {
            final List<Set<Node>> below = new ArrayList<>();
            for (final List<Node> nodes : wanted) {
                final Set<Node> all = new LinkedHashSet<>();
                final Set<Node> seen = new java.util.HashSet<>();
                nodes.forEach(node -> flatBelow(node, seen, all));
                below.add(all);
            }
            this.groups = new Group[wanted.size()];
            for (int g = 0; g < this.groups.length; ++g) {
                final Set<Node> nodes = new LinkedHashSet<>(wanted.get(g));
                for (int later = g + 1; later < this.groups.length; ++later) {
                    for (final Node node : below.get(g)) {
                        if (below.get(later).contains(node) && switch (node.op) {
                            case NOISE, SHIFTED, SHIFT_B, SPLINE, ISLANDS, SURFACE -> true;
                            default -> wanted.get(later).contains(node);
                        }) {
                            nodes.add(node);
                        }
                    }
                }
                this.groups[g] = new Group(nodes.toArray(new Node[0]));
            }
            this.taken = new int[this.groups.length][];
            for (int g = 0; g < this.groups.length; ++g) {
                final List<Integer> taken = new ArrayList<>();
                for (int other = 0; other < this.groups.length; ++other) {
                    for (int i = 0; other != g && i < this.groups[other].nodes.length; ++i) {
                        if (below.get(g).contains(this.groups[other].nodes[i])) {
                            taken.add(other);
                            taken.add(i);
                        }
                    }
                }
                this.taken[g] = taken.stream().mapToInt(i -> i).toArray();
            }
        }

        private static void flatBelow(final Node node, final Set<Node> seen, final Set<Node> out) {
            if (seen.add(node)) {
                for (final Node input : node.in) {
                    flatBelow(input, seen, out);
                }
                if (node.flat()) {
                    out.add(node);
                }
            }
        }

        Part make(final int group, final Row row, final Points points) {
            points.move(row.quartX << 2, 0, row.quartZ << 2, false);
            final int[] taken = this.taken[group];
            for (int i = 0; i < taken.length; i += 2) {
                final Part part = row.parts[taken[i]];
                if (part != null) {
                    points.put(this.groups[taken[i]].nodes[taken[i + 1]], part.values[taken[i + 1]]);
                }
            }
            final Node[] nodes = this.groups[group].nodes;
            final float[] values = new float[nodes.length];
            for (int i = 0; i < values.length; ++i) {
                values[i] = points.at(nodes[i]);
            }
            return new Part(values);
        }
    }

    private final Layout layout;
    private final Row[] table;
    private final int bits;

    /** @param bits the table has 4^bits places */
    Rows(final Layout layout, final int bits) {
        this.layout = layout;
        this.bits = bits;
        this.table = new Row[1 << 2 * bits];
    }

    Row row(final int quartX, final int quartZ) {
        final int mask = (1 << this.bits) - 1;
        final int place = (quartZ & mask) << this.bits | quartX & mask;
        Row row = this.table[place];
        if (row == null || row.quartX != quartX || row.quartZ != quartZ) {
            row = new Row(quartX, quartZ, this.layout.groups.length);
            this.table[place] = row;
        }
        return row;
    }

    float[] values(final int quartX, final int quartZ, final int group, final Points points) {
        final Row row = this.row(quartX, quartZ);
        Part part = row.parts[group];
        if (part == null) {
            part = this.layout.make(group, row, points);
            row.parts[group] = part;
        }
        return part.values;
    }

    /** {@code Mth.floor} of a value. */
    int floor(final int quartX, final int quartZ, final int group, final int place, final Points points) {
        return Mth.floor(this.values(quartX, quartZ, group, points)[place]);
    }

    void clear() {
        java.util.Arrays.fill(this.table, null);
    }
}
