package weft.worldgen.compile;

import org.jspecify.annotations.Nullable;

/**
 * One operation of a density function. The same function used in two places is the same node. Caches, references and slices are gone: they only say when something is computed.
 *
 * <p>{@link #lo} and {@link #hi} are limits that no value of the node passes. They are computed with the operations of the game themselves on the limits of the inputs: rounding never turns
 * the order of two results around, so a limit that is computed the same way holds for the rounded value, without any reserve. Where that is not so, a reserve is added ({@link Bounds}).</p>
 */
final class Node {

    enum Op {
        CONST, // a
        GRADIENT, // ref: Gradient
        NOISE, // ref: Source, at the block times xz and y
        SHIFTED, // ref: Source, in: what is added to x, y, z
        SHIFT_B, // ref: Source, the noise that shifts z
        ISLANDS, // ref: Islands
        OLD_ALPHA, OLD_OFFSET, // what chunks of an older generator around this one say about the height of the ground, see World.blended
        POINT, // ref: Point
        SURFACE, // ref: Surface, in: the density, the upper limit
        INTERPOLATED, // a: size of a cell along x and z, b: along y, xz: DensityFunction.domainAxes of the input, in: what is asked at the corners
        BEARD,
        ADD, SUB, MUL, DIV, MIN, MAX,
        ABS, SQUARE, CUBE, SQRT, NEGATE, SQUEEZE, LOG, SIGN,
        LEAKY, // values below 0 times a
        POW, // in: base, exponent
        ROUND, // ref: the type, in: value, multiple
        CLAMP, // a to b
        RANGE, // in: value, the answer if a <= value < b, the other answer
        SELECT, // ref: the thresholds, in: value, the answers
        LERP, // in: alpha, first, second
        SPLINE // ref: Spline, in: the coordinates
    }

    /** What stands for a noise in these classes. */
    record Source(weft.worldgen.Octaves octaves, int layers) {
    }

    record Gradient(net.minecraft.core.Direction.Axis axis, net.minecraft.world.level.levelgen.densityfunction.TilingMode tiling, int from, int to, float fromValue, float toValue) {

        /** As the samplers of {@code GradientFunction}. */
        float at(final int coordinate) {
            final int range = this.to - this.from;
            final float factor = (this.toValue - this.fromValue) / range;
            return switch (this.tiling) {
                case CLAMP_TO_EDGE -> this.fromValue + (Math.min(Math.max(coordinate, Math.min(this.from, this.to)), Math.max(this.from, this.to)) - this.from) * factor;
                case REPEAT -> this.fromValue + Math.floorMod(coordinate - this.from, range) * factor;
                case MIRRORED_REPEAT -> {
                    final int relative = coordinate - this.from;
                    final int tile = Math.floorDiv(relative, range);
                    final int local = relative - tile * range;
                    yield (tile & 1) == 0 ? this.fromValue + local * factor : this.fromValue + (range - local) * factor;
                }
            };
        }
    }

    record Surface(int lower, int cellHeight) {
    }

    /** The distance to a point, of a block or (sliced) of the place at one height above or below it. */
    record Point(net.minecraft.world.level.levelgen.densityfunction.generator.DistanceToPointFunction function, boolean sliced, int y) {
    }

    record Islands(net.minecraft.world.level.levelgen.densityfunction.DensitySampler sampler) {
    }

    final int id;
    final Op op;
    final Node[] in;
    final float a;
    final float b;
    final double xz;
    final double y;
    final @Nullable Object ref;
    /** It changes along x or z, along y. */
    final boolean usesXz;
    final boolean usesY;
    /** Minecraft gets the same bits whether it asks for one point or for a volume. */
    final boolean same;
    /** There is a noise below it that is only computed where it is wanted, or something else that is not known at once. */
    final boolean open;
    final float lo;
    final float hi;

    Node(final int id, final Op op, final Node[] in, final float a, final float b, final double xz, final double y, final @Nullable Object ref) {
        this.id = id;
        this.op = op;
        this.in = in;
        this.a = a;
        this.b = b;
        this.xz = xz;
        this.y = y;
        this.ref = ref;
        boolean usesXz = false;
        boolean usesY = false;
        boolean same = true;
        boolean open = false;
        for (final Node input : in) {
            usesXz |= input.usesXz;
            usesY |= input.usesY;
            same &= input.same;
            open |= input.open;
        }
        switch (op) {
            case GRADIENT -> {
                usesY = ((Gradient)ref).axis() == net.minecraft.core.Direction.Axis.Y;
                usesXz = !usesY;
            }
            case NOISE -> {
                usesXz = xz != 0.0;
                usesY = y != 0.0;
                same = exact(xz) && exact(y);
                open = usesXz && usesY;
            }
            case SHIFTED -> {
                usesXz = true;
                usesY |= y != 0.0;
                open = usesY;
            }
            case SHIFT_B, ISLANDS, OLD_ALPHA, OLD_OFFSET -> usesXz = true;
            case POINT -> {
                usesXz = true;
                usesY = !((Point)ref).sliced();
            }
            case SURFACE -> usesY = false;
            case INTERPOLATED, BEARD -> {
                same = false;
                open = true;
            }
            case MIN, MAX -> same &= !this.shortcut();
            default -> {
            }
        }
        this.usesXz = usesXz;
        this.usesY = usesY;
        this.same = same;
        this.open = open;
        final float[] limits = Bounds.limits(this);
        if (this.shortcut()) { // then the value may be the left one where the right one would be further
            if (op == Op.MIN) {
                limits[1] = Math.max(limits[1], Math.min(in[0].hi, a));
            } else {
                limits[0] = Math.min(limits[0], Math.max(in[0].lo, a));
            }
        }
        this.lo = limits[0];
        this.hi = limits[1];
        if (!(Math.abs(this.lo) < 1.0E30F && Math.abs(this.hi) < 1.0E30F && this.lo <= this.hi)) {
            throw new Unknown("no limits for " + op);
        }
    }

    /**
     * For a minimum or maximum: asked for one point, Minecraft does not look at the right side if the left one is at the end of the range that the right side says it has (a). Rounding can bring
     * the right side a little over that end, and then a volume gets another value than a point.
     */
    boolean shortcut() {
        return (this.op == Op.MIN || this.op == Op.MAX) && this.b != 0.0F;
    }

    /** Block * scale * frequency is rounded the same way in any order if the scale is a power of two. */
    private static boolean exact(final double scale) {
        return scale == 0.0 || Math.abs(scale) >= 0x1p-20 && Math.abs(scale) <= 0x1p20 && scale == Math.copySign(Math.scalb(1.0, Math.getExponent(scale)), scale);
    }

    boolean constant() {
        return this.op == Op.CONST;
    }

    /** One value per column that is computed for the column alone, not between the corners of a cell. */
    boolean flat() {
        return !this.usesY && this.usesXz && !this.open;
    }

    /** The same everywhere at one height. */
    boolean level() {
        return !this.usesXz && !this.open;
    }

    /** Something that these classes do not know: the world is generated the usual way. */
    static final class Unknown extends RuntimeException {

        Unknown(final String what) {
            super(what, null, false, false);
        }
    }
}
