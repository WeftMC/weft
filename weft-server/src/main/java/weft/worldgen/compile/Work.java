package weft.worldgen.compile;

import java.util.Arrays;
import net.minecraft.world.level.levelgen.densityfunction.DensityFunction;
import org.jspecify.annotations.Nullable;
import weft.worldgen.Beards;

/**
 * A program at work on one chunk, for one part of its height: which cells are above 0 as a whole, which are not above 0 as a whole, and the values of the blocks of the others.
 *
 * <p>Noise is by far the most expensive part, so it is only computed at corners where the answer depends on it. Each corner has limits for its value, first those that follow from the shape
 * of the ground alone. As long as a cell is undecided, the noises that matter for it are computed at its corners, the cheap ones first, and the limits get closer. A cell whose limits lie on
 * one side of 0 is done, whatever the noises that were left out are. The blocks of a cell that is not decided are computed from exact corners with the operations of Paper.</p>
 */
final class Work {

    /** For counting work: points of noises times their layers, and other steps. Only with -Dweft.gen.count=true. */
    static final boolean COUNT = Boolean.getBoolean("weft.gen.count");
    static final java.util.concurrent.atomic.LongAdder LAYERS = new java.util.concurrent.atomic.LongAdder();
    static final java.util.concurrent.atomic.LongAdder VISITS = new java.util.concurrent.atomic.LongAdder();
    static final java.util.concurrent.atomic.LongAdder ROUNDS = new java.util.concurrent.atomic.LongAdder();
    static final java.util.concurrent.atomic.LongAdder BLOCKS = new java.util.concurrent.atomic.LongAdder();

    static final java.util.concurrent.atomic.LongAdder POINTS = new java.util.concurrent.atomic.LongAdder();
    static final java.util.concurrent.atomic.LongAdder NODES = new java.util.concurrent.atomic.LongAdder();
    static final java.util.concurrent.atomic.LongAdder STEPS = new java.util.concurrent.atomic.LongAdder();
    static final java.util.concurrent.atomic.LongAdder CHUNKS = new java.util.concurrent.atomic.LongAdder();

    static String counts() {
        return "chunks " + CHUNKS + ", layers at corners " + LAYERS + ", at single points " + POINTS + ", visits of columns of corners " + VISITS + ", rounds " + ROUNDS + ", steps from node to node " + STEPS + ", nodes at a height " + NODES + ", cells by block " + BLOCKS;
    }

    final Program program;
    final Program.Slab slab;
    private final int across;
    private final int corners; // corner columns
    private final int roots;
    private final Points points;

    private Rows rows;
    private @Nullable Beards beards;
    private int minX;
    private int minZ;

    // corners: index root * corners + column, then the height
    private final float[][] lo;
    private final float[][] hi;
    private final long[] above;
    private final long[] notAbove;
    private final long[] exact;
    private final float[][] leaves; // leaf * corners + column
    private final long[] known;
    /** For chunks next to this one. */
    private final @Nullable Edges edges;
    private final Edges.Entry[] taken;
    /** Columns of corners where something was found out in this chunk. */
    private boolean[] visited;
    private final Plan.Scratch corner;
    private final long[] signs;
    private final long[] values;
    private final long[] mask = new long[1];
    private final float @Nullable [][] flats; // the values of the table for each corner column

    // cells
    private final Plan.Scratch cell;
    final long[] solid; // per column of cells
    final long[] open;
    /** Cells whose exact density is needed: there may be walls between fluids. */
    final long[] walls;
    private final long[] asked;
    private final int leavesOfCells;

    // blocks
    private final int size;
    private final float[][] block;
    private final int[] kept; // column of cells * 64 + cell: place of its blocks in pool, + 1
    private float[][] pool = new float[0][];
    private int used;

    Work(final Program program, final int slab, final Points points, final @Nullable Edges edges) {
        this.edges = edges;
        this.program = program;
        this.slab = program.slabs[slab];
        this.points = points;
        this.across = program.across;
        this.corners = (this.across + 1) * (this.across + 1);
        this.taken = new Edges.Entry[this.corners];
        this.visited = new boolean[this.corners];
        this.roots = program.corners.roots.length;
        final int perRoot = this.roots * this.corners;
        this.lo = new float[perRoot][64];
        this.hi = new float[perRoot][64];
        this.above = new long[perRoot];
        this.notAbove = new long[perRoot];
        this.exact = new long[perRoot];
        this.signs = new long[perRoot];
        this.values = new long[perRoot];
        this.leaves = new float[program.corners.leaves.length * this.corners][64];
        this.known = new long[this.leaves.length];
        this.flats = new float[this.corners][];
        this.corner = new Plan.Scratch(program.corners);
        for (int n = 0; n < program.corners.nodes.length; ++n) {
            this.corner.lo[n] = this.slab.corner[n] != null ? this.slab.corner[n] : new float[64];
            this.corner.hi[n] = program.corners.nodes[n].open ? new float[64] : this.corner.lo[n];
        }
        for (int n = 0; n < program.corners.nodes.length; ++n) {
            if (this.slab.startLo[n] != null) {
                System.arraycopy(this.slab.startLo[n], 0, this.corner.lo[n], 0, 64);
                System.arraycopy(this.slab.startHi[n], 0, this.corner.hi[n], 0, 64);
            }
        }
        this.corner.connect(program.corners);
        final Plan cells = program.cells;
        this.cell = new Plan.Scratch(cells);
        this.block = new float[cells.nodes.length][];
        this.size = program.cellXz * program.cellXz * program.cellY;
        for (int n = 0; n < cells.nodes.length; ++n) {
            this.cell.lo[n] = this.slab.cellLo[n] != null ? this.slab.cellLo[n] : new float[64];
            this.cell.hi[n] = this.slab.cellHi[n] != null ? this.slab.cellHi[n] : new float[64];
            this.block[n] = new float[this.size];
        }
        this.cell.connect(cells);
        this.leavesOfCells = cells.leaves.length;
        final int columns = this.across * this.across;
        this.solid = new long[columns];
        this.open = new long[columns];
        this.walls = new long[columns];
        this.asked = new long[columns];
        this.kept = new int[columns * 64];
    }

