package weft.worldgen.compile;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.util.CubicSpline;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.densityfunction.DensityFunction;
import net.minecraft.world.level.levelgen.densityfunction.DensityFunctions;
import net.minecraft.world.level.levelgen.densityfunction.DensitySampler;
import net.minecraft.world.level.levelgen.densityfunction.DfRewriteRule;
import net.minecraft.world.level.levelgen.densityfunction.TracyProfiledFunction;
import net.minecraft.world.level.levelgen.densityfunction.generator.ConstantFunction;
import net.minecraft.world.level.levelgen.densityfunction.generator.DistanceToPointFunction;
import net.minecraft.world.level.levelgen.densityfunction.generator.EndIslandFunction;
import net.minecraft.world.level.levelgen.densityfunction.generator.GradientFunction;
import net.minecraft.world.level.levelgen.densityfunction.generator.NoiseFunction;
import net.minecraft.world.level.levelgen.densityfunction.generator.ShiftNoiseFunction;
import net.minecraft.world.level.levelgen.densityfunction.generator.SimpleDensityFunction;
import net.minecraft.world.level.levelgen.densityfunction.op.BinaryFunction;
import net.minecraft.world.level.levelgen.densityfunction.op.BlendDensityFunction;
import net.minecraft.world.level.levelgen.densityfunction.op.CacheFunction;
import net.minecraft.world.level.levelgen.densityfunction.op.ClampFunction;
import net.minecraft.world.level.levelgen.densityfunction.op.FindTopSurfaceFunction;
import net.minecraft.world.level.levelgen.densityfunction.op.IntervalSelectFunction;
import net.minecraft.world.level.levelgen.densityfunction.op.LerpFunction;
import net.minecraft.world.level.levelgen.densityfunction.op.PowFunction;
import net.minecraft.world.level.levelgen.densityfunction.op.RangeChoiceFunction;
import net.minecraft.world.level.levelgen.densityfunction.op.RoundFunction;
import net.minecraft.world.level.levelgen.densityfunction.op.SliceFunction;
import net.minecraft.world.level.levelgen.densityfunction.op.SplineFunction;
import net.minecraft.world.level.levelgen.densityfunction.op.UnaryFunction;
import net.minecraft.world.level.levelgen.densityfunction.op.upscale.UpscaleFunction;
import net.minecraft.world.level.levelgen.synth.BlendedNoise;
import net.minecraft.world.level.levelgen.synth.Noise;
import net.minecraft.world.level.levelgen.synth.NoiseStack;
import net.minecraft.world.level.levelgen.synth.NormalNoise;
import org.jspecify.annotations.Nullable;
import weft.worldgen.Octaves;

/**
 * Turns the density functions of a world into {@link Node}s, for places without old chunks around them or (blended) for those where old chunks change the height of the ground, but not the density. Decides like {@code DensityFunctionCompiler} and the {@code compileSampler} methods
 * where the way changes a value. A function of a class that is not known here (they are compared exactly) ends it with {@link Node.Unknown}.
 */
final class Reader {

    private final List<Node> nodes = new ArrayList<>();
    private final Map<Key, Node> known = new HashMap<>();
    private final Map<DensityFunction, Node> read = new HashMap<>();
    private final Map<Object, Node.Source> sources = new HashMap<>();
    private final DensityFunction.CompileContext context;
    private final RandomState random;
    private final boolean blended;
    /** What is read is asked for places far away from the chunk. */
    boolean far;

    private record Key(Node.Op op, List<Integer> in, int a, int b, double xz, double y, @Nullable Object ref) {
    }

    /** Gives the samplers of a world what they are made with: a function that only looks at it. */
    private static final class Look implements DensityFunction {

        private DensityFunction.@Nullable CompileContext context;

        @Override
        public DensitySampler compileSampler(final DensityFunction.CompileContext context) {
            this.context = context;
            return new ConstantFunction.Sampler(0.0F);
        }

        @Override
        public DensityFunction rewriteChildren(final DfRewriteRule rule) {
            return this;
        }

        @Override
        public net.minecraft.util.Interval range() {
            return net.minecraft.util.Interval.ofExact(0.0F);
        }

        @Override
        public int domainAxes() {
            return DensityFunction.NO_AXES;
        }

        @Override
        public com.mojang.serialization.MapCodec<? extends DensityFunction> codec() {
            throw new UnsupportedOperationException();
        }
    }

