package weft.worldgen.compile;

import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;
import weft.worldgen.Octaves;

/**
 * One density function that is asked for the blocks of chunks: a plan for the corners of the cells, with everything that is interpolated, and a plan for the cells and their blocks, with what
 * is done with the interpolated values. Made once per world.
 */
final class Program {

    /** Cells above each other for which one long is enough: a cell needs the corner above it too. */
    private static final int MOST_CELLS = 63;

    final Plan corners;
    final Plan cells;
    /** For each leaf of the plan of the cells: which root of the corners it is, or -1 for what structures add. */
    final int[] rootOf;
    final int cellXz;
    final int cellY;
    /** Cells along x and z in a chunk. */
    final int across;
    /** The leaves of the corners in sets of about the same cost, the cheap ones first. */
    final long[][] classes;
    final Slab[] slabs;
    /** For counting work, per leaf of the corners. */
    final java.util.concurrent.atomic.LongAdder[] counts;
    /** Nodes of the corners that come from the table of the columns, and where they are there. */
    final int group;
    int[] flatPlaces = new int[0];

    /** A part of the height of the world. */
    static final class Slab {

        final int minY;
        final int cells;
        /** Values of the nodes that only depend on the height, at the corners. Null for all others. */
        final float[] @Nullable [] corner;
        /** The lowest and highest of them in each cell. */
        final float[] @Nullable [] cellLo;
        final float[] @Nullable [] cellHi;
        /** At each block. */
        final float[] @Nullable [] block;
        final Octaves.@Nullable Columns[] noises;
        /** The limits of the nodes at the corners before any noise is known, for those that are the same in all columns then. */
        final float[] @Nullable [] startLo;
        final float[] @Nullable [] startHi;

        private Slab(final Program program, final int minY, final int cells, final Points points) {
            this.minY = minY;
            this.cells = cells;
            this.corner = new float[program.corners.nodes.length][];
            for (int n = 0; n < this.corner.length; ++n) {
                if (program.corners.nodes[n].level()) {
                    this.corner[n] = values(program.corners.nodes[n], minY, program.cellY, cells + 1, points);
                }
            }
            final int nodes = program.cells.nodes.length;
            this.cellLo = new float[nodes][];
            this.cellHi = new float[nodes][];
            this.block = new float[nodes][];
            for (int n = 0; n < nodes; ++n) {
                if (program.cells.nodes[n].level()) {
                    this.block[n] = values(program.cells.nodes[n], minY, 1, cells * program.cellY, points);
                    this.cellLo[n] = new float[64];
                    this.cellHi[n] = new float[64];
                    for (int c = 0; c < cells; ++c) {
                        float lo = this.block[n][c * program.cellY];
                        float hi = lo;
                        for (int y = 1; y < program.cellY; ++y) {
                            lo = Math.min(lo, this.block[n][c * program.cellY + y]);
                            hi = Math.max(hi, this.block[n][c * program.cellY + y]);
                        }
                        this.cellLo[n][c] = lo;
                        this.cellHi[n][c] = hi;
                    }
                }
            }
            this.noises = new Octaves.Columns[program.corners.leaves.length];
            for (int l = 0; l < this.noises.length; ++l) {
                final Node node = program.corners.nodes[program.corners.leaves[l]];
                if (node.op == Node.Op.NOISE) {
                    this.noises[l] = ((Node.Source)node.ref).octaves().columns(node.xz, node.y, minY, program.cellY, cells + 1);
                }
            }
            final Plan plan = program.corners;
            this.startLo = new float[plan.nodes.length][];
            this.startHi = new float[plan.nodes.length][];
            final Plan.Scratch s = new Plan.Scratch(plan);
            for (int n = 0; n < plan.nodes.length; ++n) {
                s.lo[n] = this.corner[n] != null ? this.corner[n] : new float[64];
                s.hi[n] = plan.nodes[n].open ? new float[64] : s.lo[n];
            }
            s.connect(plan);
            for (int n = 0; n < plan.nodes.length; ++n) {
                if (this.corner[n] == null && !plan.byColumn[n]) {
                    if (plan.leafOf[n] >= 0) {
                        java.util.Arrays.fill(s.lo[n], plan.nodes[n].lo);
                        java.util.Arrays.fill(s.hi[n], plan.nodes[n].hi);
                    } else {
                        plan.compute(s, n, 0, cells + 1);
                    }
                    this.startLo[n] = s.lo[n];
                    this.startHi[n] = s.hi[n];
                }
            }
        }