    /** All cells of a column. */
    long all() {
        return (1L << this.slab.cells) - 1L;
    }

    void begin(final int minX, final int minZ, final Rows rows, final @Nullable Beards beards) {
        this.minX = minX;
        this.minZ = minZ;
        this.rows = rows;
        this.beards = beards;
        for (int root = 0; root < this.roots; ++root) {
            final Node node = this.program.corners.roots[root];
            for (int column = 0; column < this.corners; ++column) {
                Arrays.fill(this.lo[root * this.corners + column], node.lo);
                Arrays.fill(this.hi[root * this.corners + column], node.hi);
            }
        }
        Arrays.fill(this.above, 0L);
        Arrays.fill(this.notAbove, 0L);
        Arrays.fill(this.exact, 0L);
        Arrays.fill(this.known, 0L);
        Arrays.fill(this.flats, null);
        Arrays.fill(this.solid, 0L);
        Arrays.fill(this.open, 0L);
        Arrays.fill(this.walls, 0L);
        Arrays.fill(this.kept, 0);
        this.used = 0;
        Arrays.fill(this.taken, null);
        Arrays.fill(this.visited, false);
    }

    // ---- the edges of the chunk

    private boolean edge(final int column) {
        final int x = column % (this.across + 1);
        final int z = column / (this.across + 1);
        return x == 0 || z == 0 || x == this.across || z == this.across;
    }

    /** Takes over what the chunks around this one know already. */
    void take() {
        if (this.edges == null) {
            return;
        }
        final int heights = this.slab.cells + 1;
        for (int column = 0; column < this.corners; ++column) {
            final Edges.Entry entry = this.edge(column)
                ? this.edges.get(this.minX / this.program.cellXz + column % (this.across + 1), this.minZ / this.program.cellXz + column / (this.across + 1)) : null;
            if (entry == null) {
                continue;
            }
            this.taken[column] = entry;
            for (int root = 0; root < this.roots; ++root) {
                final int c = root * this.corners + column;
                this.above[c] = entry.above[root];
                this.notAbove[c] = entry.notAbove[root];
                this.exact[c] = entry.exact[root];
                System.arraycopy(entry.limits, 2 * root * heights, this.lo[c], 0, heights);
                System.arraycopy(entry.limits, (2 * root + 1) * heights, this.hi[c], 0, heights);
            }
            int from = 0;
            for (int leaf = 0; leaf < entry.known.length; ++leaf) {
                final int place = leaf * this.corners + column;
                this.known[place] = entry.known[leaf];
                for (long left = entry.known[leaf]; left != 0L; left &= left - 1L) {
                    this.leaves[place][Long.numberOfTrailingZeros(left)] = entry.values[from++];
                }
            }
        }
    }

    /** Leaves what is known now to the chunks around this one that were not there yet. */
    void share() {
        if (this.edges == null) {
            return;
        }
        for (int column = 0; column < this.corners; ++column) {
            if (!this.edge(column)) {
                continue;
            }
            final Edges.Entry old = this.taken[column];
            final int x = column % (this.across + 1);
            final int z = column / (this.across + 1);
            final boolean four = (x == 0 || x == this.across) && (z == 0 || z == this.across);
            final int uses = (old != null ? old.uses : four ? 4 : 2) - 1;
            final int cornerX = this.minX / this.program.cellXz + x;
            final int cornerZ = this.minZ / this.program.cellXz + z;
            if (uses <= 0) {
                this.edges.remove(cornerX, cornerZ);
            } else if (old != null && !this.visited[column]) {
                old.uses = uses;
            } else if (this.visited[column]) {
                this.edges.put(this.entry(column, cornerX, cornerZ, uses));
            }
        }
    }