    Reader(final RandomState random, final boolean blended) {
        this.random = random;
        this.blended = blended;
        final Look look = new Look();
        random.getSampler(look);
        if (look.context == null) {
            throw new Node.Unknown("samplers are made in another way");
        }
        this.context = look.context;
    }

    int count() {
        return this.nodes.size();
    }

    List<Node> nodes() {
        return this.nodes;
    }

    private Node node(final Node.Op op, final float a, final float b, final double xz, final double y, final @Nullable Object ref, final Node... in) {
        final List<Integer> ids = new ArrayList<>(in.length);
        for (final Node input : in) {
            ids.add(input.id);
        }
        final Key key = new Key(op, ids, Float.floatToRawIntBits(a), Float.floatToRawIntBits(b), xz, y, ref);
        final Node old = this.known.get(key);
        if (old != null) {
            return old;
        }
        final Node made = new Node(this.nodes.size(), op, in, a, b, xz, y, ref);
        this.nodes.add(made);
        this.known.put(key, made);
        return made;
    }

    private Node node(final Node.Op op, final Node... in) {
        return this.node(op, 0.0F, 0.0F, 0.0, 0.0, null, in);
    }

    Node constant(final float value) {
        return this.node(Node.Op.CONST, value, 0.0F, 0.0, 0.0, null);
    }

    private Node.Source source(final Object key, final java.util.function.Supplier<Noise> noise) {
        return this.sources.computeIfAbsent(key, k -> this.source(noise.get()));
    }

    private Node.Source source(final Noise noise) {
        final Octaves octaves = Octaves.of(noise);
        if (octaves == null) {
            throw new Node.Unknown("noise " + noise.getClass());
        }
        return new Node.Source(octaves, noise instanceof final NoiseStack stack ? stack.weft$layers() : 1);
    }

    private Node.Source source(final Holder<NormalNoise> noise) {
        return this.source(noise, () -> this.context.createNoiseSampler(noise));
    }

    private static DensityFunction inline(DensityFunction function) {
        while (function.getClass() == DensityFunctions.HolderHolder.class) {
            function = ((DensityFunctions.HolderHolder)function).function().value();
        }
        return function;
    }

    Node read(final DensityFunction function) {
        final Node old = this.read.get(function);
        if (old != null) {
            return old;
        }
        final Node made = this.make(function);
        this.read.put(function, made);
        return made;
    }

