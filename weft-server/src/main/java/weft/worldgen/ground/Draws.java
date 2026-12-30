package weft.worldgen.ground;

import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.PositionalRandomFactory;
import net.minecraft.world.level.levelgen.XoroshiroRandomSource;

/** The seeds of a {@link PositionalRandomFactory}, for {@link Numbers}. */
final class Draws {

    static final int XOROSHIRO = 0;
    static final int LEGACY = 1;
    static final int OTHER = 2;
    private static final Pattern SEED = Pattern.compile("-?\\d+");

    final PositionalRandomFactory factory;
    final int kind;
    final long lo;
    final long hi;

    Draws(final PositionalRandomFactory factory) {
        this.factory = factory;
        final int kind = factory.getClass() == XoroshiroRandomSource.XoroshiroPositionalRandomFactory.class ? XOROSHIRO
            : factory.getClass() == LegacyRandomSource.LegacyPositionalRandomFactory.class ? LEGACY : OTHER;
        final long[] seeds = new long[2];
        int found = 0;
        if (kind != OTHER) { // the game tells the seeds for its own tests
            final StringBuilder text = new StringBuilder();
            factory.parityConfigString(text);
            final Matcher matcher = SEED.matcher(text);
            while (matcher.find()) {
                if (found < 2) {
                    seeds[found] = Long.parseLong(matcher.group());
                }
                ++found;
            }
        }
        this.kind = found == (kind == XOROSHIRO ? 2 : 1) ? kind : OTHER;
        this.lo = seeds[0];
        this.hi = seeds[1];
    }

    /** {@code nextFloat() < chance} is the same as {@code next24() < limit(chance)}: a float is 24 bits times 2^-24. */
    static long limit(final double chance) {
        return (long)Math.ceil(chance * 0x1.0p24);
    }
}
