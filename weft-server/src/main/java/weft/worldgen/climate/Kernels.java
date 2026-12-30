package weft.worldgen.climate;

import org.jspecify.annotations.Nullable;
import net.minecraft.SharedConstants;
import net.minecraft.world.level.levelgen.synth.Noise;
import net.minecraft.world.level.levelgen.synth.NoiseStack;
import net.minecraft.world.level.levelgen.synth.PerlinNoise;
import net.minecraft.world.level.levelgen.synth.SmearedPerlinNoise;
import weft.Switch;
import weft.Weft;
import weft.worldgen.Octaves;

/**
 * The octaves of a noise over plain arrays. The operations are those of {@code PerlinNoise} and {@code SmearedPerlinNoise} in the same order, as floats. Products with the components of a
 * gradient are exact, and the sign of a zero is lost when it is added to the sum, so it does not matter how these are written.
 *
 * <p>Less work than there: what depends on the height is in tables made once per world, what depends on x and z is computed once per column and octave, the gradients are looked up once per
 * cell of the grid, and only wanted heights are computed.</p>
 */
public final class Kernels implements Octaves {

    public static final Switch SWITCH = Switch.of("gen.octaves", true);
    public static final Switch SMEARED = Switch.of("gen.smeared", true, SWITCH);
    /**
     * One octave is an average over the corners of a cell, weighted by nearness, of the distances to the corner along two directions with signs. That is at most 1.03636. With smeared
     * heights the distance along y belongs to another height than the weights: then at most 1.5353.
     */
    private static final double MOST = 1.04;
    private static final double MOST_SMEARED = 1.56;

    private final NoiseStack noise;
    private final int first;
    private final Octave[] octaves;
    private final float limit;

    private Kernels(final NoiseStack noise, final int first, final Octave[] octaves, final float limit) {
        this.noise = noise;
        this.first = first;
        this.octaves = octaves;
        this.limit = limit;
    }

    public static @Nullable Octaves of(final Noise noise) {
        return noise instanceof final NoiseStack stack ? of(stack, 0, stack.weft$layers()) : null;
    }

    static @Nullable Octaves of(final NoiseStack stack, final int from, final int to) {
        final Octave[] octaves = new Octave[to - from];
        final NoiseStack.Builder part = NoiseStack.builder(); // in Paper's form
        double limit = 0.0;
        boolean known = Octave.KNOWN && SWITCH.enabled() && !SharedConstants.DEBUG_ENABLE_FARLANDS;
        for (int i = 0; i < octaves.length; ++i) {
            final Noise layer = stack.getLayer(from + i);
            final boolean smeared = layer.getClass() == SmearedPerlinNoise.class;
            if (!smeared && layer.getClass() != PerlinNoise.class) {
                return null;
            }
            known &= !smeared || SMEARED.enabled() && ((SmearedPerlinNoise)layer).weft$fudge() > 0.0;
            octaves[i] = new Octave((PerlinNoise)layer, stack.weft$frequency(from + i), stack.weft$amplitude(from + i));
            part.add(layer, octaves[i].frequency, octaves[i].amplitude);
            limit += (smeared ? MOST_SMEARED + 2.0E-7 * octaves[i].fudge : MOST) * Math.abs(octaves[i].amplitude);
        }
        final NoiseStack paper = from == 0 && to == stack.weft$layers() ? stack : part.build();
        final float range = Math.max(Math.abs(paper.range().min()), Math.abs(paper.range().max()));
        if (!known) {
            return new AskedOctaves(paper, range);
        }
        final Kernels kernels = new Kernels(stack, from, octaves, Math.min(range, (float)(limit * (1.0 + 1.0E-5))));
        return Weft.VERIFY ? new CheckedOctaves(kernels, new AskedOctaves(paper, range)) : kernels;
    }

    @Override
    public int layers() {
        return this.octaves.length;
    }

    @Override
    public Octaves part(final int from, final int to) {
        return java.util.Objects.requireNonNull(of(this.noise, this.first + from, this.first + to));
    }

    @Override
    public float limit() {
        return this.limit;
    }

    // ---- one point

    @Override
    public float at(final double x, final double y, final double z) {
        float value = 0.0F;
        for (final Octave o : this.octaves) {
            final double originalY = y * o.frequency;
            final double atY = Octave.wrap(originalY) + o.y;
            final int floorY = (int)Math.floor(atY);
            final double relative = atY - floorY;
            value += o.amplitude * point(o, x * o.frequency, z * o.frequency, floorY, o.gradientY(originalY, relative), Octave.smooth((float)relative));
        }
        return value;
    }

