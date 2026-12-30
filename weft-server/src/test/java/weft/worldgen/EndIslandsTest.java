package weft.worldgen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Random;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;
import net.minecraft.world.level.levelgen.synth.SimplexNoise;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import weft.worldgen.climate.EndIslands;

/** {@link EndIslands} against the function of the game, with Paper's fix for far islands and without. */
class EndIslandsTest {

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        io.papermc.paper.configuration.GlobalConfigTestingBase.setupGlobalConfigForTest(net.minecraft.core.RegistryAccess.EMPTY);
    }

    @Test
    void theSameIslands() throws ReflectiveOperationException {
        final Random random = new Random(9L + Long.getLong("weft.test.seed", 0L));
        final int[] edges = {0, -1, 7, 8, -8, 16 * 64, -16 * 64, 16 * 65, 29_999_999, -30_000_000, Integer.MAX_VALUE, Integer.MIN_VALUE, 3_000_000};
        final var misc = io.papermc.paper.configuration.GlobalConfiguration.get().misc;
        final boolean before = misc.fixFarEndTerrainGeneration;
        int islands = 0;
        int none = 0;
        try {
            for (int n = 0; n < 4; ++n) {
                misc.fixFarEndTerrainGeneration = (n & 1) == 0;
                final DensityFunction function = DensityFunctions.endIslands(random.nextLong());
                final Field field = function.getClass().getDeclaredField("islandNoise");
                field.setAccessible(true);
                final SimplexNoise noise = (SimplexNoise)field.get(function);
                final Method paper = function.getClass().getDeclaredMethod("getHeightValue", SimplexNoise.class, int.class, int.class);
                paper.setAccessible(true);
                final EndIslands own = new EndIslands(noise);
                for (int t = 0; t < 20_000; ++t) {
                    final int range = t % 3 == 0 ? 3000 : t % 3 == 1 ? 60_000 : 30_000_000;
                    final int x = t % 10 == 0 ? edges[random.nextInt(edges.length)] : random.nextInt(2 * range) - range;
                    final int z = t % 11 == 0 ? edges[random.nextInt(edges.length)] : random.nextInt(2 * range) - range;
                    final float right = (float)paper.invoke(null, noise, x / 8, z / 8);
                    assertEquals(right, own.height(x / 8, z / 8), "at " + x + " " + z);
                    assertEquals((right - 8.0) / 128.0, function.compute(new DensityFunction.SinglePointContext(x, 5, z)), "at " + x + " " + z);
                    islands += right > -100.0F ? 1 : 0;
                    none += right != right ? 1 : 0;
                }
            }
        } finally {
            misc.fixFarEndTerrainGeneration = before;
        }
        assertTrue(islands > 5000, "places near islands: " + islands);
        assertTrue(none > 100, "places without a number: " + none);
    }
}
