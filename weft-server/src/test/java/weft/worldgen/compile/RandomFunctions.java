package weft.worldgen.compile;

import it.unimi.dsi.fastutil.floats.FloatArrayList;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.CubicSpline;
import net.minecraft.world.level.levelgen.densityfunction.DensityFunction;
import net.minecraft.world.level.levelgen.densityfunction.DensityFunctions;
import net.minecraft.world.level.levelgen.densityfunction.DistanceMetric;
import net.minecraft.world.level.levelgen.densityfunction.op.RoundFunction;
import net.minecraft.world.level.levelgen.densityfunction.op.SplineFunction;
import net.minecraft.world.level.levelgen.densityfunction.generator.GradientFunction;
import net.minecraft.world.level.levelgen.synth.NormalNoise;

/** Trees of density functions as a data pack may bring them. */
final class RandomFunctions {

    private static final String[] NOISES = {"cave_cheese", "cave_layer", "pillar", "spaghetti_3d_1", "spaghetti_2d", "noodle", "gravel", "surface", "patch", "jagged", "ridge", "ore_gap"};
    private static final String[] KNOWN = {"overworld/continents", "overworld/erosion", "overworld/ridges", "overworld/ridges_folded", "overworld/depth", "overworld/factor", "overworld/jaggedness",
        "overworld/offset", "overworld/caves/pillars", "overworld/base_3d_noise", "overworld/caves/entrances", "overworld/caves/spaghetti_2d", "nether/base_3d_noise", "end/base_3d_noise"};

    private final Random random;
    private final HolderGetter<NormalNoise> noises;
    private final HolderGetter<DensityFunction> functions;

    RandomFunctions(final HolderLookup.Provider lookup, final Random random) {
        this.random = random;
        this.noises = lookup.lookupOrThrow(Registries.NOISE);
        this.functions = lookup.lookupOrThrow(Registries.DENSITY_FUNCTION);
    }

    private float number(final float range) {
        return this.random.nextInt(12) == 0 ? 0.0F : Math.round((this.random.nextFloat() * 2.0F - 1.0F) * range * 64.0F) / 64.0F;
    }

    private Holder<NormalNoise> noise() {
        return this.noises.getOrThrow(ResourceKey.create(Registries.NOISE, Identifier.withDefaultNamespace(NOISES[this.random.nextInt(NOISES.length)])));
    }

    DensityFunction known(final String name) {
        return new DensityFunctions.HolderHolder(this.functions.getOrThrow(ResourceKey.create(Registries.DENSITY_FUNCTION, Identifier.withDefaultNamespace(name))));
    }

    private double scale() {
        return switch (this.random.nextInt(4)) {
            case 0 -> 0.0;
            case 1 -> 1.0;
            case 2 -> 0.25;
            default -> 0.1 + this.random.nextInt(24) / 8.0;
        };
    }

    DensityFunction leaf() {
        return switch (this.random.nextInt(10)) {
            case 0 -> DensityFunctions.constant(this.number(2.0F));
            case 1, 2 -> DensityFunctions.noise(this.noise(), this.scale(), this.scale());
            case 3 -> DensityFunctions.shiftedNoise2d(DensityFunctions.shiftA(this.noise()), DensityFunctions.shiftB(this.noise()), this.scale(), this.noise());
            case 4 -> DensityFunctions.mappedNoise(this.noise(), this.scale(), this.scale(), this.number(2.0F), this.number(2.0F));
            case 5, 6 -> this.gradient();
            case 7 -> this.random.nextInt(4) == 0 ? this.distance() : this.gradient();
            default -> this.known(KNOWN[this.random.nextInt(KNOWN.length)]);
        };
    }

    /** About 1 near a radius around a point, which may lie far outside of the world. */
    private DensityFunction distance() {
        final int reach = new int[] {200, 1_000_000, Integer.MAX_VALUE}[this.random.nextInt(3)];
        final Vec3i point = new Vec3i(this.random.nextInt(reach) - reach / 2, this.random.nextInt(reach) - reach / 2, this.random.nextInt(reach) - reach / 2);
        final DistanceMetric metric = DistanceMetric.values()[this.random.nextInt(4)];
        final float size = metric.compute(point.getX(), point.getY(), point.getZ()) + 1.0F;
        return DensityFunctions.mul(DensityFunctions.distanceToPoint(point, metric), DensityFunctions.constant(1.0F / size));
    }

    DensityFunction gradient() {
        final int from = this.random.nextInt(300) - 100;
        final int to = from + (this.random.nextInt(4) == 0 ? -1 : 1) * (1 + this.random.nextInt(200));
        if (this.random.nextInt(4) != 0) {
            return DensityFunctions.yClampedGradient(from, to, this.number(3.0F), this.number(3.0F));
        }
        final var tiling = net.minecraft.world.level.levelgen.densityfunction.TilingMode.values()[this.random.nextInt(3)];
        final Direction.Axis axis = Direction.Axis.values()[this.random.nextInt(3)];
        return new GradientFunction(axis, tiling, this.place(axis, from), this.place(axis, to), this.number(3.0F), this.number(3.0F));
    }

