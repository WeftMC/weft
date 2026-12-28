package weft.worldgen.climate;

import org.jspecify.annotations.Nullable;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.synth.NoiseStack;
import weft.worldgen.Octaves;

/** Paper's own code for the same questions: with the switch off, and for the checks. */
record AskedOctaves(NoiseStack noise, float limit) implements Octaves {

    @Override
    public float at(final double x, final double y, final double z) {
        return this.noise.get(x, y, z);
    }

    @Override
    public int layers() {
        return this.noise.weft$layers();
    }

    @Override
    public Octaves part(final int from, final int to) {
        return java.util.Objects.requireNonNull(Kernels.of(this.noise, from, to));
    }

    @Override
    public Columns columns(final double xzScale, final double yScale, final int minBlockY, final int stepBlockY, final int count) {
        return (out, from, blockX, blockZ, wanted, amplitude) -> {
            final DensityBuffer buffer = DensityBuffer.createUnpooled(count);
            System.arraycopy(out, from, buffer.values, 0, count);
            this.noise.addToVolume(buffer, new DensityVolume(1, count, 1, blockX, minBlockY, blockZ, 1, stepBlockY, 1), xzScale, yScale, amplitude);
            for (int i = 0; i < count; ++i) {
                if (wanted == null || (wanted[i >> 6] >>> i & 1L) != 0L) {
                    out[from + i] = buffer.values[i];
                }
            }
        };
    }
}