    @Override
    public float flat(final double x, final double z) {
        float value = 0.0F;
        for (final Octave o : this.octaves) {
            value += o.amplitude * point(o, x * o.frequency, z * o.frequency, o.floorY, o.relativeY, o.alphaY);
        }
        return value;
    }

    @Override
    public void flats(final int minX, final int minZ, final float[] out) {
        java.util.Arrays.fill(out, 0, 256, 0.0F);
        final int[] floors = new int[16];
        final float[] places = new float[16];
        final float[] smooth = new float[16];
        final int[] cells = new int[16 * 4];
        for (final Octave o : this.octaves) {
            for (int x = 0; x < 16; ++x) {
                final double atX = Octave.wrap((double)(minX + x) * o.frequency) + o.x;
                floors[x] = (int)Math.floor(atX);
                places[x] = (float)(atX - floors[x]);
                smooth[x] = Octave.smooth(places[x]);
            }
            int known = 0; // the row of the grid whose gradients are in cells
            for (int z = 0; z < 16; ++z) {
                final double atZ = Octave.wrap((double)(minZ + z) * o.frequency) + o.z;
                final int floorZ = (int)Math.floor(atZ);
                final float z0 = (float)(atZ - floorZ);
                final float az = Octave.smooth(z0);
                final boolean same = z > 0 && known == floorZ;
                known = floorZ;
                for (int from = 0, to; from < 16; from = to) {
                    to = from + 1;
                    while (to < 16 && floors[to] == floors[from]) {
                        ++to;
                    }
                    if (!same) {
                        final char[] p = o.p;
                        final int mask = p.length - 1;
                        final int a = p[floors[from] & mask];
                        final int b0 = p[a + o.floorY & mask];
                        final int b1 = p[(a >>> 8) + o.floorY & mask];
                        cells[from * 4] = p[b0 + floorZ & mask];
                        cells[from * 4 + 1] = p[(b0 >>> 8) + floorZ & mask];
                        cells[from * 4 + 2] = p[b1 + floorZ & mask];
                        cells[from * 4 + 3] = p[(b1 >>> 8) + floorZ & mask];
                    }
                    row(cells[from * 4], cells[from * 4 + 1], cells[from * 4 + 2], cells[from * 4 + 3], places, smooth, from, to, o.relativeY, z0, o.alphaY, az, o.amplitude, out, z << 4);
                }
            }
        }
    }

    /** The part of a row of blocks that is in one cell. A gradient has two parts that are not 0, so y and z can be added up first. */
    private static void row(final int c00, final int c01, final int c10, final int c11, final float[] places, final float[] smooth, final int start, final int end,
                             final float y0, final float z0, final float ay, final float az, final float factor, final float[] out, final int from) {
        final float y1 = y0 - 1.0F;
        final float z1 = z0 - 1.0F;
        final float k000 = rest(c00, y0, z0);
        final float k100 = rest(c10, y0, z0);
        final float k010 = rest(c01, y1, z0);
        final float k110 = rest(c11, y1, z0);
        final float k001 = rest(c00 >>> 8, y0, z1);
        final float k101 = rest(c10 >>> 8, y0, z1);
        final float k011 = rest(c01 >>> 8, y1, z1);
        final float k111 = rest(c11 >>> 8, y1, z1);
        final float g000 = Octave.GX[c00 & 15];
        final float g100 = Octave.GX[c10 & 15];
        final float g010 = Octave.GX[c01 & 15];
        final float g110 = Octave.GX[c11 & 15];
        final float g001 = Octave.GX[c00 >>> 8 & 15];
        final float g101 = Octave.GX[c10 >>> 8 & 15];
        final float g011 = Octave.GX[c01 >>> 8 & 15];
        final float g111 = Octave.GX[c11 >>> 8 & 15];
        for (int x = start; x < end; ++x) {
            final float x0 = places[x];
            final float x1 = x0 - 1.0F;
            out[from + x] += factor * lerp(smooth[x], ay, az, g000 * x0 + k000, g100 * x1 + k100, g010 * x0 + k010, g110 * x1 + k110,
                g001 * x0 + k001, g101 * x1 + k101, g011 * x0 + k011, g111 * x1 + k111);
        }
    }

    private static float rest(final int hash, final float y, final float z) {
        return Octave.GY[hash & 15] * y + Octave.GZ[hash & 15] * z;
    }