    /** A height may be counted from the ends of the world or from the sea. */
    private GradientFunction.Coordinate place(final Direction.Axis axis, final int at) {
        return axis != Direction.Axis.Y || this.random.nextBoolean() ? new GradientFunction.Coordinate.Absolute(at) : new GradientFunction.Coordinate.YAnchor(switch (this.random.nextInt(3)) {
            case 0 -> net.minecraft.world.level.levelgen.VerticalAnchor.aboveBottom(at);
            case 1 -> net.minecraft.world.level.levelgen.VerticalAnchor.belowTop(at);
            default -> net.minecraft.world.level.levelgen.VerticalAnchor.absolute(at);
        });
    }

    /** @param leaf what the ends of the tree are */
    DensityFunction tree(final int depth, final java.util.function.Supplier<DensityFunction> leaf) {
        if (depth <= 0) {
            return leaf.get();
        }
        final java.util.function.Supplier<DensityFunction> next = () -> this.tree(depth - 1 - this.random.nextInt(2), leaf);
        switch (this.random.nextInt(30)) {
            case 0:
                return DensityFunctions.abs(next.get());
            case 1:
                return DensityFunctions.square(next.get());
            case 2:
                return DensityFunctions.cube(next.get());
            case 3:
                return DensityFunctions.halfNegative(next.get());
            case 4:
                return DensityFunctions.quarterNegative(next.get());
            case 5:
                return DensityFunctions.squeeze(next.get());
            case 6:
                return this.random.nextBoolean() ? DensityFunctions.negate(next.get()) : DensityFunctions.sign(next.get());
            case 7:
                return DensityFunctions.reciprocal(DensityFunctions.add(DensityFunctions.abs(next.get()), DensityFunctions.constant(0.5F)));
            case 8:
                return DensityFunctions.sqrt(DensityFunctions.abs(next.get()));
            case 9:
                return DensityFunctions.log(DensityFunctions.max(next.get(), DensityFunctions.constant(0.0625F)));
            case 10:
                return DensityFunctions.pow(DensityFunctions.abs(next.get()), DensityFunctions.constant(0.5F + this.random.nextInt(8) / 4.0F));
            case 11: {
                final float min = this.number(1.0F);
                return DensityFunctions.clamp(next.get(), min, min + 0.25F + Math.abs(this.number(1.0F)));
            }
            case 12, 13: {
                final float min = this.number(1.0F);
                return DensityFunctions.rangeChoice(next.get(), min, min + Math.abs(this.number(1.0F)), next.get(), next.get());
            }
            case 14: {
                final FloatArrayList thresholds = new FloatArrayList();
                final List<DensityFunction> functions = new ArrayList<>(List.of(next.get()));
                float at = -1.0F;
                for (int i = 1 + this.random.nextInt(3); i > 0; --i) {
                    thresholds.add(at += 0.1F + Math.abs(this.number(0.8F)));
                    functions.add(next.get());
                }
                return DensityFunctions.intervalSelect(next.get(), thresholds, functions);
            }
            case 15, 16:
                return DensityFunctions.lerp(next.get(), next.get(), next.get());
            case 17:
                return DensityFunctions.lerp(next.get(), this.number(1.0F), next.get());
            case 18:
                return DensityFunctions.spline(this.spline(2, next));
            case 19:
                return DensityFunctions.round(RoundFunction.Type.values()[this.random.nextInt(4)], next.get(), DensityFunctions.constant(0.125F + this.random.nextInt(8) / 8.0F));
            case 20, 21:
                return DensityFunctions.sub(next.get(), next.get());
            case 22, 23:
                return DensityFunctions.mul(next.get(), next.get());
            case 24:
                return DensityFunctions.min(next.get(), next.get());
            case 25:
                return DensityFunctions.max(next.get(), next.get());
            case 26:
                return DensityFunctions.cache(next.get());
            default:
                return DensityFunctions.add(next.get(), next.get());
        }
    }

    private CubicSpline<SplineFunction.Coordinate> spline(final int nested, final java.util.function.Supplier<DensityFunction> coordinate) {
        final CubicSpline.Builder<SplineFunction.Coordinate> builder = CubicSpline.builder(new SplineFunction.Coordinate(coordinate.get()));
        float at = -1.0F;
        for (int i = 1 + this.random.nextInt(4); i > 0; --i) {
            at += 0.1F + Math.abs(this.number(0.7F));
            if (nested > 0 && this.random.nextInt(3) == 0) {
                builder.addPoint(at, this.spline(nested - 1, coordinate));
            } else {
                builder.addPoint(at, this.number(1.0F), this.random.nextBoolean() ? 0.0F : this.number(1.0F));
            }
        }
        return builder.build();
    }
}
