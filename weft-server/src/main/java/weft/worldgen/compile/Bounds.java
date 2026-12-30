package weft.worldgen.compile;

import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.densityfunction.op.RoundFunction;

/**
 * The operations on limits: from the lowest and the highest value that the inputs of a node can have at a height to those of the node. Where both limits of all inputs are the same number
 * this is the operation of the game itself, and the result is its value, bit for bit except for the sign of a zero. So one pass over a column gives the values where everything is known, and
 * limits everywhere else.
 */
final class Bounds {

    private Bounds() {
    }

    /** More than what a few roundings of numbers of this size can change. */
    static final float RESERVE = 1.0E-6F;

    /**
     * How far a value between the corners of a cell can lie outside of what the corners have: two weighted sums with four roundings each, and the steps from block to block. Next to 0 numbers do
     * not get finer any more, there roundings are as large as the numbers. The weights are rounded too, so equal corners do not say that the same number is between them, except for 0.
     */
    static float between(final float lo, final float hi, final int cellY) {
        return lo == 0.0F && hi == 0.0F ? 0.0F : Math.max(Math.abs(lo), Math.abs(hi)) * ((16 + 4 * cellY) * 0x1p-24F) + Float.MIN_NORMAL;
    }

    static float[] limits(final Node n) {
        return switch (n.op) {
            case CONST -> new float[] {n.a, n.a};
            case GRADIENT -> {
                final Node.Gradient gradient = (Node.Gradient)n.ref;
                // rounding keeps the order of the steps, so the first and the last one are the limits
                final int range = gradient.to() - gradient.from();
                if (range != (long)gradient.to() - gradient.from()) {
                    throw new Node.Unknown("a gradient over more than an int");
                }
                final float last = gradient.fromValue() + range * ((gradient.toValue() - gradient.fromValue()) / range);
                yield new float[] {Math.min(gradient.fromValue(), last), Math.max(gradient.fromValue(), last)};
            }
            case NOISE, SHIFTED -> {
                final float limit = ((Node.Source)n.ref).octaves().limit();
                yield new float[] {-limit, limit};
            }
            case SHIFT_B -> {
                final float limit = ((Node.Source)n.ref).octaves().limit() * 4.0F;
                yield new float[] {-limit, limit};
            }
            case ISLANDS -> new float[] {-0.84375F, 0.5625F};
            case OLD_ALPHA -> new float[] {0.0F, 1.0F};
            case OLD_OFFSET -> new float[] {-64.0F, 64.0F}; // the height / 128 - 1, and Blending.plain has looked at the heights
            case POINT -> new float[] {0.0F, ((Node.Point)n.ref).function().metric().compute(0x1p31F, 0x1p31F, 0x1p31F)}; // the point may be anywhere, more is not possible
            case SURFACE -> {
                final Node.Surface surface = (Node.Surface)n.ref;
                yield new float[] {surface.lower(), Math.max(surface.lower(), n.in[1].hi + Math.abs(n.in[1].hi) * RESERVE)};
            }
            case INTERPOLATED -> {
                final float reserve = between(n.in[0].lo, n.in[0].hi, (int)n.b);
                yield new float[] {n.in[0].lo - reserve, n.in[0].hi + reserve};
            }
            case BEARD -> new float[] {-1.0E6F, 1.0E6F}; // a sum of small numbers, one per piece of a structure nearby
            case SPLINE -> ((Spline)n.ref).limits(n.in);
            default -> {
                final float[][] lo = new float[n.in.length][];
                final float[][] hi = new float[n.in.length][];
                for (int i = 0; i < lo.length; ++i) {
                    lo[i] = new float[] {n.in[i].lo};
                    hi[i] = new float[] {n.in[i].hi};
                }
                final float[] outLo = new float[1];
                final float[] outHi = new float[1];
                compute(n, lo, hi, outLo, outHi, 0, 1);
                yield new float[] {outLo[0], outHi[0]};
            }
        };
    }