    private Node make(final DensityFunction function) {
        final Class<?> type = function.getClass();
        if (type == DensityFunctions.HolderHolder.class) {
            return this.read(inline(function));
        }
        if (type == CacheFunction.class) {
            return this.read(((CacheFunction)function).input());
        }
        if (type == TracyProfiledFunction.class) { // only tells a profiler how long it takes
            return this.read(((TracyProfiledFunction)function).function());
        }
        if (type == ConstantFunction.class) {
            return this.constant(((ConstantFunction)function).value());
        }
        if (type == BlendDensityFunction.class) {
            if (this.blended && this.far) { // old chunks that are not next to this one may be next to that place
                throw new Node.Unknown("the density of old chunks for the fluids");
            }
            return this.read(((BlendDensityFunction)function).input());
        }
        if (function instanceof final SimpleDensityFunction simple) {
            return switch (simple) {
                case BLEND_ALPHA -> this.blended ? this.node(Node.Op.OLD_ALPHA) : this.constant(1.0F);
                case BLEND_OFFSET -> this.blended ? this.node(Node.Op.OLD_OFFSET) : this.constant(0.0F);
                case BEARDIFIER -> this.node(Node.Op.BEARD);
            };
        }
        if (type == BinaryFunction.class) {
            return this.binary((BinaryFunction)function);
        }
        if (type == UnaryFunction.class) {
            final Node in = this.read(((UnaryFunction)function).input());
            return switch (((UnaryFunction)function).type()) {
                case ABS -> this.node(Node.Op.ABS, in);
                case SQUARE -> this.node(Node.Op.SQUARE, in);
                case CUBE -> this.node(Node.Op.CUBE, in);
                case SQRT -> this.node(Node.Op.SQRT, in);
                case HALF_NEGATIVE -> this.node(Node.Op.LEAKY, 0.5F, 0.0F, 0.0, 0.0, null, in);
                case QUARTER_NEGATIVE -> this.node(Node.Op.LEAKY, 0.25F, 0.0F, 0.0, 0.0, null, in);
                case RECIPROCAL -> this.node(Node.Op.DIV, this.constant(1.0F), in);
                case NEGATE -> this.node(Node.Op.NEGATE, in);
                case SQUEEZE -> this.node(Node.Op.SQUEEZE, in);
                case LOG -> this.node(Node.Op.LOG, in);
                case SIGN -> this.node(Node.Op.SIGN, in);
            };
        }
        if (type == PowFunction.class) {
            return this.power((PowFunction)function);
        }
        if (type == RoundFunction.class) {
            final RoundFunction round = (RoundFunction)function;
            return this.node(Node.Op.ROUND, 0.0F, 0.0F, 0.0, 0.0, round.type(), this.read(round.input()), this.read(round.multiple()));
        }
        if (type == ClampFunction.class) {
            final ClampFunction clamp = (ClampFunction)function;
            final net.minecraft.util.Interval range = clamp.input().range(); // an end that this says is never reached is not looked at
            final Node in = this.read(clamp.input());
            final boolean low = clamp.min() <= range.min();
            final boolean high = clamp.max() >= range.max();
            if (high) {
                return low ? in : this.node(Node.Op.MAX, in, this.constant(clamp.min()));
            }
            return low ? this.node(Node.Op.MIN, in, this.constant(clamp.max())) : this.clamp(in, clamp.min(), clamp.max());
        }
        if (type == RangeChoiceFunction.class) {
            final RangeChoiceFunction choice = (RangeChoiceFunction)function;
            final Node in = this.read(choice.input());
            if (in.lo >= choice.minInclusive() && in.hi < choice.maxExclusive()) {
                return this.read(choice.whenInRange());
            }
            if (in.hi < choice.minInclusive() || in.lo >= choice.maxExclusive()) {
                return this.read(choice.whenOutOfRange());
            }
            return this.node(Node.Op.RANGE, choice.minInclusive(), choice.maxExclusive(), 0.0, 0.0, null, in, this.read(choice.whenInRange()), this.read(choice.whenOutOfRange()));
        }
        if (type == IntervalSelectFunction.class) {
            final IntervalSelectFunction select = (IntervalSelectFunction)function;
            final Node[] in = new Node[select.functions().size() + 1];
            in[0] = this.read(select.input());
            for (int i = 1; i < in.length; ++i) {
                in[i] = this.read(select.functions().get(i - 1));
            }
            if (select.thresholds().size() != in.length - 2) {
                throw new Node.Unknown("thresholds");
            }
            return this.node(Node.Op.SELECT, 0.0F, 0.0F, 0.0, 0.0, select.thresholds().toFloatArray(), in);
        }
        if (type == LerpFunction.class) {
            final LerpFunction lerp = (LerpFunction)function;
            return this.lerp(this.read(lerp.alpha()), this.read(lerp.first()), this.read(lerp.second()));
        }
        if (type == SplineFunction.class) {
            return this.spline(((SplineFunction)function).spline());
        }
        if (type == UpscaleFunction.class) {
            final UpscaleFunction upscaled = (UpscaleFunction)function;
            if (upscaled.x().mode() != UpscaleFunction.Mode.INTERPOLATE_LINEAR || upscaled.y().mode() != UpscaleFunction.Mode.INTERPOLATE_LINEAR || upscaled.z().mode() != UpscaleFunction.Mode.INTERPOLATE_LINEAR
                || upscaled.x().cellSize() != upscaled.z().cellSize()) {
                throw new Node.Unknown("a function that is not interpolated in straight lines, or with cells that are not square");
            }
            return this.node(Node.Op.INTERPOLATED, upscaled.x().cellSize(), upscaled.y().cellSize(), upscaled.input().domainAxes(), 0.0, null, this.read(upscaled.input()));
        }
        if (type == FindTopSurfaceFunction.class) {
            final FindTopSurfaceFunction find = (FindTopSurfaceFunction)function;
            final Node density = this.read(find.density());
            final Node upper = this.read(find.upperBound());
            // the density is asked point by point; the upper limit as the whole is asked, at height 0
            if (upper.usesY || !upper.same || !density.same || density.open) {
                throw new Node.Unknown("a surface of noises");
            }
            return this.node(Node.Op.SURFACE, 0.0F, 0.0F, 0.0, 0.0, new Node.Surface(find.lowerBound(), find.cellHeight()), density, upper);
        }
        if (type == GradientFunction.class) {
            final GradientFunction g = (GradientFunction)function;
            final int from = g.fromCoordinate().resolve(this.context);
            final int to = g.toCoordinate().resolve(this.context);
            return this.node(Node.Op.GRADIENT, 0.0F, 0.0F, 0.0, 0.0, new Node.Gradient(g.axis(), g.tiling(), from, from == to ? from + 1 : to, g.fromValue(), g.toValue()));
        }
        if (type == NoiseFunction.class) {
            return this.noise((NoiseFunction)function);
        }
        if (type == ShiftNoiseFunction.Shift.class) {
            return this.node(Node.Op.MUL, this.node(Node.Op.NOISE, 0.0F, 0.0F, 0.25, 0.25, this.source(((ShiftNoiseFunction)function).offsetNoise())), this.constant(4.0F));
        }
        if (type == ShiftNoiseFunction.ShiftA.class) {
            return this.node(Node.Op.MUL, this.node(Node.Op.NOISE, 0.0F, 0.0F, 0.25, 0.0, this.source(((ShiftNoiseFunction)function).offsetNoise())), this.constant(4.0F));
        }
        if (type == ShiftNoiseFunction.ShiftB.class) {
            return this.node(Node.Op.SHIFT_B, 0.0F, 0.0F, 0.0, 0.0, this.source(((ShiftNoiseFunction)function).offsetNoise()));
        }
        if (type == EndIslandFunction.class) {
            return this.node(Node.Op.ISLANDS, 0.0F, 0.0F, 0.0, 0.0, new Node.Islands(this.random.getSampler(function)));
        }
        if (type == DistanceToPointFunction.class) {
            return this.node(Node.Op.POINT, 0.0F, 0.0F, 0.0, 0.0, new Node.Point((DistanceToPointFunction)function, false, 0));
        }
        if (type == SliceFunction.class) {
            final SliceFunction slice = (SliceFunction)function;
            if (slice.axis() != Direction.Axis.Y) {
                throw new Node.Unknown("a slice from north to south or from east to west");
            }
            return this.slice(this.read(slice.input()), slice.coordinate(), new HashMap<>());
        }
        if (type == BlendedNoise.class) {
            return this.blended((BlendedNoise)function);
        }
        throw new Node.Unknown("density function " + type.getName());
    }