    private Edges.Entry entry(final int column, final int cornerX, final int cornerZ, final int uses) {
        final int heights = this.slab.cells + 1;
        final long[] above = new long[this.roots];
        final long[] notAbove = new long[this.roots];
        final long[] exact = new long[this.roots];
        final float[] limits = new float[2 * this.roots * heights];
        for (int root = 0; root < this.roots; ++root) {
            final int c = root * this.corners + column;
            above[root] = this.above[c];
            notAbove[root] = this.notAbove[c];
            exact[root] = this.exact[c];
            System.arraycopy(this.lo[c], 0, limits, 2 * root * heights, heights);
            System.arraycopy(this.hi[c], 0, limits, (2 * root + 1) * heights, heights);
        }
        final long[] known = new long[this.program.corners.leaves.length];
        int count = 0;
        for (int leaf = 0; leaf < known.length; ++leaf) {
            known[leaf] = this.known[leaf * this.corners + column];
            count += Long.bitCount(known[leaf]);
        }
        final float[] values = new float[count];
        int to = 0;
        for (int leaf = 0; leaf < known.length; ++leaf) {
            final float[] from = this.leaves[leaf * this.corners + column];
            for (long left = known[leaf]; left != 0L; left &= left - 1L) {
                values[to++] = from[Long.numberOfTrailingZeros(left)];
            }
        }
        return new Edges.Entry(cornerX, cornerZ, above, notAbove, exact, limits, known, values, uses);
    }

    /** From begin to end. */
    boolean begun() {
        return this.rows != null;
    }

    void end() {
        this.rows = null;
        this.beards = null;
        Arrays.fill(this.flats, null);
    }

    // ---- cells

    /** Finds out which cells of some columns are solid or open as a whole. For the others everything that their signs depend on is known afterwards. */
    void decide(final int fromColumn, final int toColumn, final long cells) {
        for (int column = fromColumn; column < toColumn; ++column) {
            this.asked[column] = cells & ~this.solid[column] & ~this.open[column];
        }
        this.settle(fromColumn, toColumn, !CompiledNoise.CELLS.enabled());
    }

    /** Decides what can be decided about a column without any noise. */
    void peek(final int column) {
        if (!CompiledNoise.CELLS.enabled()) {
            return;
        }
        for (int i = 0; i < 4; ++i) {
            final int corner = this.cornerColumn(column, i);
            final int blockX = this.minX + corner % (this.across + 1) * this.program.cellXz;
            final int blockZ = this.minZ + corner / (this.across + 1) * this.program.cellXz;
            this.load(corner, -1L, blockX, blockZ, 0, this.slab.cells + 1);
            for (int root = 0; root < this.roots; ++root) {
                this.store(root, corner, 0, this.slab.cells + 1);
            }
        }
        this.limits(column, 0, this.slab.cells);
        this.sort(column, this.all());
    }

    /** The cells that are still undecided. */
    private long sort(final int column, final long cells) {
        final int root = this.program.cells.root[0];
        final float[] lo = this.cell.lo[root];
        final float[] hi = this.cell.hi[root];
        for (long left = cells; left != 0L; left &= left - 1L) {
            final int c = Long.numberOfTrailingZeros(left);
            if (lo[c] > 0.0F) {
                this.solid[column] |= left & -left;
            } else if (hi[c] <= 0.0F) {
                this.open[column] |= left & -left;
            }
        }
        return cells & ~this.solid[column] & ~this.open[column];
    }

    /** Makes the exact values of some cells known. */
    void value(final int column, final long cells) {
        this.asked[column] = cells;
    }

    void settleValues() {
        this.settle(0, this.asked.length, true);
    }

    private void settle(final int fromColumn, final int toColumn, final boolean value) {
        boolean patient = !value;
        for (int round = 0; ; ++round) {
            if (round > 100_000) {
                throw new IllegalStateException("a question about the noise has no answer"); // better than a thread that never comes back
            }
            boolean undecided = false;
            boolean wanted = false;
            for (int column = fromColumn; column < toColumn; ++column) {
                long cells = this.asked[column];
                if (cells == 0L) {
                    continue;
                }
                this.limits(column, Long.numberOfTrailingZeros(cells), 64 - Long.numberOfLeadingZeros(cells));
                final Plan plan = this.program.cells;
                final int root = plan.root[0];
                if (!value) {
                    cells = this.sort(column, cells);
                    this.asked[column] = cells;
                    if (cells == 0L) {
                        continue;
                    }
                }
                undecided = true;
                plan.clearWants(this.cell);
                plan.question(this.cell, root, value ? 0L : cells, value ? cells : 0L);
                plan.wants(this.cell, patient);
                for (int l = 0; l < this.leavesOfCells; ++l) {
                    final int n = plan.leaves[l];
                    final long wants = (this.cell.sign[n] | this.cell.value[n]) & this.cell.rest[n];
                    if (wants != 0L) {
                        wanted = true;
                        this.ask(column, this.program.rootOf[l], wants & ~this.cell.value[n], wants & this.cell.value[n]);
                    }
                }
            }
            if (wanted) {
                this.visit();
            } else if (undecided && patient) {
                patient = false;
            } else {
                return;
            }
        }
    }

