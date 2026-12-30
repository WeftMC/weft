package weft.worldgen.climate;

import net.minecraft.world.level.levelgen.synth.GradientNoise;
import net.minecraft.world.level.levelgen.synth.PerlinNoise;
import net.minecraft.world.level.levelgen.synth.SmearedPerlinNoise;

/** One layer of a noise: a Perlin noise with its frequency and amplitude. Read-only. */
final class Octave {

    final char[] p; // the random table in pairs, p[i] | p[i + 1] << 8: the noise always asks for two neighbours
    final double x;
    final double y;
    final double z;
    final double frequency;
    final float amplitude;
    final double fudge; // of a smeared noise, else NaN
    // the height 0.0
    final int floorY;
    final float relativeY;
    final float alphaY;

    Octave(final PerlinNoise noise, final double frequency, final float amplitude) {
        this.p = noise.moonrise$getPAdj();
        this.x = noise.weft$offsetX();
        this.y = noise.weft$offsetY();
        this.z = noise.weft$offsetZ();
        this.frequency = frequency;
        this.amplitude = amplitude;
        this.fudge = noise instanceof final SmearedPerlinNoise smeared ? smeared.weft$fudge() : Double.NaN;
        final double relative = this.y - Math.floor(this.y);
        this.floorY = (int)Math.floor(this.y);
        this.relativeY = this.gradientY(0.0, relative);
        this.alphaY = smooth((float)relative);
    }

    boolean smeared() {
        return !Double.isNaN(this.fudge);
    }

    /** The distance to the lower corners that goes to the gradients: that of a smeared noise goes in steps. */
    float gradientY(final double y, final double relative) {
        if (!this.smeared()) {
            return (float)relative;
        }
        final double limit = y >= 0.0 && y < relative ? y : relative;
        return (float)(relative - (int)Math.floor(limit / this.fudge + 1.0E-7F) * this.fudge);
    }

    /** {@code GradientNoise.wrap} */
    static double wrap(final double x) {
        return x >= -HALF && x < HALF ? x : x - Math.floor(x / 3.3554432E7 + 0.5) * 3.3554432E7;
    }

    private static final double HALF = Math.nextDown(1.6777216E7);

    static float smooth(final float x) {
        return x * x * x * (x * (x * 6.0F - 15.0F) + 10.0F);
    }

    // the 16 gradients, components are -1, 0 or 1
    static final float[] GX = new float[16];
    static final float[] GY = new float[16];
    static final float[] GZ = new float[16];
    /** Whether they are those that {@link Kernels#corner} has written out. */
    static final boolean KNOWN;

    static {
        boolean known = GradientNoise.GRADIENT.length == 16;
        for (int i = 0; i < 16 && known; ++i) {
            final GradientNoise.Gradient gradient = GradientNoise.GRADIENT[i];
            GX[i] = gradient.x();
            GY[i] = gradient.y();
            GZ[i] = gradient.z();
        }
        final float[] corner = new float[16];
        Kernels.corner(corner, 0, 3.0F, 5.0F);
        for (int i = 0; i < 16; ++i) {
            known &= corner[i] == GX[i] * 3.0F + GZ[i] * 5.0F && Math.abs(GX[i]) + Math.abs(GY[i]) + Math.abs(GZ[i]) == 2.0F;
        }
        KNOWN = known;
    }
}
