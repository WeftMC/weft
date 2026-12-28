package weft.worldgen.compile;

import java.util.Arrays;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.densityfunction.generator.DistanceToPointFunction;
import org.jspecify.annotations.Nullable;
import weft.worldgen.Octaves;

/**
 * Values of nodes at one place after the other, each computed when it is asked for and then kept until the place changes. For everything that has one value per column, and for single
 * questions of the game. One per thread.
 */
final class Points {

    /** For plain noises that have one value per column: computed as in a volume of the height 0. */
    static final class Shared {

        private final int size;
        private final Octaves.@Nullable Columns[] flat;

        Shared(final java.util.List<Node> nodes) {
            this.size = nodes.size();
            this.flat = new Octaves.Columns[this.size];
            for (final Node n : nodes) {
                if (n.op == Node.Op.NOISE && !n.same && n.flat()) {
                    this.flat[n.id] = ((Node.Source)n.ref).octaves().columns(n.xz, n.y, 0, 1, 1);
                }
            }
        }
    }

    private final Shared shared;
    private final float[] values;
    private final int[] made; // when the value was computed: the number of the column, or of the place if it changes with the height
    private final float[] one = new float[1];
    private int column;
    private int place;
    private int counter;
    private boolean single;
    private int x;
    private int y;
    private int z;
    /** For a world with old chunks around: what they say, for the chunk that is made. */
    net.minecraft.world.level.levelgen.blending.Blender.@Nullable OutputBuffer old;

    Points(final Shared shared) {
        this.shared = shared;
        this.values = new float[shared.size];
        this.made = new int[shared.size];
    }

    /** @param single as {@code sampleValue} computes a noise, not as a volume of one block */
    void move(final int x, final int y, final int z, final boolean single) {
        this.x = x;
        this.z = z;
        this.single = single;
        this.column = this.next();
        this.height(y);
    }

    /** The same column at another height. */
    void height(final int y) {
        this.y = y;
        this.place = this.next();
    }

    private int next() {
        if (this.counter == Integer.MAX_VALUE) {
            Arrays.fill(this.made, 0);
            this.counter = 0;
        }
        return ++this.counter;
    }

    /** The value is already known at this column. */
    void put(final Node n, final float value) {
        this.values[n.id] = value;
        this.made[n.id] = this.column;
    }

    float at(final Node n) {
        if (n.op == Node.Op.CONST) {
            return n.a;
        }
        final int now = n.usesY ? this.place : this.column;
        if (this.made[n.id] == now) {
            return this.values[n.id];
        }
        final float value = this.compute(n);
        this.values[n.id] = value;
        this.made[n.id] = now;
        return value;
    }

    /** Whether the value is above 0. A side of a minimum or maximum that does not matter is not computed. */
    boolean positive(final Node n) {
        return switch (n.op) {
            case MIN -> n.shortcut() ? this.at(n) > 0.0F : this.positive(n.in[0]) && this.positive(n.in[1]);
            case MAX -> n.shortcut() ? this.at(n) > 0.0F : this.positive(n.in[0]) || this.positive(n.in[1]);
            default -> n.hi > 0.0F && (n.lo > 0.0F || this.at(n) > 0.0F);
        };
    }

    private float compute(final Node n) {
        final Node[] in = n.in;
        if (Work.COUNT && n.ref instanceof final Node.Source source) {
            Work.POINTS.add(source.layers());
        }
        return switch (n.op) {
            case CONST -> n.a;
            case GRADIENT -> {
                final Node.Gradient gradient = (Node.Gradient)n.ref;
                yield gradient.at(gradient.axis().choose(this.x, this.y, this.z));
            }
            case NOISE -> this.noise(n);
            case SHIFTED -> {
                final Octaves octaves = ((Node.Source)n.ref).octaves();
                final double atX = this.x * n.xz + this.at(in[0]);
                final double atY = this.y * n.y + this.at(in[1]);
                final double atZ = this.z * n.xz + this.at(in[2]);
                yield atY == 0.0 ? octaves.flat(atX, atZ) : octaves.at(atX, atY, atZ);
            }
            case SHIFT_B -> ((Node.Source)n.ref).octaves().at(this.z * 0.25, this.x * 0.25, 0.0) * 4.0F;
            case ISLANDS -> ((Node.Islands)n.ref).sampler().sampleValue(SamplerContext.EMPTY_UNCACHED, this.x, 0, this.z);
            case OLD_ALPHA -> this.old.getAlpha(this.x, this.z);
            case OLD_OFFSET -> this.old.getOffset(this.x, this.z);
            case POINT -> distance((Node.Point)n.ref, this.x, this.y, this.z);
            case SURFACE -> this.surface(n);
            case INTERPOLATED, BEARD -> throw new IllegalStateException(n.op.toString());
            case MIN -> {
                final float left = this.at(in[0]);
                yield left <= (this.single && n.shortcut() ? n.a : in[1].lo) ? left : Bounds.value(n, left, this.at(in[1]));
            }
            case MAX -> {
                final float left = this.at(in[0]);
                yield left >= (this.single && n.shortcut() ? n.a : in[1].hi) ? left : Bounds.value(n, left, this.at(in[1]));
            }
            case RANGE -> {
                final float value = this.at(in[0]);
                yield this.at(value >= n.a && value < n.b ? in[1] : in[2]);
            }
            case SELECT -> this.at(in[1 + Bounds.select((float[])n.ref, this.at(in[0]))]);
            case LERP -> {
                final float alpha = this.at(in[0]);
                yield alpha == 0.0F ? this.at(in[1]) : alpha == 1.0F ? this.at(in[2]) : Bounds.lerp(alpha, this.at(in[1]), this.at(in[2]));
            }
            case SPLINE -> {
                final float[] coordinates = new float[in.length];
                for (int i = 0; i < in.length; ++i) {
                    coordinates[i] = this.at(in[i]);
                }
                yield ((Spline)n.ref).at(coordinates);
            }
            default -> Bounds.value(n, this.at(in[0]), in.length > 1 ? this.at(in[1]) : 0.0F);
        };
    }

    private float noise(final Node n) {
        final Octaves octaves = ((Node.Source)n.ref).octaves();
        if (this.single || n.same) {
            final double atY = this.y * n.y;
            return atY == 0.0 ? octaves.flat(this.x * n.xz, this.z * n.xz) : octaves.at(this.x * n.xz, atY, this.z * n.xz);
        }
        final Octaves.Columns flat = this.shared.flat[n.id];
        this.one[0] = 0.0F;
        // a noise that has no table here is only asked while the world is loaded
        (flat != null ? flat : octaves.columns(n.xz, n.y, this.y, 1, 1)).add(this.one, 0, this.x, this.z, null, 1.0F);
        return this.one[0];
    }

    /** {@code FindTopSurfaceFunction.Sampler} */
    private float surface(final Node n) {
        final Node.Surface surface = (Node.Surface)n.ref;
        final int lower = surface.lower();
        final int cell = surface.cellHeight();
        final int top = Mth.floor(this.at(n.in[1]) / cell) * cell;
        if (top <= lower) {
            return lower;
        }
        final int y = this.y;
        int found = lower;
        for (int probe = top; probe >= lower; probe -= cell) {
            this.height(probe);
            if (this.positive(n.in[0])) {
                found = probe;
                break;
            }
        }
        this.height(y);
        return found;
    }

    static float distance(final Node.Point point, final int x, final int y, final int z) {
        final DistanceToPointFunction function = point.function();
        return function.metric().compute(function.point().getX() - x, function.point().getY() - (point.sliced() ? point.y() : y), function.point().getZ() - z);
    }
}