    /** The limits of all nodes for the cells from..to-1 of a column. */
    private void limits(final int column, final int from, final int to) {
        final Plan plan = this.program.cells;
        final Plan.Scratch s = this.cell;
        for (int n = 0; n < plan.nodes.length; ++n) {
            if (this.slab.block[n] != null) {
                continue;
            }
            final int leaf = plan.leafOf[n];
            if (leaf < 0) {
                plan.compute(s, n, from, to);
                plan.rest(s, n);
            } else if (this.program.rootOf[leaf] >= 0) {
                this.interpolated(column, this.program.rootOf[leaf], s.lo[n], s.hi[n], from, to);
                s.rest[n] = ~this.exactCells(column, this.program.rootOf[leaf]);
            } else {
                this.beard(column, s.lo[n], s.hi[n], from, to);
                s.rest[n] = 0L;
            }
        }
    }

    private int cornerColumn(final int column, final int corner) {
        final int x = column % this.across + (corner & 1);
        final int z = column / this.across + (corner >> 1);
        return z * (this.across + 1) + x;
    }

    private long exactCells(final int column, final int root) {
        final int base = root * this.corners;
        long exact = -1L;
        for (int i = 0; i < 4; ++i) {
            exact &= this.exact[base + this.cornerColumn(column, i)];
        }
        return exact & exact >>> 1;
    }

    /** All that can come out between the eight corners, roundings included. */
    private void interpolated(final int column, final int root, final float[] outLo, final float[] outHi, final int from, final int to) {
        final int base = root * this.corners;
        final int c0 = base + this.cornerColumn(column, 0);
        final int c1 = base + this.cornerColumn(column, 1);
        final int c2 = base + this.cornerColumn(column, 2);
        final int c3 = base + this.cornerColumn(column, 3);
        final float[] l0 = this.lo[c0];
        final float[] l1 = this.lo[c1];
        final float[] l2 = this.lo[c2];
        final float[] l3 = this.lo[c3];
        final float[] h0 = this.hi[c0];
        final float[] h1 = this.hi[c1];
        final float[] h2 = this.hi[c2];
        final float[] h3 = this.hi[c3];
        for (int i = from; i <= to; ++i) {
            outLo[i] = Math.min(Math.min(l0[i], l1[i]), Math.min(l2[i], l3[i]));
            outHi[i] = Math.max(Math.max(h0[i], h1[i]), Math.max(h2[i], h3[i]));
        }
        for (int i = from; i < to; ++i) {
            final float least = Math.min(outLo[i], outLo[i + 1]);
            final float most = Math.max(outHi[i], outHi[i + 1]);
            final float reserve = Bounds.between(least, most, this.program.cellY);
            outLo[i] = least - reserve;
            outHi[i] = most + reserve;
        }
    }

    private void beard(final int column, final float[] outLo, final float[] outHi, final int from, final int to) {
        final int xz = this.program.cellXz;
        final int x = this.minX + column % this.across * xz;
        final int z = this.minZ + column / this.across * xz;
        for (int c = from; c < to; ++c) {
            final int y = this.slab.minY + c * this.program.cellY;
            if (this.beards == null) {
                outLo[c] = 0.0F;
                outHi[c] = 0.0F;
            } else if (!CompiledNoise.BEARDS.enabled()) {
                outLo[c] = -1.0E6F;
                outHi[c] = 1.0E6F;
            } else if (this.beards.limits(x, y, z, x + xz - 1, y + this.program.cellY - 1, z + xz - 1)) {
                outLo[c] = this.beards.low();
                outHi[c] = this.beards.high();
            } else {
                outLo[c] = 0.0F;
                outHi[c] = 0.0F;
            }
        }
    }

    /** What the corners of some cells have to know so that the cells know the sign or the value of an interpolated function. */
    private void ask(final int column, final int root, final long sign, final long value) {
        final int base = root * this.corners;
        long anyAbove = 0L;
        long anyNotAbove = 0L;
        long known = -1L;
        for (int i = 0; i < 4; ++i) {
            final int c = base + this.cornerColumn(column, i);
            anyAbove |= this.above[c];
            anyNotAbove |= this.notAbove[c];
            known &= this.above[c] | this.notAbove[c];
        }
        anyAbove |= anyAbove >>> 1;
        anyNotAbove |= anyNotAbove >>> 1;
        known &= known >>> 1;
        // with both signs around it a cell needs the values, and if the signs did not help too
        final long values = value | sign & (anyAbove & anyNotAbove | known);
        final long signs = sign & ~values;
        for (int i = 0; i < 4; ++i) {
            final int c = base + this.cornerColumn(column, i);
            this.values[c] |= (values | values << 1) & ~this.exact[c];
            this.signs[c] |= (signs | signs << 1) & ~(this.exact[c] | this.above[c] | this.notAbove[c]);
        }
    }

    // ---- corners

    private void visit() {
        for (int column = 0; column < this.corners; ++column) {
            long all = 0L;
            for (int root = 0; root < this.roots; ++root) {
                all |= this.signs[root * this.corners + column] | this.values[root * this.corners + column];
            }
            if (all != 0L) {
                this.visit(column, Long.numberOfTrailingZeros(all), 64 - Long.numberOfLeadingZeros(all));
            }
        }
    }

