package weft.worldgen.climate;

import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.NoiseBiomeResolver;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.biome.MultiNoiseBiomeSource;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import org.jspecify.annotations.Nullable;
import weft.Switch;
import weft.Verify;
import weft.Weft;
import weft.worldgen.NoiseStep;
import weft.worldgen.Steps;

/**
 * The biome at one place: where a structure starts, which carvers a chunk has, the search for a biome. Every question computes the climate of its place once, with all that its six numbers
 * have in common computed once too: Paper's way without caches computes the shift of the noises for each of them and three of them again for the depth.
 *
 * @param paper the sampler for places that no step knows; null for one that is made for each question, as several threads may ask at once
 */
public record SingleBiomes(MultiNoiseBiomeSource source, RandomState random, Climate.@Nullable Sampler paper) implements NoiseBiomeResolver {

    public static final Switch SWITCH = Switch.of("gen.singlebiome", true);

    /** Null: Paper has to do it. */
    public static @Nullable NoiseBiomeResolver of(final BiomeSource source, final RandomState random, final Climate.@Nullable Sampler paper) {
        return SWITCH.on() && source.getClass() == MultiNoiseBiomeSource.class ? new SingleBiomes((MultiNoiseBiomeSource)source, random, paper) : null;
    }

    @Override
    public Holder<Biome> getNoiseBiome(final int quartX, final int quartY, final int quartZ) {
        final Steps steps = Steps.of(this.random);
        final NoiseStep noise = steps == null ? null : steps.noise();
        final float[] out = new float[6];
        Climate.TargetPoint target;
        if (noise != null && noise.climate(quartX, quartZ, quartY, 1, out)) {
            target = Climate.target(out[0], out[1], out[2], out[3], out[5], out[4]);
        } else {
            target = (this.paper != null ? this.paper : this.random.createClimateSampler(SamplerContext.builder().enableCaches().build())).sample(quartX, quartY, quartZ);
        }
        if (Weft.VERIFY) {
            final Climate.TargetPoint right = (this.paper != null ? this.paper : this.random.createClimateSampler(SamplerContext.EMPTY_UNCACHED)).sample(quartX, quartY, quartZ);
            final Climate.TargetPoint own = target;
            Verify.check("gen.singlebiome", right.equals(own), () -> "at cell " + quartX + " " + quartY + " " + quartZ + ": " + own + ", Paper " + right);
        }
        return this.source.getNoiseBiome(target);
    }
}
