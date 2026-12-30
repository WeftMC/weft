package weft.worldgen.climate;

import weft.Verify;
import weft.worldgen.Octaves;

/** With {@code -Dweft.verify=true}: both ways, compared bit for bit. */
record CheckedOctaves(Octaves own, Octaves paper) implements Octaves {

    @Override
    public float at(final double x, final double y, final double z) {
        final float value = this.own.at(x, y, z);
        final float right = this.paper.at(x, y, z);
        Verify.check("gen.octaves.point", same(value, right) && !(Math.abs(right) > this.limit()), () -> value + ", Paper " + right + " at " + x + " " + y + " " + z);
        return value;
    }

    @Override
    public float flat(final double x, final double z) {
        final float value = this.own.flat(x, z);
        final float right = this.paper.flat(x, z);
        Verify.check("gen.octaves.flat", same(value, right) && !(Math.abs(right) > this.limit()), () -> value + ", Paper " + right + " at " + x + " " + z);
        return value;
    }

    @Override
    public void flats(final int minX, final int minZ, final float[] out) {
        this.own.flats(minX, minZ, out);
        for (int i = 0; i < 256; ++i) {
            final float value = out[i];
            final int x = minX + (i & 15);
            final int z = minZ + (i >> 4);
            final float right = this.paper.flat(x, z);
            Verify.check("gen.octaves.flats", same(value, right), () -> value + ", Paper " + right + " at " + x + " " + z);
        }
    }

    @Override
    public int layers() {
        return this.own.layers();
    }

    @Override
    public Octaves part(final int from, final int to) {
        return this.own.part(from, to); // is checked too
    }

    @Override
    public float limit() {
        return this.own.limit();
    }

    static boolean same(final float a, final float b) {
        return Float.floatToIntBits(a) == Float.floatToIntBits(b);
    }

    @Override
    public Columns columns(final double xzScale, final double yScale, final int minBlockY, final int stepBlockY, final int count) {
        final Columns own = this.own.columns(xzScale, yScale, minBlockY, stepBlockY, count);
        final Columns paper = this.paper.columns(xzScale, yScale, minBlockY, stepBlockY, count);
        return (out, from, blockX, blockZ, wanted, amplitude) -> {
            final float[] right = java.util.Arrays.copyOfRange(out, from, from + count);
            own.add(out, from, blockX, blockZ, wanted, amplitude);
            paper.add(right, 0, blockX, blockZ, wanted, amplitude);
            boolean same = true;
            for (int i = 0; i < count; ++i) {
                same &= same(out[from + i], right[i]);
            }
            Verify.check("gen.octaves.column", same, () -> "at " + blockX + " " + blockZ);
        };
    }
}