    /** Answers the questions at one column of corners. */
    private void visit(final int column, final int from, final int to) {
        final Plan plan = this.program.corners;
        final Plan.Scratch s = this.corner;
        final int blockX = this.minX + column % (this.across + 1) * this.program.cellXz;
        final int blockZ = this.minZ + column / (this.across + 1) * this.program.cellXz;
        long users = 0L;
        boolean patient = false;
        for (int root = 0; root < this.roots; ++root) {
            final int c = root * this.corners + column;
            if ((this.signs[c] | this.values[c]) != 0L) {
                users |= 1L << root;
            }
            patient |= this.signs[c] != 0L;
        }
        if (COUNT) {
            VISITS.increment();
        }
        this.visited[column] = true;
        this.load(column, users, blockX, blockZ, from, to);
        if (!CompiledNoise.SHORTCUTS.enabled()) {
            this.everything(column, users, blockX, blockZ, from, to);
        }
        while (true) {
            if (!this.questions(column, users)) { // all answered
                if (patient && this.mixed(column, users)) {
                    patient = false;
                    continue;
                }
                break;
            }
            if (COUNT) {
                ROUNDS.increment();
            }
            plan.wants(s, patient);
            boolean any = false;
            long later = 0L; // here something cheaper is computed first
            plan.clearChanged(s);
            for (final long[] leaves : this.program.classes) {
                long now = 0L;
                for (int w = 0; w < plan.words; ++w) {
                    for (long left = s.asked[w] & leaves[w]; left != 0L; left &= left - 1L) {
                        final int n = w << 6 | Long.numberOfTrailingZeros(left);
                        final long wants = (s.sign[n] | s.value[n]) & s.rest[n] & ~later;
                        if (wants != 0L) {
                            any = true;
                            now |= wants;
                            this.noise(plan.leafOf[n], column, wants, blockX, blockZ);
                        }
                    }
                }
                if (patient) {
                    later |= now;
                }
            }
            if (any) {
                plan.spread(s, users);
            } else if (patient) {
                patient = false;
                this.mixed(column, users);
            } else { // what is not known cannot be known better
                break;
            }
        }
        for (int root = 0; root < this.roots; ++root) {
            if ((users >>> root & 1L) != 0L) {
                this.store(root, column, from, to);
            }
        }
    }

    /** Without shortcuts: all noises, as Paper does it. */
    private void everything(final int column, final long users, final int blockX, final int blockZ, final int from, final int to) {
        final Plan plan = this.program.corners;
        long all = 0L;
        for (int root = 0; root < this.roots; ++root) {
            all |= this.signs[root * this.corners + column] | this.values[root * this.corners + column];
        }
        for (int l = 0; l < plan.leaves.length; ++l) {
            final int n = plan.leaves[l];
            final long wants = all & this.corner.rest[n];
            if ((plan.users[n] & users) != 0L && wants != 0L) {
                this.noise(l, column, wants, blockX, blockZ);
            }
        }
        this.load(column, users, blockX, blockZ, from, to);
    }

    /** Hands the questions that are still open to the roots. False if there are none. */
    private boolean questions(final int column, final long users) {
        final Plan plan = this.program.corners;
        final Plan.Scratch s = this.corner;
        plan.clearWants(s);
        long open = 0L;
        for (long rest = users; rest != 0L; rest &= rest - 1L) {
            final int root = Long.numberOfTrailingZeros(rest);
            final int c = root * this.corners + column;
            final int n = plan.root[root];
            final long sign = Plan.unsigned(this.signs[c], s.lo[n], s.hi[n]);
            final long value = Plan.inexact(this.values[c], s.lo[n], s.hi[n]);
            plan.question(s, n, sign, value);
            open |= sign | value;
        }
        return open != 0L;
    }

    /** Between two corners with different signs is a cell that needs their values. False if there is none. */
    private boolean mixed(final int column, final long users) {
        final Plan plan = this.program.corners;
        boolean any = false;
        for (int root = 0; root < this.roots; ++root) {
            final long signs = this.signs[root * this.corners + column];
            if ((users >>> root & 1L) != 0L && signs != 0L) {
                final float[] lo = this.corner.lo[plan.root[root]];
                final float[] hi = this.corner.hi[plan.root[root]];
                long above = 0L;
                long notAbove = 0L;
                for (long left = signs; left != 0L; left &= left - 1L) {
                    final int i = Long.numberOfTrailingZeros(left);
                    if (lo[i] > 0.0F) {
                        above |= left & -left;
                    } else if (hi[i] <= 0.0F) {
                        notAbove |= left & -left;
                    }
                }
                final long cells = above & notAbove >>> 1 | notAbove & above >>> 1;
                this.values[root * this.corners + column] |= cells | cells << 1;
                any |= cells != 0L;
            }
        }
        return any;
    }