    private static float point(final Octave o, final double x, final double z, final int floorY, final float y0, final float alphaY) {
        final double atX = Octave.wrap(x) + o.x;
        final double atZ = Octave.wrap(z) + o.z;
        final int floorX = (int)Math.floor(atX);
        final int floorZ = (int)Math.floor(atZ);
        return point(o.p, floorX, floorY, floorZ, (float)(atX - floorX), y0, (float)(atZ - floorZ), alphaY);
    }

    private static float point(final char[] p, final int floorX, final int floorY, final int floorZ, final float x0, final float y0, final float z0, final float alphaY) {
        final int mask = p.length - 1; // 255, and the JIT compiler sees that no index is outside
        final float x1 = x0 - 1.0F;
        final float y1 = y0 - 1.0F;
        final float z1 = z0 - 1.0F;
        final int a = p[floorX & mask];
        final int b0 = p[a + floorY & mask];
        final int b1 = p[(a >>> 8) + floorY & mask];
        final int c00 = p[b0 + floorZ & mask]; // x 0, y 0, both z
        final int c01 = p[(b0 >>> 8) + floorZ & mask]; // x 0, y 1
        final int c10 = p[b1 + floorZ & mask]; // x 1, y 0
        final int c11 = p[(b1 >>> 8) + floorZ & mask];
        return lerp(Octave.smooth(x0), alphaY, Octave.smooth(z0), dot(c00, x0, y0, z0), dot(c10, x1, y0, z0), dot(c01, x0, y1, z0), dot(c11, x1, y1, z0),
            dot(c00 >>> 8, x0, y0, z1), dot(c10 >>> 8, x1, y0, z1), dot(c01 >>> 8, x0, y1, z1), dot(c11 >>> 8, x1, y1, z1));
    }

    private static float dot(final int hash, final float x, final float y, final float z) {
        final int g = hash & 15;
        return Octave.GX[g] * x + Octave.GY[g] * y + Octave.GZ[g] * z;
    }

    /** {@code Mth.lerp3} */
    private static float lerp(final float ax, final float ay, final float az, final float d000, final float d100, final float d010, final float d110,
                              final float d001, final float d101, final float d011, final float d111) {
        final float e00 = d000 + ax * (d100 - d000);
        final float e10 = d010 + ax * (d110 - d010);
        final float e01 = d001 + ax * (d101 - d001);
        final float e11 = d011 + ax * (d111 - d011);
        final float f0 = e00 + ay * (e10 - e00);
        final float f1 = e01 + ay * (e11 - e01);
        return f0 + az * (f1 - f0);
    }

    // ---- columns

    @Override
    public Columns columns(final double xzScale, final double yScale, final int minBlockY, final int stepBlockY, final int count) {
        final Level[] levels = new Level[this.octaves.length];
        for (int i = 0; i < levels.length; ++i) {
            levels[i] = new Level(this.octaves[i], xzScale, yScale, minBlockY, stepBlockY, count);
        }
        return new Column(levels, count);
    }

    /** One octave at the heights of a column: all that does not depend on x and z. */
    private static final class Level {
        final Octave octave;
        final double xz; // scale * frequency
        final int[] floor;
        final float[] relative;
        final float[] alpha;
        final int[] end; // behind the last height above this one that lies in the same cell of the grid
        final boolean runs; // most cells have several heights

        Level(final Octave octave, final double xzScale, final double yScale, final int minBlockY, final int stepBlockY, final int count) {
            this.octave = octave;
            this.xz = xzScale * octave.frequency;
            this.floor = new int[count];
            this.relative = new float[count];
            this.alpha = new float[count];
            this.end = new int[count];
            final double scale = yScale * octave.frequency;
            for (int i = 0; i < count; ++i) {
                final double original = (double)(minBlockY + i * stepBlockY) * scale;
                final double y = Octave.wrap(original) + octave.y;
                final double floorY = Math.floor(y);
                final double relativeY = y - floorY;
                this.floor[i] = (int)(long)floorY;
                this.relative[i] = octave.gradientY(original, relativeY);
                this.alpha[i] = Octave.smooth((float)relativeY);
            }
            int cells = 0;
            for (int i = count - 1; i >= 0; --i) {
                final boolean same = i + 1 < count && this.floor[i] == this.floor[i + 1];
                this.end[i] = same ? this.end[i + 1] : i + 1;
                cells += same ? 0 : 1;
            }
            this.runs = count >= 2 * cells;
        }
    }

