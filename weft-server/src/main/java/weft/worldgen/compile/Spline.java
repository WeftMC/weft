package weft.worldgen.compile;

import java.util.List;
import net.minecraft.util.CubicSpline;

/** A spline whose coordinates are numbered: {@code CubicSpline.Multipoint}, or a constant if it has no places. */
final class Spline {

    private final float constant;
    private final int coordinate;
    private final float[] locations;
    private final float[] derivatives;
    private final Spline[] values;

    private Spline(final float constant, final int coordinate, final float[] locations, final float[] derivatives, final Spline[] values) {
        this.constant = constant;
        this.coordinate = coordinate;
        this.locations = locations;
        this.derivatives = derivatives;
        this.values = values;
    }

    static <I extends net.minecraft.util.BoundedFloatFunction<?>> Spline of(final CubicSpline<I> spline, final java.util.function.ToIntFunction<I> coordinates) {
        return switch (spline) {
            case CubicSpline.Constant<I>(final float value) -> new Spline(value, -1, new float[0], new float[0], new Spline[0]);
            case CubicSpline.Multipoint<I> many -> {
                final List<CubicSpline<I>> values = many.values();
                final Spline[] inner = new Spline[values.size()];
                for (int i = 0; i < inner.length; ++i) {
                    inner[i] = of(values.get(i), coordinates);
                }
                yield new Spline(0.0F, coordinates.applyAsInt(many.coordinate()), many.locations().clone(), many.derivatives().clone(), inner);
            }
        };
    }

    /** {@code CubicSpline.sample} */
    float at(final float[] coordinates) {
        if (this.coordinate < 0) {
            return this.constant;
        }
        final float input = coordinates[this.coordinate];
        if (input != input) {
            return Float.NaN; // new in 26.4.1: also where the ends are flat
        }
        final int last = this.locations.length - 1;
        if (input <= this.locations[0]) {
            return this.extend(input, this.values[0].at(coordinates), 0);
        }
        if (input >= this.locations[last]) {
            return this.extend(input, this.values[last].at(coordinates), last);
        }
        int end = 1;
        while (end < last && !(input < this.locations[end])) {
            ++end;
        }
        final int start = end - 1;
        final float x1 = this.locations[start];
        final float y1 = this.values[start].at(coordinates);
        final float y2 = this.values[end].at(coordinates);
        final float dx = this.locations[end] - x1;
        final float dy = y2 - y1;
        final float t = (input - x1) / dx;
        final float a = this.derivatives[start] * dx - dy;
        final float b = -this.derivatives[end] * dx + dy;
        return Bounds.lerp(t, y1, y2) + t * (1.0F - t) * Bounds.lerp(t, a, b);
    }

    private float extend(final float input, final float value, final int index) {
        final float derivative = this.derivatives[index];
        return derivative == 0.0F ? value : value + derivative * (input - this.locations[index]);
    }

    /** As {@code CubicSpline.Multipoint.range}, with a reserve for roundings. */
    float[] limits(final Node[] in) {
        if (this.coordinate < 0) {
            return new float[] {this.constant, this.constant};
        }
        final int last = this.locations.length - 1;
        final float[][] ranges = new float[last + 1][];
        float lo = Float.POSITIVE_INFINITY;
        float hi = Float.NEGATIVE_INFINITY;
        float size = 0.0F;
        for (int i = 0; i <= last; ++i) {
            ranges[i] = this.values[i].limits(in);
            lo = Math.min(lo, ranges[i][0]);
            hi = Math.max(hi, ranges[i][1]);
        }
        final Node input = in[this.coordinate];
        for (int end = 0; end < 2; ++end) { // below the first place, above the last one
            final int place = end == 0 ? 0 : last;
            final float outside = end == 0 ? input.lo : input.hi;
            if (end == 0 ? outside < this.locations[0] : outside > this.locations[last]) {
                for (final float value : ranges[place]) {
                    final float edge = this.extend(outside, value, place);
                    lo = Math.min(lo, edge);
                    hi = Math.max(hi, edge);
                }
            }
        }
        for (int i = 0; i < last; ++i) {
            if (this.derivatives[i] == 0.0F && this.derivatives[i + 1] == 0.0F) {
                continue; // it only rises or only falls from one value to the other
            }
            final float distance = this.locations[i + 1] - this.locations[i];
            final float p1 = this.derivatives[i] * distance;
            final float p2 = this.derivatives[i + 1] * distance;
            final float[] one = ranges[i];
            final float[] two = ranges[i + 1];
            final float minA = p1 - two[1] + one[0];
            final float maxA = p1 - two[0] + one[1];
            final float minB = -p2 + two[0] - one[1];
            final float maxB = -p2 + two[1] - one[0];
            lo = Math.min(lo, Math.min(one[0], two[0]) + 0.25F * Math.min(Math.min(minA, minB), 0.0F));
            hi = Math.max(hi, Math.max(one[1], two[1]) + 0.25F * Math.max(Math.max(maxA, maxB), 0.0F));
            size = Math.max(size, Math.abs(p1) + Math.abs(p2));
        }
        size += Math.max(Math.abs(lo), Math.abs(hi));
        size = size == 0.0F ? 0.0F : size * 1.0E-5F + Float.MIN_NORMAL; // see Bounds.between
        return new float[] {lo - size, hi + size};
    }
}