        private static float[] values(final Node node, final int minY, final int step, final int count, final Points points) {
            final float[] values = new float[Math.max(64, count)];
            for (int i = 0; i < count; ++i) {
                points.move(0, minY + i * step, 0, false);
                values[i] = points.at(node);
            }
            return values;
        }
    }

    /** @param group the group of the table of the columns that has the flat nodes; they are added to flats */
    Program(final Node root, final int minY, final int height, final int group, final List<Node> flats, final Points points) {
        this.cells = new Plan(true, root);
        final List<Node> inputs = new ArrayList<>();
        int cellXz = 0;
        int cellY = 0;
        this.rootOf = new int[this.cells.leaves.length];
        for (int l = 0; l < this.rootOf.length; ++l) {
            final Node leaf = this.cells.nodes[this.cells.leaves[l]];
            if (leaf.op == Node.Op.BEARD) {
                this.rootOf[l] = -1;
                continue;
            }
            if (leaf.op != Node.Op.INTERPOLATED) {
                throw new Node.Unknown("a noise at each block");
            }
            if (cellXz != 0 && (cellXz != (int)leaf.a || cellY != (int)leaf.b)) {
                throw new Node.Unknown("cells of several sizes");
            }
            cellXz = (int)leaf.a;
            cellY = (int)leaf.b;
            if (!inputs.contains(leaf.in[0])) {
                inputs.add(leaf.in[0]);
            }
            this.rootOf[l] = inputs.indexOf(leaf.in[0]);
        }
        for (final Node node : this.cells.nodes) {
            if (node.usesXz && !node.open) {
                throw new Node.Unknown("something at each block");
            }
        }
        if (cellXz != 4 && cellXz != 8 && cellXz != 16 || cellY < 2 || cellY > 64 || Math.floorMod(minY, cellY) != 0 || height % cellY != 0 || height <= 0) {
            throw new Node.Unknown("cells of " + cellXz + "x" + cellY);
        }
        this.cellXz = cellXz;
        this.cellY = cellY;
        this.across = 16 / cellXz;
        this.corners = new Plan(false, inputs.toArray(new Node[0]));
        final java.util.SortedMap<Integer, long[]> classes = new java.util.TreeMap<>();
        for (int l = 0; l < this.corners.leaves.length; ++l) {
            final Node leaf = this.corners.nodes[this.corners.leaves[l]];
            if (leaf.op != Node.Op.NOISE && leaf.op != Node.Op.SHIFTED) {
                throw new Node.Unknown("cells in cells");
            }
            final int layers = ((Node.Source)leaf.ref).layers();
            Plan.add(classes.computeIfAbsent(layers <= 6 ? 0 : layers <= 14 ? 1 : 2, key -> new long[this.corners.words]), this.corners.leaves[l]);
        }
        this.counts = java.util.stream.Stream.generate(java.util.concurrent.atomic.LongAdder::new).limit(this.corners.leaves.length).toArray(java.util.concurrent.atomic.LongAdder[]::new);
        this.classes = classes.values().toArray(new long[0][]);
        this.group = group;
        for (final int n : this.corners.flats) {
            if (!flats.contains(this.corners.nodes[n])) {
                flats.add(this.corners.nodes[n]);
            }
        }
        final int all = height / cellY;
        this.slabs = new Slab[(all + MOST_CELLS - 1) / MOST_CELLS];
        for (int s = 0; s < this.slabs.length; ++s) {
            this.slabs[s] = new Slab(this, minY + s * MOST_CELLS * cellY, Math.min(MOST_CELLS, all - s * MOST_CELLS), points);
        }
    }

    String counts() {
        final StringBuilder text = new StringBuilder();
        for (int l = 0; l < this.counts.length; ++l) {
            final Node node = this.corners.nodes[this.corners.leaves[l]];
            text.append(node.id).append(node.op == Node.Op.NOISE ? " noise " : " shifted ").append(node.xz).append('/').append(node.y).append(" of ").append(((Node.Source)node.ref).layers()).append(": ").append(this.counts[l]).append(", ");
        }
        return text.toString();
    }

    /** After the table of the columns is laid out. */
    void place(final Rows.Layout layout) {
        this.flatPlaces = new int[this.corners.flats.length];
        for (int i = 0; i < this.flatPlaces.length; ++i) {
            this.flatPlaces[i] = layout.groups[this.group].place(this.corners.nodes[this.corners.flats[i]]);
        }
    }
}