    /** The node at one height, for all heights. */
    private Node slice(final Node node, final int y, final Map<Node, Node> done) {
        if (!node.usesY) {
            return node;
        }
        final Node known = done.get(node);
        if (known != null) {
            return known;
        }
        final Node made;
        switch (node.op) {
            case GRADIENT -> made = this.constant(((Node.Gradient)node.ref).at(y));
            case POINT -> made = this.node(Node.Op.POINT, 0.0F, 0.0F, 0.0, 0.0, new Node.Point(((Node.Point)node.ref).function(), true, y));
            case NOISE, SHIFTED, INTERPOLATED, BEARD -> throw new Node.Unknown("a noise at one height for all heights");
            default -> {
                final Node[] in = new Node[node.in.length];
                for (int i = 0; i < in.length; ++i) {
                    in[i] = this.slice(node.in[i], y, done);
                }
                made = this.node(node.op, node.a, node.b, node.xz, node.y, node.ref, in);
            }
        }
        done.put(node, made);
        return made;
    }

    private Node limit(final Node.Op op, final Node left, final Node right, final DensityFunction rightFunction) {
        final boolean min = op == Node.Op.MIN;
        final float end = min ? rightFunction.range().min() : rightFunction.range().max();
        return (min ? right.lo >= end : right.hi <= end) ? this.node(op, left, right) : this.node(op, end, 1.0F, 0.0, 0.0, null, left, right);
    }

    private Node binary(final BinaryFunction function) {
        final DensityFunction leftFunction = function.left();
        final DensityFunction rightFunction = function.right();
        final Node left = this.read(leftFunction);
        final Node right = this.read(rightFunction);
        return switch (function.type()) {
            case ADD -> this.add(left, right);
            case SUB -> this.node(Node.Op.SUB, left, right); // a - b is a + -b, to the bit
            case MUL -> this.mul(left, right);
            case DIV -> inline(leftFunction).getClass() != ConstantFunction.class && inline(rightFunction).getClass() == ConstantFunction.class
                ? this.mul(left, this.constant(1.0F / right.a)) : this.node(Node.Op.DIV, left, right);
            case MIN -> {
                if (leftFunction.range().max() < rightFunction.range().min()) {
                    yield left;
                }
                yield rightFunction.range().max() < leftFunction.range().min() ? right : this.limit(Node.Op.MIN, left, right, rightFunction);
            }
            case MAX -> {
                if (leftFunction.range().min() > rightFunction.range().max()) {
                    yield left;
                }
                yield rightFunction.range().min() > leftFunction.range().max() ? right : this.limit(Node.Op.MAX, left, right, rightFunction);
            }
        };
    }

