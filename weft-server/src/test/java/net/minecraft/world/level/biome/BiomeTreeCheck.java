package net.minecraft.world.level.biome;

import com.mojang.datafixers.util.Pair;
import java.util.List;
import java.util.Random;
import java.util.function.Supplier;
import org.junit.jupiter.api.Assertions;
import weft.worldgen.climate.BiomeTree;

/** For the test of {@link BiomeTree}: the tree of the game cannot be seen from other packages. */
public final class BiomeTreeCheck {

    private BiomeTreeCheck() {
    }

    /** Asks both trees the same questions, with the entry that was found before. @return how often that entry decided between equally near ones */
    public static <T> int compare(final List<Pair<Climate.ParameterPoint, T>> entries, final Random random, final int questions, final Supplier<Climate.TargetPoint> places) {
        final Climate.ParameterList<T> list = new Climate.ParameterList<>(entries);
        final Climate.RTree<T> index = list.index;
        final BiomeTree tree = index.weft$tree();
        Assertions.assertNotNull(tree);
        Climate.RTree.Leaf<T> last = null;
        index.lastResult.set(null);
        int ties = 0;
        for (int i = 0; i < questions; ++i) {
            if (random.nextInt(50) == 0) {
                last = random.nextBoolean() ? null : index.weft$leaf(random.nextInt(entries.size()));
                index.lastResult.set(last);
            }
            final Climate.TargetPoint at = places.get();
            final Climate.RTree.Leaf<T> right = index.weft$paper(at, last);
            Assertions.assertSame(right, index.weft$leaf(tree.nearest(last == null ? -1 : last.weft$place, at)));
            Assertions.assertSame(right.value, list.findValueIndex(at)); // with the switch on this is the same search
            Assertions.assertSame(right, index.lastResult.get());
            ties += last != null && right == last && index.weft$paper(at, null) != last ? 1 : 0;
            last = right;
        }
        return ties;
    }

    public static boolean hasTree(final Climate.ParameterList<?> list) {
        return list.index.weft$tree() != null;
    }
}