    /**
     * Computes a node for the places from..to-1.
     *
     * @param lo the lower limits of the inputs, one array per input
     * @param hi the upper limits; the same array if the input has only one value at each place
     * @param outHi the same array as outLo if all inputs have only one value at each place
     */
    static void compute(final Node n, final float[][] lo, final float[][] hi, final float[] outLo, final float[] outHi, final int from, final int to) {
        final boolean one = outLo == outHi;
        final float[] al = lo[0];
        final float[] ah = hi[0];
        switch (n.op) {
            case ADD -> {
                add(al, lo[1], outLo, from, to);
                if (!one) {
                    add(ah, hi[1], outHi, from, to);
                }
            }
            case SUB -> {
                sub(al, hi[1], outLo, from, to);
                if (!one) {
                    sub(ah, lo[1], outHi, from, to);
                }
            }
            case MUL -> {
                if (one) {
                    mul(al, lo[1], outLo, from, to);
                } else if (n.in[1].constant() && n.in[1].a >= 0.0F) {
                    mul(al, lo[1], outLo, from, to);
                    mul(ah, lo[1], outHi, from, to);
                } else if (n.in[1].constant()) {
                    mul(ah, lo[1], outLo, from, to);
                    mul(al, lo[1], outHi, from, to);
                } else {
                    product(al, ah, lo[1], hi[1], outLo, outHi, from, to);
                }
            }
            case DIV -> {
                if (!(n.in[1].lo > 1.0E-20F || n.in[1].hi < -1.0E-20F)) {
                    throw new Node.Unknown("division by something that may be 0");
                }
                quotient(al, ah, lo[1], hi[1], outLo, outHi, from, to);
            }
            case MIN -> {
                min(al, lo[1], outLo, from, to);
                if (!one) {
                    min(ah, hi[1], outHi, from, to);
                }
            }
            case MAX -> {
                max(al, lo[1], outLo, from, to);
                if (!one) {
                    max(ah, hi[1], outHi, from, to);
                }
            }
            case ABS -> abs(al, ah, outLo, outHi, from, to);
            case SQUARE -> {
                abs(al, ah, outLo, outHi, from, to);
                mul(outLo, outLo, outLo, from, to);
                if (!one) {
                    mul(outHi, outHi, outHi, from, to);
                }
            }
            case NEGATE -> {
                for (int i = from; i < to; ++i) {
                    final float least = -ah[i];
                    final float most = -al[i];
                    outLo[i] = least;
                    outHi[i] = most;
                }
            }
            case SQUEEZE -> {
                for (int i = from; i < to; ++i) {
                    final float least = squeeze(al[i]);
                    final float most = squeeze(ah[i]);
                    final float reserve = al[i] == ah[i] ? 0.0F : RESERVE;
                    outLo[i] = least - Math.abs(least) * reserve;
                    outHi[i] = most + Math.abs(most) * reserve;
                }
            }
            case CUBE, SQRT, LOG, SIGN, LEAKY, CLAMP -> {
                if (n.op == Node.Op.SQRT && !(n.in[0].lo >= 0.0F) || n.op == Node.Op.LOG && !(n.in[0].lo > 1.0E-20F)) {
                    throw new Node.Unknown(n.op + " of something that may be negative");
                }
                rising(n, al, outLo, from, to);
                if (!one) {
                    rising(n, ah, outHi, from, to);
                }
            }
            case ROUND -> {
                if (!n.in[1].constant()) {
                    throw new Node.Unknown("rounding to a changing multiple");
                }
                final RoundFunction.Type type = (RoundFunction.Type)n.ref;
                for (int i = from; i < to; ++i) {
                    final float least = round(al[i], n.in[1].a, type);
                    final float most = round(ah[i], n.in[1].a, type);
                    outLo[i] = least;
                    outHi[i] = most;
                }
            }
            case POW -> {
                if (!(n.in[0].lo > 1.0E-20F)) {
                    throw new Node.Unknown("power of something that may be negative");
                }
                for (int i = from; i < to; ++i) {
                    final float x = pow(al[i], lo[1][i]);
                    if (al[i] == ah[i] && lo[1][i] == hi[1][i]) {
                        outLo[i] = x;
                        outHi[i] = x;
                        continue;
                    }
                    final float y = pow(al[i], hi[1][i]);
                    final float z = pow(ah[i], lo[1][i]);
                    final float w = pow(ah[i], hi[1][i]);
                    outLo[i] = Math.min(Math.min(x, y), Math.min(z, w)) * (1.0F - RESERVE);
                    outHi[i] = Math.max(Math.max(x, y), Math.max(z, w)) * (1.0F + RESERVE);
                }
            }
            case RANGE -> {
                final float min = n.a;
                final float max = n.b;
                final float[] insideLo = lo[1];
                final float[] insideHi = hi[1];
                final float[] outsideLo = lo[2];
                final float[] outsideHi = hi[2];
                for (int i = from; i < to; ++i) {
                    final boolean inside = al[i] >= min && ah[i] < max;
                    final boolean outside = ah[i] < min || al[i] >= max;
                    final float least = inside ? insideLo[i] : outside ? outsideLo[i] : Math.min(insideLo[i], outsideLo[i]);
                    final float most = inside ? insideHi[i] : outside ? outsideHi[i] : Math.max(insideHi[i], outsideHi[i]);
                    outLo[i] = least;
                    outHi[i] = most;
                }
            }
            case SELECT -> {
                final float[] thresholds = (float[])n.ref;
                for (int i = from; i < to; ++i) {
                    int k = select(thresholds, al[i]);
                    final int last = al[i] == ah[i] ? k : select(thresholds, ah[i]);
                    float least = lo[k + 1][i];
                    float most = hi[k + 1][i];
                    while (++k <= last) {
                        least = Math.min(least, lo[k + 1][i]);
                        most = Math.max(most, hi[k + 1][i]);
                    }
                    outLo[i] = least;
                    outHi[i] = most;
                }
            }
            case LERP -> lerp(al, ah, lo[1], hi[1], lo[2], hi[2], outLo, outHi, from, to);
            default -> throw new IllegalStateException(n.op.toString());
        }
    }

