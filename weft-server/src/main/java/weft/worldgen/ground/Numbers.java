package weft.worldgen.ground;

import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.BitRandomSource;

/** The random numbers of one place after the other, those of {@code factory.at(x, y, z)}, without the three objects that each place needs there. For one thread. */
final class Numbers {

    private static final long A = 25214903917L;
    private static final long MASK = (1L << 48) - 1L;

    private int kind;
    private long lo;
    private long hi;
    private RandomSource other;

    void at(final Draws draws, final int x, final int y, final int z) {
        this.kind = draws.kind;
        if (this.kind == Draws.OTHER) {
            this.other = draws.factory.at(x, y, z);
            return;
        }
        final long seed = Mth.getSeed(x, y, z) ^ draws.lo;
        if (this.kind == Draws.LEGACY) {
            this.lo = (seed ^ A) & MASK;
            return;
        }
        this.lo = seed;
        this.hi = draws.hi;
        if ((seed | this.hi) == 0L) {
            this.lo = -7046029254386353131L;
            this.hi = 7640891576956012809L;
        }
    }

    private long nextLong() { // xoroshiro128++
        final long s0 = this.lo;
        final long s1 = this.hi ^ s0;
        final long result = Long.rotateLeft(s0 + this.hi, 17) + s0;
        this.lo = Long.rotateLeft(s0, 49) ^ s1 ^ s1 << 21;
        this.hi = Long.rotateLeft(s1, 28);
        return result;
    }

    private long next(final int bits) { // LegacyRandomSource, up to 31 bits
        this.lo = this.lo * A + 11L & MASK;
        return this.lo >> 48 - bits;
    }

    /** The bits of the next float. */
    long next24() {
        return switch (this.kind) {
            case Draws.XOROSHIRO -> this.nextLong() >>> 40;
            case Draws.LEGACY -> this.next(24);
            default -> (long)(this.other.nextFloat() * 0x1.0p24F);
        };
    }

    float nextFloat() {
        return this.kind == Draws.OTHER ? this.other.nextFloat() : this.next24() * 5.9604645E-8F;
    }

    double nextDouble() {
        if (this.kind == Draws.XOROSHIRO) {
            return (this.nextLong() >>> 11) * BitRandomSource.DOUBLE_MULTIPLIER;
        }
        return this.kind == Draws.LEGACY ? ((this.next(26) << 27) + this.next(27)) * BitRandomSource.DOUBLE_MULTIPLIER : this.other.nextDouble();
    }
}
