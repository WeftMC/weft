package weft.worldgen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import net.minecraft.SharedConstants;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.WeftPoint;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** {@link WeftPoint} against the six functions of the climate, one after the other. */
class SingleBiomesTest {

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void theSameClimate() {
        org.junit.jupiter.api.Assumptions.assumeTrue(WeftPoint.SWITCH.enabled());
        final HolderLookup.Provider registries = VanillaRegistries.createLookup();
        final Random random = new Random(3L + Long.getLong("weft.test.seed", 0L));
        for (final ResourceKey<NoiseGeneratorSettings> key : List.of(
            NoiseGeneratorSettings.OVERWORLD, NoiseGeneratorSettings.LARGE_BIOMES, NoiseGeneratorSettings.AMPLIFIED, NoiseGeneratorSettings.NETHER, NoiseGeneratorSettings.END,
            NoiseGeneratorSettings.CAVES, NoiseGeneratorSettings.FLOATING_ISLANDS
        )) {
            final Climate.Sampler sampler = RandomState.create(registries, key, random.nextLong()).sampler();
            assertNotNull(WeftPoint.of(sampler));
            final Set<Climate.TargetPoint> different = new HashSet<>();
            for (int i = 0; i < 20_000; ++i) {
                final int range = i % 3 == 0 ? 100 : i % 3 == 1 ? 100_000 : 7_500_000;
                final int x = random.nextInt(2 * range) - range;
                final int y = random.nextInt(100) - 20;
                final int z = random.nextInt(2 * range) - range;
                final DensityFunction.SinglePointContext at = new DensityFunction.SinglePointContext(x << 2, y << 2, z << 2);
                final Climate.TargetPoint right = Climate.target(
                    (float)sampler.temperature().compute(at), (float)sampler.humidity().compute(at), (float)sampler.continentalness().compute(at), (float)sampler.erosion().compute(at),
                    (float)sampler.depth().compute(at), (float)sampler.weirdness().compute(at)
                );
                assertEquals(right, sampler.sample(x, y, z), key + " at cell " + x + " " + y + " " + z);
                different.add(right);
            }
            final boolean plain = key == NoiseGeneratorSettings.END || key == NoiseGeneratorSettings.CAVES || key == NoiseGeneratorSettings.FLOATING_ISLANDS; // one climate for all, or one number
            assertTrue(plain || different.size() > 1000, key + ": " + different.size());
        }
    }
}