    private static void add(final float[] a, final float[] b, final float[] out, final int from, final int to) {
        for (int i = from; i < to; ++i) {
            out[i] = a[i] + b[i];
        }
    }

    private static void sub(final float[] a, final float[] b, final float[] out, final int from, final int to) {
        for (int i = from; i < to; ++i) {
            out[i] = a[i] - b[i];
        }
    }

    private static void mul(final float[] a, final float[] b, final float[] out, final int from, final int to) {
        for (int i = from; i < to; ++i) {
            out[i] = a[i] * b[i];
        }
    }

    private static void min(final float[] a, final float[] b, final float[] out, final int from, final int to) {
        for (int i = from; i < to; ++i) {
            out[i] = b[i] < a[i] ? b[i] : a[i];
        }
    }

    private static void max(final float[] a, final float[] b, final float[] out, final int from, final int to) {
        for (int i = from; i < to; ++i) {
            out[i] = b[i] > a[i] ? b[i] : a[i];
        }
    }

    private static void product(final float[] al, final float[] ah, final float[] bl, final float[] bh, final float[] outLo, final float[] outHi, final int from, final int to) {
        for (int i = from; i < to; ++i) {
            final float a = al[i] * bl[i];
            final float b = al[i] * bh[i];
            final float c = ah[i] * bl[i];
            final float d = ah[i] * bh[i];
            outLo[i] = Math.min(Math.min(a, b), Math.min(c, d));
            outHi[i] = Math.max(Math.max(a, b), Math.max(c, d));
        }
    }

    private static void quotient(final float[] al, final float[] ah, final float[] bl, final float[] bh, final float[] outLo, final float[] outHi, final int from, final int to) {
        for (int i = from; i < to; ++i) {
            final float a = al[i] / bl[i];
            final float b = al[i] / bh[i];
            final float c = ah[i] / bl[i];
            final float d = ah[i] / bh[i];
            outLo[i] = Math.min(Math.min(a, b), Math.min(c, d));
            outHi[i] = Math.max(Math.max(a, b), Math.max(c, d));
        }
    }

    private static void abs(final float[] al, final float[] ah, final float[] outLo, final float[] outHi, final int from, final int to) {
        for (int i = from; i < to; ++i) {
            final float l = al[i];
            final float h = ah[i];
            outLo[i] = Math.max(Math.max(l, -h), 0.0F);
            outHi[i] = Math.max(-l, h);
        }
    }

    private static void rising(final Node n, final float[] a, final float[] out, final int from, final int to) {
        switch (n.op) {
            case CUBE -> {
                for (int i = from; i < to; ++i) {
                    out[i] = a[i] * a[i] * a[i];
                }
            }
            case LEAKY -> {
                final float factor = n.a;
                for (int i = from; i < to; ++i) {
                    out[i] = a[i] > 0.0F ? a[i] : a[i] * factor;
                }
            }
            case CLAMP -> {
                final float min = n.a;
                final float max = n.b;
                for (int i = from; i < to; ++i) {
                    out[i] = Math.clamp(a[i], min, max);
                }
            }
            default -> {
                for (int i = from; i < to; ++i) {
                    out[i] = rising(n, a[i]);
                }
            }
        }
    }

