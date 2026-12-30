package weft.worldgen;

import java.util.Set;
import net.minecraft.world.level.levelgen.densityfunction.DensityFunction;
import net.minecraft.world.level.levelgen.densityfunction.DfRewriteRule;
import net.minecraft.world.level.levelgen.densityfunction.op.CacheFunction;

/**
 * The caches in density functions. Asked for a single block, Minecraft takes the value from the volume that a cache was filled with last if the block is in it. So where a function gives other
 * last bits for a block than for a volume, the answer depends on who has asked before.
 */
public final class Caches {

    private Caches() {
    }

    /** Adds the inputs of all caches in a function. Equal inputs share one cache, as in {@code DensityFunctionCompiler}. */
    public static void find(final DensityFunction function, final Set<DensityFunction> out) {
        new DfRewriteRule() {
            @Override
            public DensityFunction rewrite(final DensityFunction function) {
                final DensityFunction inlined = INLINE_REFERENCE.rewrite(function);
                if (inlined != function) {
                    this.rewrite(inlined);
                } else if (!(function instanceof final CacheFunction cache)) {
                    function.rewriteChildren(this);
                } else if (out.add(cache.input())) {
                    this.rewrite(cache.input());
                }
                return function; // nothing is changed, so nothing is made anew
            }
        }.rewrite(function);
    }
}