    private void load(final int column, final long users, final int blockX, final int blockZ, final int from, final int to) {
        final Plan plan = this.program.corners;
        final Plan.Scratch s = this.corner;
        float[] flats = this.flats[column];
        if (flats == null && plan.flats.length != 0) {
            flats = this.rows.values(blockX >> 2, blockZ >> 2, this.program.group, this.points);
            this.flats[column] = flats;
        }
        for (int i = 0; i < plan.flats.length; ++i) {
            Arrays.fill(s.lo[plan.flats[i]], from, to, flats[this.program.flatPlaces[i]]);
        }
        plan.startSet(s.next, s);
        for (int l = 0; l < plan.leaves.length; ++l) {
            final int n = plan.leaves[l];
            if ((plan.users[n] & users) != 0L) {
                final long known = this.known[l * this.corners + column];
                final long here = known & (-1L >>> 64 - to) & -1L << from;
                if ((here | s.touched[n]) != 0L) {
                    this.leaf(plan.nodes[n], n, this.leaves[l * this.corners + column], here);
                }
                s.rest[n] = ~here;
            }
        }
        for (int w = 0; w < plan.words; ++w) {
            while (s.next[w] != 0L) {
                final int n = w << 6 | Long.numberOfTrailingZeros(s.next[w]);
                s.next[w] &= s.next[w] - 1L;
                if ((plan.users[n] & users) == 0L || plan.leafOf[n] >= 0) {
                    continue;
                }
                if (plan.byColumn[n]) { // so is all that is above it
                    if (plan.nodes[n].op == Node.Op.POINT) {
                        for (int i = from; i < to; ++i) {
                            s.lo[n][i] = Points.distance((Node.Point)plan.nodes[n].ref, blockX, this.slab.minY + i * this.program.cellY, blockZ);
                        }
                    } else {
                        plan.compute(s, n, from, to);
                    }
                } else { // as before any noise is known, and then only where some is
                    final long old = s.touched[n];
                    if (old != 0L) {
                        final int first = Long.numberOfTrailingZeros(old);
                        final int count = 64 - Long.numberOfLeadingZeros(old) - first;
                        System.arraycopy(this.slab.startLo[n], first, s.lo[n], first, count);
                        System.arraycopy(this.slab.startHi[n], first, s.hi[n], first, count);
                    }
                    this.touched(n, plan.update(s, n, s.touched));
                }
                plan.rest(s, n);
            }
        }
    }

    /** Heights where a node is not what it is without any noise. */
    private void touched(final int n, final long heights) {
        final Plan.Scratch s = this.corner;
        s.touched[n] = heights;
        if (heights != 0L) {
            Plan.add(s.touchedNodes, n);
            this.program.corners.above(s.next, n);
        } else {
            s.touchedNodes[n >> 6] &= ~(1L << n);
        }
    }

    private void leaf(final Node node, final int n, final float[] value, final long here) {
        final float[] lo = this.corner.lo[n];
        final float[] hi = this.corner.hi[n];
        for (long left = this.corner.touched[n] & ~here; left != 0L; left &= left - 1L) {
            final int i = Long.numberOfTrailingZeros(left);
            lo[i] = node.lo;
            hi[i] = node.hi;
        }
        for (long left = here; left != 0L; left &= left - 1L) {
            final int i = Long.numberOfTrailingZeros(left);
            lo[i] = value[i];
            hi[i] = value[i];
        }
        this.touched(n, here);
    }

    private void noise(final int leaf, final int column, final long wants, final int blockX, final int blockZ) {
        final int place = leaf * this.corners + column;
        final int n = this.program.corners.leaves[leaf];
        final Node node = this.program.corners.nodes[n];
        final float[] value = this.leaves[place];
        final Plan plan = this.program.corners;
        final Plan.Scratch s = this.corner;
        final var noise = this.slab.noises[leaf];
        if (noise != null) {
            for (long left = wants; left != 0L; left &= left - 1L) {
                value[Long.numberOfTrailingZeros(left)] = 0.0F;
            }
            this.mask[0] = wants;
            noise.add(value, 0, blockX, blockZ, this.mask, 1.0F);
        } else {
            final float[][] shift = s.inLo[n];
            for (long left = wants; left != 0L; left &= left - 1L) {
                final int i = Long.numberOfTrailingZeros(left);
                final int blockY = this.slab.minY + i * this.program.cellY;
                value[i] = ((Node.Source)node.ref).octaves().at(blockX * node.xz + shift[0][i], blockY * node.y + shift[1][i], blockZ * node.xz + shift[2][i]);
            }
        }
        for (long left = wants; left != 0L; left &= left - 1L) {
            final int i = Long.numberOfTrailingZeros(left);
            s.lo[n][i] = value[i];
            s.hi[n][i] = value[i];
        }
        this.known[place] |= wants;
        s.rest[n] &= ~wants;
        plan.changed(s, n, wants);
        if (COUNT) {
            LAYERS.add((long)Long.bitCount(wants) * ((Node.Source)node.ref).layers());
            this.program.counts[leaf].add((long)Long.bitCount(wants) * ((Node.Source)node.ref).layers());
        }
    }

