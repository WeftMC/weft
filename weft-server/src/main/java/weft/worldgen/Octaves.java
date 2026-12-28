package weft.worldgen;

import org.jspecify.annotations.Nullable;
import net.minecraft.world.level.levelgen.synth.Noise;

/**
 * A noise of the game in a form that is asked for exactly the points that somebody needs, with the bits of Paper. Minecraft computes a noise in two ways that may round differently:
 * one point after the other ({@code Noise.get}, block * scale first, then * frequency), and a whole volume ({@code Noise.addToVolume}, scale * frequency first). Each has its own method
 * here. Made once per world and function, used by all threads at the same time.
 */
public interface Octaves {

    /** Null for a kind of noise that is not known. */
    static @Nullable Octaves of(final Noise noise) {
        return weft.worldgen.climate.Kernels.of(noise);
    }

    /** {@code noise.get(x, y, z)}: single questions, and noises whose coordinates are shifted. */
    float at(double x, double y, double z);

    /** {@code noise.get(x, 0.0, z)}, which is what surface rules ask for. */
    default float flat(final double x, final double z) {
        return this.at(x, 0.0, z);
    }

    /** {@link #flat} for all columns of a chunk: {@code out[z << 4 | x] = flat(minX + x, minZ + z)}. The gradients are looked up once per cell of the grid and layer, not once per column. */
    default void flats(final int minX, final int minZ, final float[] out) {
        for (int i = 0; i < 256; ++i) {
            out[i] = this.flat(minX + (i & 15), minZ + (i >> 4));
        }
    }

    /** No value is larger than this, and none smaller than its negative. */
    float limit();

    /** How many layers the noise has: {@code add} adds one after the other. */
    int layers();

    /**
     * Only the layers from from to to - 1, in the same order, with their own limit. {@code part(0, k).add} and then {@code part(k, n).add} into the same place give the bits of the whole.
     * So do the values of single layers, each added to 0, if they are summed up in the order of the layers: then the heaviest can be computed first.
     */
    Octaves part(int from, int to);

    /** For columns of points that all have the heights minBlockY, minBlockY + stepBlockY, ... What only depends on the height is computed here, once. */
    Columns columns(double xzScale, double yScale, int minBlockY, int stepBlockY, int count);

    interface Columns {

        /**
         * Does what {@code addToVolume} does for one column of a volume: adds amplitude * noise to {@code out[from + i]} for each height i, octave after octave.
         *
         * @param wanted a bit per height, the others stay as they are and cost nothing. Null: all
         */
        void add(float[] out, int from, int blockX, int blockZ, long @Nullable [] wanted, float amplitude);
    }
}
