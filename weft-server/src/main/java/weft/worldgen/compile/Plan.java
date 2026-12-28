package weft.worldgen.compile;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * How a few functions are computed for a column of up to 64 places above each other: the nodes below them in an order in which inputs come first, and who has to be known for what. A place
 * is a bit of a long.
 *
 * <p>There are two questions about a node: is it above 0 ("sign"), and what is it ("value"). From the limits that are known so far {@link #wants} finds out which noises have to be computed
 * to answer them, from the roots downwards. What is certain is never decided here: that only comes from the limits. So a question too many costs time and nothing else.</p>
 */
final class Plan {

    final Node[] roots;
    final Node[] nodes;
    /** Places in nodes. */
    final int[][] in;
    final int[] root;
    /** Which roots need this node, a bit each. */
    final long[] users;
    /** Nodes that are computed place by place where they are wanted. */
    final int[] leaves;
    final int[] leafOf; // node to its number in leaves, -1 if it is none
    /** Nodes that have one value per column: they come from a table. */
    final int[] flats;
    /** Something in it or below it is another one in each column before any noise is known. */
    final boolean[] byColumn;
    /** Sets of nodes have a bit per node; that many longs. */
    final int words;
    /** Of each node: the nodes that it is an input of. */
    private final long[][] parents;
    /** Those of byColumn that are computed here. */
    private final long[] computedByColumn;
    /** Ask for the second side of a minimum only when the first one is known. */
    private final boolean inTurn;

    Plan(final boolean inTurn, final Node... roots) {
        this.inTurn = inTurn;
        this.roots = roots;
        if (roots.length > 64) {
            throw new Node.Unknown("too many interpolated functions");
        }
        final List<Node> order = new ArrayList<>();
        for (final Node root : roots) {
            collect(root, order);
        }
        this.nodes = order.toArray(new Node[0]);
        this.in = new int[this.nodes.length][];
        this.root = new int[roots.length];
        this.users = new long[this.nodes.length];
        this.leafOf = new int[this.nodes.length];
        Arrays.fill(this.leafOf, -1);
        final List<Integer> leaves = new ArrayList<>();
        final List<Integer> flats = new ArrayList<>();
        for (int n = 0; n < this.nodes.length; ++n) {
            final Node node = this.nodes[n];
            if (node.flat()) {
                flats.add(n);
            } else if (leaf(node)) {
                this.leafOf[n] = leaves.size();
                leaves.add(n);
            }
            this.in[n] = new int[inner(node) ? node.in.length : 0];
            for (int i = 0; i < this.in[n].length; ++i) {
                this.in[n][i] = order.indexOf(node.in[i]);
            }
        }
        for (int r = 0; r < roots.length; ++r) {
            this.root[r] = order.indexOf(roots[r]);
            this.users[this.root[r]] |= 1L << r;
        }
        for (int n = this.nodes.length - 1; n >= 0; --n) {
            for (final int input : this.in[n]) {
                this.users[input] |= this.users[n];
            }
        }
        this.byColumn = new boolean[this.nodes.length];
        for (int n = 0; n < this.nodes.length; ++n) {
            this.byColumn[n] = this.nodes[n].flat() || this.nodes[n].op == Node.Op.POINT;
            for (final int input : this.in[n]) {
                this.byColumn[n] |= this.byColumn[input] && this.leafOf[n] < 0;
            }
        }
        this.words = this.nodes.length + 63 >> 6;
        this.parents = new long[this.nodes.length][this.words];
        this.computedByColumn = new long[this.words];
        for (int n = 0; n < this.nodes.length; ++n) {
            for (final int input : this.in[n]) {
                add(this.parents[input], n);
            }
            if (this.byColumn[n] && !this.nodes[n].flat()) {
                add(this.computedByColumn, n);
            }
        }
        this.leaves = leaves.stream().mapToInt(i -> i).toArray();
        this.flats = flats.stream().mapToInt(i -> i).toArray();
    }

    static void add(final long[] set, final int n) {
        set[n >> 6] |= 1L << n;
    }

    /** The nodes above n that some of the roots use. */
    void above(final long[] set, final int n) {
        final long[] parents = this.parents[n];
        for (int w = n >> 6; w < this.words; ++w) {
            set[w] |= parents[w];
        }
    }

    /** All that is not the same for all columns before any noise is known: what changes from column to column, and what the last visit left. */
    void startSet(final long[] set, final Scratch s) {
        for (int w = 0; w < this.words; ++w) {
            set[w] = this.computedByColumn[w] | s.touchedNodes[w];
        }
    }

    private static void collect(final Node node, final List<Node> order) {
        if (order.contains(node)) {
            return;
        }
        if (inner(node)) {
            for (final Node input : node.in) {
                collect(input, order);
            }
        }
        order.add(node);
    }

    /** The noises inside of a block of cells, or in a plan about cells the interpolated functions and what structures add. */
    private static boolean leaf(final Node node) {
        return node.open && switch (node.op) {
            case NOISE, SHIFTED, INTERPOLATED, BEARD -> true;
            default -> false;
        };
    }

    /** Its inputs belong to the plan. */
    private static boolean inner(final Node node) {
        if (node.flat() || node.level() || node.op == Node.Op.INTERPOLATED) {
            return false;
        }
        if (node.op == Node.Op.SHIFTED) {
            for (final Node input : node.in) {
                if (input.open) {
                    throw new Node.Unknown("a noise that is shifted by a noise that changes with the height");
                }
            }
            return true;
        }
        return true;
    }

    /** What {@link #wants} works on: the limits of each node, and the bits of what is asked. */
    static final class Scratch {

        final float[][] lo;
        final float[][] hi;
        final float[][][] inLo;
        final float[][][] inHi;
        final long[] sign;
        final long[] value;
        /** Something below the node is not known there. */
        final long[] rest;
        /** Heights where it changed in this round. */
        final long[] changed;
        /** Heights where it may be something else than without any noise. */
        final long[] touched;
        /** Sets of nodes: with questions, with something in changed, with something in touched, to compute next. */
        final long[] asked;
        final long[] changedNodes;
        final long[] touchedNodes;
        final long[] next;

        Scratch(final Plan plan) {
            final int n = plan.nodes.length;
            this.lo = new float[n][];
            this.hi = new float[n][];
            this.inLo = new float[n][][];
            this.inHi = new float[n][][];
            this.sign = new long[n];
            this.value = new long[n];
            this.rest = new long[n];
            this.changed = new long[n];
            this.touched = new long[n];
            this.asked = new long[plan.words];
            this.changedNodes = new long[plan.words];
            this.touchedNodes = new long[plan.words];
            this.next = new long[plan.words];
            for (int i = 0; i < n; ++i) {
                this.rest[i] = plan.nodes[i].open ? -1L : 0L;
            }
        }

        /** After all arrays are there. */
        void connect(final Plan plan) {
            for (int i = 0; i < plan.nodes.length; ++i) {
                this.inLo[i] = new float[plan.in[i].length][];
                this.inHi[i] = new float[plan.in[i].length][];
                for (int k = 0; k < plan.in[i].length; ++k) {
                    this.inLo[i][k] = this.lo[plan.in[i][k]];
                    this.inHi[i][k] = this.hi[plan.in[i][k]];
                }
            }
        }
    }

    /** Computes a node that is neither a leaf nor known from before. */
    void compute(final Scratch s, final int n, final int from, final int to) {
        final Node node = this.nodes[n];
        if (Work.COUNT) {
            Work.NODES.add(to - from);
            Work.STEPS.increment();
        }
        if (node.op == Node.Op.SPLINE) {
            this.spline(s, n, from, to);
        } else {
            Bounds.compute(node, s.inLo[n], s.inHi[n], s.lo[n], s.hi[n], from, to);
        }
    }

    private void spline(final Scratch s, final int n, final int from, final int to) {
        final Node node = this.nodes[n];
        final float[][] lo = s.inLo[n];
        final float[][] hi = s.inHi[n];
        final float[] coordinates = new float[lo.length];
        for (int i = from; i < to; ++i) {
            boolean known = true;
            for (int k = 0; k < coordinates.length; ++k) {
                coordinates[k] = lo[k][i];
                known &= lo[k][i] == hi[k][i];
            }
            if (known) {
                final float value = ((Spline)node.ref).at(coordinates);
                s.lo[n][i] = value;
                s.hi[n][i] = value;
            } else {
                s.lo[n][i] = node.lo;
                s.hi[n][i] = node.hi;
            }
        }
    }

    void clearWants(final Scratch s) {
        for (int w = 0; w < this.words; ++w) {
            for (long left = s.asked[w]; left != 0L; left &= left - 1L) {
                final int n = w << 6 | Long.numberOfTrailingZeros(left);
                s.sign[n] = 0L;
                s.value[n] = 0L;
            }
            s.asked[w] = 0L;
        }
    }

    void clearChanged(final Scratch s) {
        for (int w = 0; w < this.words; ++w) {
            for (long left = s.changedNodes[w]; left != 0L; left &= left - 1L) {
                s.changed[w << 6 | Long.numberOfTrailingZeros(left)] = 0L;
            }
            s.changedNodes[w] = 0L;
        }
    }

    /** A question to a root. */
    void question(final Scratch s, final int n, final long sign, final long value) {
        if ((sign | value) != 0L) {
            s.sign[n] |= sign;
            s.value[n] |= value;
            add(s.asked, n);
        }
    }

    /** A leaf has new values at these heights. */
    void changed(final Scratch s, final int n, final long heights) {
        s.changed[n] = heights;
        s.touched[n] |= heights;
        add(s.changedNodes, n);
        add(s.touchedNodes, n);
        this.above(s.next, n);
    }

    /** Computes all again that is above changed leaves and that some of the roots use. */
    void spread(final Scratch s, final long users) {
        for (int w = 0; w < this.words; ++w) {
            while (s.next[w] != 0L) {
                final int n = w << 6 | Long.numberOfTrailingZeros(s.next[w]);
                s.next[w] &= s.next[w] - 1L;
                if ((this.users[n] & users) != 0L) {
                    this.changed(s, n, this.update(s, n, s.changed));
                    this.rest(s, n);
                }
            }
        }
    }

    /**
     * From the questions at the roots (in sign and value) to those at the leaves.
     *
     * @param patient ask first for what alone may be enough: a maximum for its first input. If then nothing is wanted although something is not known, ask again without patience
     */
    void wants(final Scratch s, final boolean patient) {
        for (int w = this.words - 1; w >= 0; --w) {
            for (long left = s.asked[w]; left != 0L; ) { // inputs have lower numbers
                final int bit = 63 - Long.numberOfLeadingZeros(left);
                this.wants(s, w << 6 | bit, patient);
                left = s.asked[w] & (1L << bit) - 1L;
            }
        }
    }

    private void wants(final Scratch s, final int n, final boolean patient) {
        if (this.nodes[n].open && this.leafOf[n] < 0) {
            long sign = s.sign[n];
            long value = s.value[n];
            if (Work.COUNT) {
                Work.STEPS.increment();
            }
            final float[] lo = s.lo[n];
            final float[] hi = s.hi[n];
            sign = unsigned(sign, lo, hi);
            value = inexact(value, lo, hi);
            if ((sign | value) != 0L) {
                this.pass(s, n, sign & ~value, value, patient);
                for (final int input : this.in[n]) {
                    if ((s.sign[input] | s.value[input]) != 0L) {
                        add(s.asked, input);
                    }
                }
            }
        }
    }

    /** Those of the heights where the limits do not tell whether it is above 0. */
    static long unsigned(long heights, final float[] lo, final float[] hi) {
        for (long left = heights; left != 0L; left &= left - 1L) {
            final int i = Long.numberOfTrailingZeros(left);
            if (lo[i] > 0.0F || hi[i] <= 0.0F) {
                heights &= ~(left & -left);
            }
        }
        return heights;
    }

    /** Those of the heights where the value is not known. */
    static long inexact(long heights, final float[] lo, final float[] hi) {
        for (long left = heights; left != 0L; left &= left - 1L) {
            final int i = Long.numberOfTrailingZeros(left);
            if (lo[i] == hi[i]) {
                heights &= ~(left & -left);
            }
        }
        return heights;
    }

    private void pass(final Scratch s, final int n, final long sign, final long value, final boolean patient) {
        final Node node = this.nodes[n];
        final int[] in = this.in[n];
        final int a = in[0];
        final long both = sign | value;
        switch (node.op) {
            case LEAKY, CUBE, SQUEEZE, SQRT, SIGN -> {
                s.sign[a] |= sign;
                s.value[a] |= value;
            }
            case CLAMP -> {
                if (node.a <= 0.0F && node.b > 0.0F) {
                    s.sign[a] |= sign;
                    s.value[a] |= value;
                } else {
                    s.value[a] |= both;
                }
            }
            case MUL -> {
                final int b = in[1];
                if (this.nodes[b].lo > 0.0F) {
                    s.sign[a] |= sign;
                    s.value[a] |= value;
                    s.value[b] |= value;
                } else {
                    s.value[a] |= both;
                    s.value[b] |= both;
                }
            }
            case ADD, SUB -> {
                final int b = in[1];
                long alone = 0L;
                if (sign != 0L && this.nodes[b].op == Node.Op.BEARD) {
                    for (long left = sign; left != 0L; left &= left - 1L) {
                        final int i = Long.numberOfTrailingZeros(left);
                        if (s.lo[b][i] == 0.0F && s.hi[b][i] == 0.0F) {
                            alone |= left & -left;
                        }
                    }
                }
                s.sign[a] |= alone;
                s.value[a] |= both & ~alone;
                s.value[b] |= both & ~alone;
            }
            case MIN, MAX -> {
                final int b = in[1];
                final boolean min = node.op == Node.Op.MIN;
                long signA = 0L;
                long signB = 0L;
                for (long left = sign; left != 0L; left &= left - 1L) {
                    final int i = Long.numberOfTrailingZeros(left);
                    final long bit = left & -left;
                    // a side whose sign cannot decide it is out
                    if (min ? s.lo[a][i] > 0.0F : s.hi[a][i] <= 0.0F) {
                        signB |= bit;
                    } else if (min ? s.lo[b][i] > 0.0F : s.hi[b][i] <= 0.0F) {
                        signA |= bit;
                    } else {
                        signA |= bit;
                        signB |= bit;
                    }
                }
                long valueA = 0L;
                long valueB = 0L;
                for (long left = value; left != 0L; left &= left - 1L) {
                    final int i = Long.numberOfTrailingZeros(left);
                    final long bit = left & -left;
                    if (min ? s.hi[a][i] <= s.lo[b][i] : s.lo[a][i] >= s.hi[b][i]) {
                        valueA |= bit;
                    } else if (min ? s.hi[b][i] <= s.lo[a][i] : s.lo[b][i] >= s.hi[a][i]) {
                        valueB |= bit;
                    } else {
                        valueA |= bit;
                        valueB |= bit;
                    }
                }
                if (patient && (!min || this.inTurn)) {
                    // most corners below the surface are solid: there all of a minimum is above 0 and both sides are needed, while one side of a maximum may be enough
                    signB &= ~(signA & s.rest[a]);
                    valueB &= ~(valueA & s.rest[a]);
                }
                s.sign[a] |= signA;
                s.sign[b] |= signB;
                s.value[a] |= valueA;
                s.value[b] |= valueB;
            }
            case RANGE -> {
                for (long left = both; left != 0L; left &= left - 1L) {
                    final int i = Long.numberOfTrailingZeros(left);
                    final long bit = left & -left;
                    final float least = s.lo[a][i];
                    final float most = s.hi[a][i];
                    if (least >= node.a && most < node.b) {
                        this.ask(s, in[1], bit, value);
                    } else if (most < node.a || least >= node.b) {
                        this.ask(s, in[2], bit, value);
                    } else if ((s.rest[a] & bit) != 0L) {
                        s.value[a] |= bit;
                    } else { // it changes within the cell
                        this.ask(s, in[1], bit, value);
                        this.ask(s, in[2], bit, value);
                    }
                }
            }
            case SELECT -> {
                final float[] thresholds = (float[])node.ref;
                for (long left = both; left != 0L; left &= left - 1L) {
                    final int i = Long.numberOfTrailingZeros(left);
                    final long bit = left & -left;
                    final int first = Bounds.select(thresholds, s.lo[a][i]);
                    final int last = Bounds.select(thresholds, s.hi[a][i]);
                    if (first != last && (s.rest[a] & bit) != 0L) {
                        s.value[a] |= bit;
                    } else {
                        for (int k = first; k <= last; ++k) {
                            this.ask(s, in[k + 1], bit, value);
                        }
                    }
                }
            }
            case LERP -> {
                for (long left = both; left != 0L; left &= left - 1L) {
                    final int i = Long.numberOfTrailingZeros(left);
                    final long bit = left & -left;
                    final float alpha = s.lo[a][i];
                    if (alpha != s.hi[a][i] && (s.rest[a] & bit) != 0L) {
                        s.value[a] |= bit;
                    } else if (alpha == s.hi[a][i] && (alpha == 0.0F || alpha == 1.0F)) {
                        this.ask(s, in[alpha == 0.0F ? 1 : 2], bit, value);
                    } else {
                        s.value[in[1]] |= bit;
                        s.value[in[2]] |= bit;
                    }
                }
            }
            default -> {
                for (final int input : in) {
                    s.value[input] |= both;
                }
            }
        }
    }

    private void ask(final Scratch s, final int n, final long bit, final long value) {
        if ((value & bit) != 0L) {
            s.value[n] |= bit;
        } else {
            s.sign[n] |= bit;
        }
    }

    /** Computes a node again where its inputs changed. */
    long update(final Scratch s, final int n, final long[] inputs) {
        long changed = 0L;
        for (final int input : this.in[n]) {
            changed |= inputs[input];
        }
        if (changed != 0L) {
            this.compute(s, n, Long.numberOfTrailingZeros(changed), 64 - Long.numberOfLeadingZeros(changed));
        }
        return changed;
    }

    /** rest of a node from that of its inputs. */
    void rest(final Scratch s, final int n) {
        long rest = 0L;
        for (final int input : this.in[n]) {
            rest |= s.rest[input];
        }
        s.rest[n] = rest;
    }
}