    private static float rising(final Node n, final float value) {
        return switch (n.op) {
            case SQRT -> Mth.sqrt(value);
            case LOG -> (float)Math.log(value);
            case SIGN -> Math.signum(value);
            default -> throw new IllegalStateException(n.op.toString());
        };
    }

    private static void lerp(final float[] al, final float[] ah, final float[] fl, final float[] fh, final float[] sl, final float[] sh, final float[] outLo, final float[] outHi, final int from, final int to) {
        for (int i = from; i < to; ++i) {
            final float a = al[i];
            float least;
            float most;
            if (a == ah[i]) {
                if (a == 0.0F) {
                    least = fl[i];
                    most = fh[i];
                } else if (a == 1.0F) {
                    least = sl[i];
                    most = sh[i];
                } else if (fl[i] == fh[i] && sl[i] == sh[i]) {
                    least = most = lerp(a, fl[i], sl[i]);
                } else if (a > 0.0F && a < 1.0F) {
                    final float reserve = Math.max(Math.max(Math.abs(fl[i]), Math.abs(fh[i])), Math.max(Math.abs(sl[i]), Math.abs(sh[i]))) * RESERVE;
                    least = lerp(a, fl[i], sl[i]) - reserve;
                    most = lerp(a, fh[i], sh[i]) + reserve;
                } else {
                    final float p = a * (sl[i] - fh[i]);
                    final float q = a * (sh[i] - fl[i]);
                    least = fl[i] + Math.min(p, q);
                    most = fh[i] + Math.max(p, q);
                }
            } else {
                least = Math.min(fl[i], sl[i]);
                most = Math.max(fh[i], sh[i]);
                if (a >= 0.0F && ah[i] <= 1.0F) {
                    final float reserve = Math.max(Math.abs(least), Math.abs(most)) * RESERVE;
                    least -= reserve;
                    most += reserve;
                } else { // alpha can be 0 or 1 too, so all of them
                    final float dl = sl[i] - fh[i];
                    final float dh = sh[i] - fl[i];
                    least = Math.min(least, fl[i] + Math.min(Math.min(a * dl, a * dh), Math.min(ah[i] * dl, ah[i] * dh)));
                    most = Math.max(most, fh[i] + Math.max(Math.max(a * dl, a * dh), Math.max(ah[i] * dl, ah[i] * dh)));
                }
            }
            outLo[i] = least;
            outHi[i] = most;
        }
    }

    static float lerp(final float alpha, final float first, final float second) {
        return first + alpha * (second - first);
    }

    static float squeeze(final float value) {
        final float v = value < -1.0F ? -1.0F : Math.min(value, 1.0F);
        return v / 2.0F - v * v * v / 24.0F;
    }

    static float pow(final float base, final float exponent) {
        return (float)Math.pow(base, exponent);
    }

    static float round(final float value, final float multiple, final RoundFunction.Type type) {
        if (multiple == 0.0F) {
            return value;
        }
        final float v = value / multiple;
        return switch (type) {
            case FLOOR -> (float)Math.floor(v);
            case ROUND -> Math.round(v);
            case CEIL -> (float)Math.ceil(v);
            case TRUNCATE -> v > 0.0F ? (float)Math.floor(v) : (float)Math.ceil(v);
        } * multiple;
    }

    static int select(final float[] thresholds, final float value) {
        for (int i = 0; i < thresholds.length; ++i) {
            if (value < thresholds[i]) {
                return i;
            }
        }
        return thresholds.length;
    }

    /** One value from the values of the inputs. */
    static float value(final Node n, final float x, final float y) {
        return switch (n.op) {
            case ADD -> x + y;
            case SUB -> x - y;
            case MUL -> x * y;
            case DIV -> x / y;
            case MIN -> y < x ? y : x;
            case MAX -> y > x ? y : x;
            case ABS -> Math.abs(x);
            case SQUARE -> x * x;
            case CUBE -> x * x * x;
            case NEGATE -> -x;
            case SQUEEZE -> squeeze(x);
            case LEAKY -> x > 0.0F ? x : x * n.a;
            case CLAMP -> Math.clamp(x, n.a, n.b);
            case POW -> pow(x, y);
            case ROUND -> round(x, y, (RoundFunction.Type)n.ref);
            default -> rising(n, x);
        };
    }
}
