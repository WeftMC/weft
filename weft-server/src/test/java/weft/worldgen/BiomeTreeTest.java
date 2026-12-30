package weft.worldgen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.datafixers.util.Pair;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.biome.BiomeTreeCheck;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.biome.MultiNoiseBiomeSourceParameterList;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import weft.worldgen.climate.BiomeTree;

/** {@link BiomeTree} against the search of Paper, with the entry that was found before. */
class BiomeTreeTest {

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static Climate.Parameter range(final Random random, final int grid) {
        final long a = (random.nextInt(2 * grid + 1) - grid) * (20000L / grid);
        final long b = random.nextInt(3) == 0 ? a : (random.nextInt(2 * grid + 1) - grid) * (20000L / grid);
        return new Climate.Parameter(Math.min(a, b), Math.max(a, b));
    }

    /** Few different numbers, so that many entries are equally near. */
    private static List<Pair<Climate.ParameterPoint, Integer>> entries(final Random random, final int count, final int grid, final int depths) {
        final List<Climate.Parameter> depth = new ArrayList<>();
        for (int i = 0; i < depths; ++i) {
            depth.add(range(random, 10));
        }
        final List<Pair<Climate.ParameterPoint, Integer>> entries = new ArrayList<>();
        for (int i = 0; i < count; ++i) {
            entries.add(Pair.of(new Climate.ParameterPoint(range(random, grid), range(random, grid), range(random, grid), range(random, grid), depth.get(random.nextInt(depths)),
                range(random, grid), random.nextInt(4) == 0 ? random.nextInt(3) * 1000L : 0L), i));
        }
        return entries;
    }

    private static long number(final Random random, final int grid) {
        return switch (random.nextInt(6)) {
            case 0 -> random.nextInt(60001) - 30000;
            case 1 -> random.nextInt(200_000_001) - 100_000_000;
            default -> (random.nextInt(2 * grid + 1) - grid) * (20000L / grid);
        };
    }

    private static int compare(final List<Pair<Climate.ParameterPoint, Integer>> entries, final Random random, final int grid, final int questions) {
        return BiomeTreeCheck.compare(entries, random, questions,
            () -> new Climate.TargetPoint(number(random, grid), number(random, grid), number(random, grid), number(random, grid), number(random, grid), number(random, grid)));
    }

    @Test
    void theSameEntryAsPaper() {
        final Random random = new Random(5L + Long.getLong("weft.test.seed", 0L));
        int ties = 0;
        for (int n = 0; n < 300; ++n) {
            final int grid = new int[] {1, 2, 4, 10, 20000}[random.nextInt(5)];
            ties += compare(entries(random, 2 + random.nextInt(random.nextInt(10) == 0 ? 1500 : 60), grid, 1 + random.nextInt(6)), random, grid, 300);
        }
        assertTrue(ties > 200, "ties " + ties);
    }

    @Test
    void theOverworld() {
        final List<Pair<Climate.ParameterPoint, Integer>> entries = new ArrayList<>();
        MultiNoiseBiomeSourceParameterList.knownPresets().get(MultiNoiseBiomeSourceParameterList.Preset.OVERWORLD).values()
            .forEach(pair -> entries.add(Pair.of(pair.getFirst(), entries.size())));
        assertEquals(1.0, entries.size() / 7600.0, 0.2);
        final Random random = new Random(6L + Long.getLong("weft.test.seed", 0L));
        compare(entries, random, 20000, 20000);
        compare(entries, random, 100, 20000);
    }

    @Test
    void numbersThatAreTooLargeGoPapersWay() {
        final Climate.Parameter zero = new Climate.Parameter(0L, 0L);
        final Climate.ParameterPoint point = new Climate.ParameterPoint(zero, zero, zero, zero, zero, new Climate.Parameter(0L, 1L << 40), 0L);
        final Climate.ParameterList<Integer> list = new Climate.ParameterList<>(List.of(Pair.of(point, 0), Pair.of(new Climate.ParameterPoint(zero, zero, zero, zero, zero, zero, 5L), 1)));
        assertFalse(BiomeTreeCheck.hasTree(list));
        assertEquals(0, list.findValue(new Climate.TargetPoint(0L, 0L, 0L, 0L, 0L, 7L)));
        final Climate.ParameterList<Integer> small = new Climate.ParameterList<>(List.of(Pair.of(new Climate.ParameterPoint(zero, zero, zero, zero, zero, zero, 9L), 0), Pair.of(new Climate.ParameterPoint(zero, zero, zero, zero, zero, zero, 5L), 1)));
        assertEquals(1, small.findValue(new Climate.TargetPoint(Long.MAX_VALUE, 0L, Long.MIN_VALUE, 0L, 0L, 7L)));
    }
}