    private void store(final int root, final int column, final int from, final int to) {
        final int c = root * this.corners + column;
        final int n = this.program.corners.root[root];
        final float[] lo = this.corner.lo[n];
        final float[] hi = this.corner.hi[n];
        System.arraycopy(lo, from, this.lo[c], from, to - from);
        System.arraycopy(hi, from, this.hi[c], from, to - from);
        for (int i = from; i < to; ++i) {
            final long bit = 1L << i;
            if (lo[i] > 0.0F) {
                this.above[c] |= bit;
            } else if (hi[i] <= 0.0F) {
                this.notAbove[c] |= bit;
            }
            if (lo[i] == hi[i]) {
                this.exact[c] |= bit;
            }
        }
        this.signs[c] = 0L;
        this.values[c] = 0L;
    }

    // ---- blocks

    /**
     * The blocks of a cell, column by column: index (z * cellXz + x) * cellY + y. The array is used again for the next cell.
     *
     * @param sign only whether they are above 0 has to be right
     */
    float[] blocks(final int column, final int cell, final boolean sign) {
        if (COUNT) {
            BLOCKS.increment();
        }
        this.limits(column, cell, cell + 1);
        return this.block(this.program.cells.root[0], column, cell, sign);
    }

    private float[] block(final int n, final int column, final int cell, final boolean sign) {
        final Plan plan = this.program.cells;
        final Node node = plan.nodes[n];
        final int[] in = plan.in[n];
        final float[] out = this.block[n];
        final int size = this.size;
        final int cellY = this.program.cellY;
        if (this.slab.block[n] != null) {
            for (int i = 0; i < size; i += cellY) {
                System.arraycopy(this.slab.block[n], cell * cellY, out, i, cellY);
            }
            return out;
        }
        final Plan.Scratch s = this.cell;
        switch (node.op) {
            case INTERPOLATED -> this.interpolate(this.program.rootOf[plan.leafOf[n]], column, cell, (int)node.xz, out);
            case BEARD -> {
                Arrays.fill(out, 0, size, 0.0F);
                this.addBeard(column, cell, out);
            }
            case ADD -> {
                final float[] a = this.block(in[0], column, cell, sign && s.lo[in[1]][cell] == 0.0F && s.hi[in[1]][cell] == 0.0F);
                if (s.lo[in[1]][cell] == 0.0F && s.hi[in[1]][cell] == 0.0F) {
                    return a;
                }
                if (plan.nodes[in[1]].op == Node.Op.BEARD) {
                    System.arraycopy(a, 0, out, 0, size);
                    this.addBeard(column, cell, out);
                } else {
                    final float[] b = this.block(in[1], column, cell, false);
                    for (int i = 0; i < size; ++i) {
                        out[i] = a[i] + b[i];
                    }
                }
            }
            case MIN, MAX -> {
                final boolean min = node.op == Node.Op.MIN;
                final float al = s.lo[in[0]][cell];
                final float ah = s.hi[in[0]][cell];
                final float bl = s.lo[in[1]][cell];
                final float bh = s.hi[in[1]][cell];
                if (sign && (min ? al > 0.0F : ah <= 0.0F) || (min ? bh <= al : bl >= ah)) {
                    return this.block(in[1], column, cell, sign);
                }
                if (sign && (min ? bl > 0.0F : bh <= 0.0F) || (min ? ah <= bl : al >= bh)) {
                    return this.block(in[0], column, cell, sign);
                }
                final float[] a = this.block(in[0], column, cell, sign);
                final float[] b = this.block(in[1], column, cell, sign);
                if (min) {
                    for (int i = 0; i < size; ++i) {
                        out[i] = b[i] < a[i] ? b[i] : a[i];
                    }
                } else {
                    for (int i = 0; i < size; ++i) {
                        out[i] = b[i] > a[i] ? b[i] : a[i];
                    }
                }
            }
            case RANGE -> {
                final float least = s.lo[in[0]][cell];
                final float most = s.hi[in[0]][cell];
                if (least >= node.a && most < node.b) {
                    return this.block(in[1], column, cell, sign);
                }
                if (most < node.a || least >= node.b) {
                    return this.block(in[2], column, cell, sign);
                }
                final float[] a = this.block(in[0], column, cell, false);
                boolean inside = false;
                boolean outside = false;
                for (int i = 0; i < size; ++i) { // the answers may be made from the same nodes, in the arrays of these
                    final boolean here = a[i] >= node.a && a[i] < node.b;
                    out[i] = here ? 1.0F : 0.0F;
                    inside |= here;
                    outside |= !here;
                }
                if (!inside || !outside) {
                    return this.block(in[inside ? 1 : 2], column, cell, sign);
                }
                final float[] b = this.block(in[1], column, cell, sign);
                final float[] c = this.block(in[2], column, cell, sign);
                for (int i = 0; i < size; ++i) {
                    out[i] = out[i] != 0.0F ? b[i] : c[i];
                }
            }
            case SPLINE -> {
                final float[][] a = new float[in.length][];
                for (int k = 0; k < in.length; ++k) {
                    a[k] = this.block(in[k], column, cell, false);
                }
                final float[] coordinates = new float[in.length];
                for (int i = 0; i < size; ++i) {
                    for (int k = 0; k < in.length; ++k) {
                        coordinates[k] = a[k][i];
                    }
                    out[i] = ((Spline)node.ref).at(coordinates);
                }
            }
            default -> {
                final float[][] a = new float[in.length][];
                for (int k = 0; k < in.length; ++k) {
                    a[k] = this.block(in[k], column, cell, false);
                }
                Bounds.compute(node, a, a, out, out, 0, size);
            }
        }
        return out;
    }