    /** Memory of one thread. */
    private static final class Work {
        private static final ThreadLocal<Work> OF_THREAD = ThreadLocal.withInitial(Work::new);
        final float[] corners = new float[64];
        int[] ranges = new int[16];

        /** The ranges of wanted heights, first and behind the last. Returns how many numbers these are. */
        int ranges(final long[] wanted, final int count) {
            int n = 0;
            int at = 0;
            while (true) {
                at = next(wanted, at, count, 0L);
                if (at >= count) {
                    return n;
                }
                final int end = next(wanted, at, count, -1L);
                if (n + 2 > this.ranges.length) {
                    this.ranges = java.util.Arrays.copyOf(this.ranges, n * 2);
                }
                this.ranges[n++] = at;
                this.ranges[n++] = end;
                at = end;
            }
        }

        /** The first height from here on whose bit is not that of flip, or count. */
        private static int next(final long[] wanted, final int from, final int count, final long flip) {
            int word = from >> 6;
            if (from >= count) {
                return count;
            }
            long bits = (wanted[word] ^ flip) & -1L << from;
            while (bits == 0L) {
                if (++word << 6 >= count) {
                    return count;
                }
                bits = wanted[word] ^ flip;
            }
            return Math.min(count, (word << 6) + Long.numberOfTrailingZeros(bits));
        }
    }

    private static final class Column implements Columns {
        private final Level[] levels;
        private final int count;

        Column(final Level[] levels, final int count) {
            this.levels = levels;
            this.count = count;
        }

        @Override
        public void add(final float[] out, final int from, final int blockX, final int blockZ, final long @Nullable [] wanted, final float amplitude) {
            final Work work = Work.OF_THREAD.get();
            final int ranges;
            int heights = this.count;
            if (wanted == null) {
                work.ranges[0] = 0;
                work.ranges[1] = this.count;
                ranges = 2;
            } else {
                ranges = work.ranges(wanted, this.count);
                heights = 0;
                for (int i = 0; i < ranges; i += 2) {
                    heights += work.ranges[i + 1] - work.ranges[i];
                }
            }
            final boolean few = heights < 4; // the table of the corners would cost more than it saves
            for (final Level level : this.levels) {
                final Octave o = level.octave;
                final double atX = Octave.wrap(blockX * level.xz) + o.x;
                final double atZ = Octave.wrap(blockZ * level.xz) + o.z;
                final int floorX = (int)Math.floor(atX);
                final int floorZ = (int)Math.floor(atZ);
                final float x0 = (float)(atX - floorX);
                final float z0 = (float)(atZ - floorZ);
                final float factor = amplitude * o.amplitude;
                if (few) {
                    for (int r = 0; r < ranges; r += 2) {
                        for (int i = work.ranges[r], end = work.ranges[r + 1]; i < end; ++i) {
                            out[from + i] += factor * point(o.p, floorX, level.floor[i], floorZ, x0, level.relative[i], z0, level.alpha[i]);
                        }
                    }
                    continue;
                }
                final float[] corners = work.corners;
                corner(corners, 0, x0, z0);
                corner(corners, 16, x0 - 1.0F, z0);
                corner(corners, 32, x0, z0 - 1.0F);
                corner(corners, 48, x0 - 1.0F, z0 - 1.0F);
                final int a = o.p[floorX & 255];
                for (int r = 0; r < ranges; r += 2) {
                    if (level.runs) {
                        runs(o.p, corners, a, floorZ, Octave.smooth(x0), Octave.smooth(z0), level, work.ranges[r], work.ranges[r + 1], factor, out, from);
                    } else {
                        each(o.p, corners, a, floorZ, Octave.smooth(x0), Octave.smooth(z0), level.floor, level.relative, level.alpha, work.ranges[r], work.ranges[r + 1], factor, out, from);
                    }
                }
            }
        }
    }

    /** For each of the 16 gradients its x * x0 + z * z0. */
    static void corner(final float[] t, final int at, final float x, final float z) {
        final float both = x + z;
        final float less = x - z;
        t[at] = x;
        t[at + 1] = -x;
        t[at + 2] = x;
        t[at + 3] = -x;
        t[at + 4] = both;
        t[at + 5] = -less;
        t[at + 6] = less;
        t[at + 7] = -both;
        t[at + 8] = z;
        t[at + 9] = z;
        t[at + 10] = -z;
        t[at + 11] = -z;
        t[at + 12] = x;
        t[at + 13] = z;
        t[at + 14] = -x;
        t[at + 15] = -z;
    }

