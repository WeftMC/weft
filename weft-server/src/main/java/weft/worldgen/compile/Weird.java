package weft.worldgen.compile;

/** The noise of an {@link Intervals} at a row of heights, once per function. Read-only. */
final class Weird {
    private final Intervals intervals;
    private final Samples[] samples;

    Weird(final Intervals intervals, final double[] heights) {
        this.intervals = intervals;
        this.samples = new Samples[intervals.factor.length];
        for (int k = 0; k < this.samples.length; ++k) {
            final double scale = intervals.scaleY[k];
            this.samples[k] = Samples.of(intervals.noise, java.util.Arrays.stream(heights).map(y -> y * scale).toArray());
        }
    }

    /** {@code value}: what decides the function, read at {@code from + height}. */
    static void column(final Weird w, final int x, final int z, final int[] runs, final double[] value, final int from, final double[] out, final int at, final double[] second, final int[] list) {
        final double[] limits = w.intervals.limits;
        long left = 0L;
        for (int r = 1, end = runs[0] * 2; r < end; r += 2) {
            for (int i = runs[r], to = runs[r + 1]; i < to; ++i) {
                left |= 1L << i;
            }
        }
        // one interval after the other: most columns are in one or two of them
        for (int k = 0; k < limits.length && left != 0L; ++k) {
            final double limit = limits[k];
            long here = 0L;
            for (int r = 1, end = runs[0] * 2; r < end; r += 2) {
                for (int i = runs[r], to = runs[r + 1]; i < to; ++i) {
                    here |= value[from + i] < limit ? 1L << i : 0L;
                }
            }
            here &= left;
            part(w, k, here, x, z, list, out, at, second);
            left &= ~here;
        }
        part(w, limits.length, left, x, z, list, out, at, second);
    }

    private static void part(final Weird w, final int k, final long mask, final int x, final int z, final int[] list, final double[] out, final int at, final double[] second) {
        if (mask == 0L) {
            return;
        }
        Kernels.runs(mask, list);
        final double factor = w.intervals.factor[k];
        final double scale = w.intervals.scaleXz[k];
        Kernels.column(w.samples[k], x * scale, z * scale, list, out, at, second);
        for (int r = 1, end = list[0] * 2; r < end; r += 2) {
            for (int i = list[r], to = list[r + 1]; i < to; ++i) {
                out[at + i] = factor * out[at + i];
            }
        }
    }
}