    /** A constant always comes second: the order does not change a sum. */
    private Node add(final Node left, final Node right) {
        return left.constant() ? this.node(Node.Op.ADD, right, left) : this.node(Node.Op.ADD, left, right);
    }

    private Node mul(final Node left, final Node right) {
        return left.constant() ? this.node(Node.Op.MUL, right, left) : this.node(Node.Op.MUL, left, right);
    }

    private Node clamp(final Node in, final float min, final float max) {
        return this.node(Node.Op.CLAMP, min, max, 0.0, 0.0, null, in);
    }

    private Node lerp(final Node alpha, final Node first, final Node second) {
        return alpha.constant() && alpha.a == 0.0F ? first : alpha.constant() && alpha.a == 1.0F ? second : this.node(Node.Op.LERP, alpha, first, second);
    }

    private Node power(final PowFunction function) {
        final Node base = this.read(function.base());
        final Node exponent = this.read(function.exponent());
        if (inline(function.base()).getClass() == ConstantFunction.class || inline(function.exponent()).getClass() != ConstantFunction.class) {
            return this.node(Node.Op.POW, base, exponent);
        }
        final float size = Math.abs(exponent.a);
        final Node special = size == 0.5F ? this.node(Node.Op.SQRT, base) : size == 1.0F ? base : size == 2.0F ? this.node(Node.Op.SQUARE, base) : size == 3.0F ? this.node(Node.Op.CUBE, base) : null;
        return special == null ? this.node(Node.Op.POW, base, exponent) : exponent.a >= 0.0F ? special : this.node(Node.Op.DIV, this.constant(1.0F), special);
    }

    private Node spline(final CubicSpline<SplineFunction.Coordinate> spline) {
        if (spline instanceof CubicSpline.Constant<SplineFunction.Coordinate>(final float value)) {
            return this.constant(value);
        }
        final List<Node> coordinates = new ArrayList<>();
        final Spline made = Spline.of(spline, coordinate -> {
            final Node node = this.read(coordinate.function());
            if (!coordinates.contains(node)) {
                coordinates.add(node);
            }
            return coordinates.indexOf(node);
        });
        return this.node(Node.Op.SPLINE, 0.0F, 0.0F, 0.0, 0.0, made, coordinates.toArray(new Node[0]));
    }

    private Node noise(final NoiseFunction function) {
        final Node.Source source = this.source(function.noise());
        final DensityFunction zero = DensityFunctions.zero();
        final double xz = function.xzScale();
        final double y = function.yScale();
        if (function.shiftX().equals(zero) && function.shiftY().equals(zero) && function.shiftZ().equals(zero)) {
            return this.node(Node.Op.NOISE, 0.0F, 0.0F, xz, y, source);
        }
        return this.node(Node.Op.SHIFTED, 0.0F, 0.0F, xz, y, source, this.read(function.shiftX()), this.read(function.shiftY()), this.read(function.shiftZ()));
    }

    /** As its {@code compileSampler}: which of the two big noises counts is decided by a third one. */
    private Node blended(final BlendedNoise function) {
        final BlendedNoise.FbmSet set = function.createFbmSet(this.context.createRandom(BlendedNoise.NOISE_SEED));
        final double xz = 684.412 * function.xzScale();
        final double y = 684.412 * function.yScale();
        final Node main = this.node(Node.Op.NOISE, 0.0F, 0.0F, xz / function.xzFactor(), y / function.yFactor(), this.source(set.mainNoise()));
        return this.lerp(this.clamp(this.add(main, this.constant(0.5F)), 0.0F, 1.0F),
            this.node(Node.Op.NOISE, 0.0F, 0.0F, xz, y, this.source(set.minLimitNoise())), this.node(Node.Op.NOISE, 0.0F, 0.0F, xz, y, this.source(set.maxLimitNoise())));
    }
}
