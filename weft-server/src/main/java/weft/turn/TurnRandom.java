package weft.turn;

import ca.spottedleaf.moonrise.common.util.ThreadUnsafeRandom;
import ca.spottedleaf.moonrise.common.util.TickThread;
import net.minecraft.world.level.levelgen.RandomSupport;
import org.jspecify.annotations.Nullable;
import weft.entity.RandomState;

/**
 * A random generator that everybody shares, like {@code Level.random}. In a {@link Turn} with numbers of its own
 * ({@link Turn#ownRandom}) it hands out those, and a thread that ticks nothing has its own. Otherwise it is Paper's generator.
 */
public class TurnRandom extends ThreadUnsafeRandom {

    public TurnRandom(final long seed) {
        super(seed);
    }

    /**
     * For the threads that tick nothing. The workers that make chunks create animals too, several of them at once, and a draw only reads and writes a field:
     * a worker that stops between the two sets the generator back, and numbers that somebody else had come a second time. Two animals had the same UUID that
     * way, and the second did not come into the world.
     */
    private static final ThreadLocal<ThreadUnsafeRandom> ELSEWHERE = ThreadLocal.withInitial(() -> new ThreadUnsafeRandom(RandomSupport.generateUniqueSeed()));

    /** Whose numbers this thread gets, or null for those of this generator. */
    @Nullable
    private static ThreadUnsafeRandom other() {
        if (Turns.haveOwnRandom()) {
            final ThreadUnsafeRandom random = Turn.currentRandom();
            if (random != null) {
                return random;
            }
        }
        return TickThread.isTickThread() ? null : ELSEWHERE.get();
    }

    // Whoever takes numbers back means those of the turn

    @Override
    public RandomState weft$state() {
        final ThreadUnsafeRandom random = other();
        if (random == null) {
            return super.weft$state();
        }
        final RandomState state = random.weft$state();
        return new RandomState(this, state.value(), state.hasGaussian(), state.gaussian());
    }

    @Override
    public void weft$restore(final RandomState state) {
        final ThreadUnsafeRandom random = other();
        if (random == null) {
            super.weft$restore(state);
        } else {
            random.weft$restore(new RandomState(random, state.value(), state.hasGaussian(), state.gaussian()));
        }
    }

    @Override
    public long weft$value() {
        final ThreadUnsafeRandom random = other();
        return random == null ? super.weft$value() : random.weft$value();
    }

    @Override
    public void weft$value(final long value) {
        final ThreadUnsafeRandom random = other();
        if (random == null) {
            super.weft$value(value);
        } else {
            random.weft$value(value);
        }
    }

    @Override
    public int next(final int bits) {
        final ThreadUnsafeRandom random = other();
        return random == null ? super.next(bits) : random.next(bits);
    }

    @Override
    public int nextInt() {
        final ThreadUnsafeRandom random = other();
        return random == null ? super.nextInt() : random.nextInt();
    }

    @Override
    public double nextGaussian() {
        final ThreadUnsafeRandom random = other();
        return random == null ? super.nextGaussian() : random.nextGaussian();
    }
}