    private void addBeard(final int column, final int cell, final float[] out) {
        final int xz = this.program.cellXz;
        final int cellY = this.program.cellY;
        if (this.beards != null) {
            for (int z = 0, at = 0; z < xz; ++z) {
                for (int x = 0; x < xz; ++x, at += cellY) {
                    this.beards.add(out, at, this.minX + column % this.across * xz + x, this.minZ + column / this.across * xz + z, this.slab.minY + cell * cellY, cellY);
                }
            }
        }
    }

    /**
     * {@code PolymorphicUpscaler.fillCell} with three times INTERPOLATE_LINEAR.
     *
     * @param axes along which the function changes. The game asks a function at 0 of the others, that is at a corner
     */
    private void interpolate(final int root, final int column, final int cell, final int axes, final float[] out) {
        if ((this.exactCells(column, root) >>> cell & 1L) == 0L) {
            this.ask(column, root, 0L, 1L << cell);
            this.visit();
        }
        final int base = root * this.corners;
        final float[] c00 = this.lo[base + this.cornerColumn(column, 0)];
        final float[] c10 = this.lo[base + this.cornerColumn(column, 1)];
        final float[] c01 = this.lo[base + this.cornerColumn(column, 2)];
        final float[] c11 = this.lo[base + this.cornerColumn(column, 3)];
        final int xz = this.program.cellXz;
        final int cellY = this.program.cellY;
        final float yPart = 1.0F / cellY;
        if (axes != DensityFunction.ALL_AXES) {
            final boolean alongX = (axes & DensityFunction.AXIS_X) != 0;
            final boolean alongY = (axes & DensityFunction.AXIS_Y) != 0;
            final boolean alongZ = (axes & DensityFunction.AXIS_Z) != 0;
            for (int x = 0; x < xz; ++x) {
                final float x1 = (float)x / xz;
                final float x0 = 1.0F - x1;
                final float v00 = alongX ? x0 * c00[cell] + x1 * c10[cell] : c00[cell];
                final float v01 = alongX ? x0 * c00[cell + 1] + x1 * c10[cell + 1] : c00[cell + 1];
                final float v10 = alongX ? x0 * c01[cell] + x1 * c11[cell] : c01[cell];
                final float v11 = alongX ? x0 * c01[cell + 1] + x1 * c11[cell + 1] : c01[cell + 1];
                for (int z = 0; z < xz; ++z) {
                    final int at = (z * xz + x) * cellY;
                    final float z1 = (float)z / xz;
                    final float z0 = 1.0F - z1;
                    if (!alongY) { // the last axis goes in steps
                        Arrays.fill(out, at, at + cellY, alongZ ? v00 + (v10 - v00) * (1.0F / xz) * z : v00);
                        continue;
                    }
                    final float v0 = alongZ ? z0 * v00 + z1 * v10 : v00;
                    final float step = ((alongZ ? z0 * v01 + z1 * v11 : v01) - v0) * yPart;
                    for (int y = 0; y < cellY; ++y) {
                        out[at + y] = v0 + step * y;
                    }
                }
            }
            return;
        }
        for (int x = 0; x < xz; ++x) {
            final float x1 = (float)x / xz;
            final float x0 = 1.0F - x1;
            final float v00 = x0 * c00[cell] + x1 * c10[cell];
            final float v01 = x0 * c00[cell + 1] + x1 * c10[cell + 1];
            final float v10 = x0 * c01[cell] + x1 * c11[cell];
            final float v11 = x0 * c01[cell + 1] + x1 * c11[cell + 1];
            for (int z = 0; z < xz; ++z) {
                final float z1 = (float)z / xz;
                final float z0 = 1.0F - z1;
                final float v0 = z0 * v00 + z1 * v10;
                final float step = (z0 * v01 + z1 * v11 - v0) * yPart;
                for (int y = 0, at = (z * xz + x) * cellY; y < cellY; ++y) {
                    out[at + y] = v0 + step * y;
                }
            }
        }
    }

    /** One block, x and z from 0 to 15, y from the lowest of this part. The blocks of its cell are kept. */
    float at(final int x, final int y, final int z) {
        final int xz = this.program.cellXz;
        final int cellY = this.program.cellY;
        final int column = z / xz * this.across + x / xz;
        final int cell = y / cellY;
        int place = this.kept[column << 6 | cell];
        if (place == 0) {
            if (this.used == this.pool.length) {
                this.pool = Arrays.copyOf(this.pool, this.used + 16);
                for (int i = this.used; i < this.pool.length; ++i) {
                    this.pool[i] = new float[this.size];
                }
            }
            System.arraycopy(this.blocks(column, cell, false), 0, this.pool[this.used], 0, this.size);
            place = ++this.used;
            this.kept[column << 6 | cell] = place;
        }
        return this.pool[place - 1][(z % xz * xz + x % xz) * cellY + y % cellY];
    }
}