    /** One octave of a high frequency: another cell of the grid at nearly every height. */
    private static void each(final char[] p, final float[] corners, final int a, final int floorZ, final float ax, final float az,
                             final int[] floors, final float[] relatives, final float[] alphas, final int start, final int end, final float factor, final float[] out, final int from) {
        final int mask = p.length - 1;
        final int a1 = a >>> 8;
        for (int i = start; i < end; ++i) {
            final int floorY = floors[i];
            final float y0 = relatives[i];
            final float y1 = y0 - 1.0F;
            final int b0 = p[a + floorY & mask];
            final int b1 = p[a1 + floorY & mask];
            final int c00 = p[b0 + floorZ & mask];
            final int c01 = p[(b0 >>> 8) + floorZ & mask];
            final int c10 = p[b1 + floorZ & mask];
            final int c11 = p[(b1 >>> 8) + floorZ & mask];
            final int g000 = c00 & 15;
            final int g100 = c10 & 15;
            final int g010 = c01 & 15;
            final int g110 = c11 & 15;
            final int g001 = c00 >>> 8 & 15;
            final int g101 = c10 >>> 8 & 15;
            final int g011 = c01 >>> 8 & 15;
            final int g111 = c11 >>> 8 & 15;
            out[from + i] += factor * lerp(ax, alphas[i], az,
                corners[g000] + Octave.GY[g000] * y0, corners[16 | g100] + Octave.GY[g100] * y0, corners[g010] + Octave.GY[g010] * y1, corners[16 | g110] + Octave.GY[g110] * y1,
                corners[32 | g001] + Octave.GY[g001] * y0, corners[48 | g101] + Octave.GY[g101] * y0, corners[32 | g011] + Octave.GY[g011] * y1, corners[48 | g111] + Octave.GY[g111] * y1);
        }
    }

    /** One octave of a low frequency: the gradients are looked up once for all heights in one cell. */
    private static void runs(final char[] p, final float[] corners, final int a, final int floorZ, final float ax, final float az,
                             final Level level, final int start, final int end, final float factor, final float[] out, final int from) {
        final int mask = p.length - 1;
        for (int i = start; i < end; ) {
            final int floorY = level.floor[i];
            final int stop = Math.min(end, level.end[i]);
            final int b0 = p[a + floorY & mask];
            final int b1 = p[(a >>> 8) + floorY & mask];
            final int c00 = p[b0 + floorZ & mask];
            final int c01 = p[(b0 >>> 8) + floorZ & mask];
            final int c10 = p[b1 + floorZ & mask];
            final int c11 = p[(b1 >>> 8) + floorZ & mask];
            run(level.relative, level.alpha, i, stop, factor, out, from, ax, az,
                corners[c00 & 15], Octave.GY[c00 & 15], corners[16 | c10 & 15], Octave.GY[c10 & 15], corners[c01 & 15], Octave.GY[c01 & 15], corners[16 | c11 & 15], Octave.GY[c11 & 15],
                corners[32 | c00 >>> 8 & 15], Octave.GY[c00 >>> 8 & 15], corners[48 | c10 >>> 8 & 15], Octave.GY[c10 >>> 8 & 15],
                corners[32 | c01 >>> 8 & 15], Octave.GY[c01 >>> 8 & 15], corners[48 | c11 >>> 8 & 15], Octave.GY[c11 >>> 8 & 15]);
            i = stop;
        }
    }

    /** Heights in one cell: only additions and multiplications of floats, which the JIT compiler can do for several heights at once. */
    private static void run(final float[] relatives, final float[] alphas, final int start, final int end, final float factor, final float[] out, final int from,
                            final float ax, final float az, final float d000, final float g000, final float d100, final float g100, final float d010, final float g010,
                            final float d110, final float g110, final float d001, final float g001, final float d101, final float g101, final float d011, final float g011,
                            final float d111, final float g111) {
        for (int i = start; i < end; ++i) {
            final float y0 = relatives[i];
            final float y1 = y0 - 1.0F;
            out[from + i] += factor * lerp(ax, alphas[i], az, d000 + g000 * y0, d100 + g100 * y0, d010 + g010 * y1, d110 + g110 * y1,
                d001 + g001 * y0, d101 + g101 * y0, d011 + g011 * y1, d111 + g111 * y1);
        }
    }
}
