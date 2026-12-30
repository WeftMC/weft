package weft.worldgen.compile;

/**
 * An interval_select whose functions are all the same noise, scaled and at scaled positions: function i is taken while the value is below limit i, else the last one.
 * Read-only.
 */
public final class Intervals {
    final NoiseData noise;
    final double[] limits; // one less than functions
    final double[] factor; // per function: of the noise
    final double[] scaleXz; // and of the position
    final double[] scaleY;
    final double bound;

    public Intervals(final NoiseData noise, final double[] limits, final double[] factor, final double[] scaleXz, final double[] scaleY) {
        this.noise = noise;
        this.limits = limits;
        this.factor = factor;
        this.scaleXz = scaleXz;
        this.scaleY = scaleY;
        double bound = 0.0;
        for (int i = 0; i < factor.length; ++i) {
            // a noise is only bounded while the position is so small that its fraction is one
            bound = Math.abs(scaleXz[i]) < 1.0E6 && Math.abs(scaleY[i]) < 1.0E6 ? Math.max(bound, Math.abs(factor[i]) * noise.bound) : Double.POSITIVE_INFINITY;
            if (!(bound < Double.POSITIVE_INFINITY)) {
                bound = Double.POSITIVE_INFINITY;
                break;
            }
        }
        this.bound = bound;
    }

    int function(final double value) {
        int i = 0;
        while (i < this.limits.length && !(value < this.limits[i])) {
            ++i;
        }
        return i;
    }

    double at(final double value, final double x, final double y, final double z) {
        final int i = this.function(value);
        return this.factor[i] * Kernels.point(this.noise, x * this.scaleXz[i], y * this.scaleY[i], z * this.scaleXz[i]);
    }

    boolean same(final Intervals other) {
        return other.noise == this.noise && java.util.Arrays.equals(other.limits, this.limits) && java.util.Arrays.equals(other.factor, this.factor)
            && java.util.Arrays.equals(other.scaleXz, this.scaleXz) && java.util.Arrays.equals(other.scaleY, this.scaleY);
    }
}
