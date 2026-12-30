package weft.area;

import java.util.Arrays;
import org.jspecify.annotations.Nullable;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import weft.team.Team;

/**
 * The part that an area has of what a level may do in a tick: so many explosives, and so many inactive entities that wake up. The limits are few and for the whole level,
 * so they are handed out at the front, most of it to those that had use for it in the last tick. The sum is the limit of the level, and who gets what does not depend on
 * which area is faster. Explosives have a rule of their own, see {@link #giveTnt}.
 */
public final class Budgets {

    public static final int TNT = 0;
    public static final int ANIMALS = 1;
    public static final int VILLAGERS = 2;
    public static final int FLYING = 3;
    public static final int MONSTERS = 4;
    static final int KINDS = 5;

    private final int[] left = new int[KINDS];
    private final int[] asked = new int[KINDS]; // since the last front
    /** Of the explosives that have asked first, not more than the level lets go in a tick: how old they are, in ticks. */
    private int[] ages = {};
    private int noted;

    Budgets() {
    }

    /** Null in an undivided level: then the numbers of the level count. */
    @Nullable
    public static Budgets of(final Entity entity) {
        final Area area = entity.weft$area;
        return area != null && area.ownsLists() ? area.current().budgets : null;
    }

    /** Whoever runs the area, or each thread of its team. */
    public boolean take(final int kind) {
        if (Team.isRunning()) {
            synchronized (this) {
                return this.takeNow(kind);
            }
        }
        return this.takeNow(kind);
    }

    /**
     * The same for explosives.
     *
     * @param age in ticks, also of those in which it had to stand still
     * @param last whether it explodes if it may go on: then it needs no part of the next tick
     * @param all so many may go on in a tick in the whole level
     */
    public boolean takeTnt(final int age, final boolean last, final int all) {
        if (Team.isRunning()) {
            synchronized (this) {
                return this.takeTntNow(age, last, all);
            }
        }
        return this.takeTntNow(age, last, all);
    }

    private boolean takeTntNow(final int age, final boolean last, final int all) {
        if (!this.takeNow(TNT)) {
            if (this.noted < all) {
                this.note(age);
            }
            return false;
        }
        if (last) {
            --this.asked[TNT];
        } else if (this.noted < all) {
            this.note(age);
        }
        return true;
    }

    private void note(final int age) {
        if (this.noted == this.ages.length) {
            this.ages = Arrays.copyOf(this.ages, Math.max(16, 2 * this.noted));
        }
        this.ages[this.noted++] = age;
    }

    /** Main thread at the front: one of the explosives of the other area belongs to this one from now on, and what it had use for. */
    void takeOver(final Budgets other, final int age) {
        for (int i = 0; i < other.noted; ++i) {
            if (other.ages[i] == age) {
                other.ages[i] = other.ages[--other.noted];
                --other.asked[TNT];
                this.note(age);
                ++this.asked[TNT];
                return;
            }
        }
    }

    private boolean takeNow(final int kind) {
        ++this.asked[kind];
        if (this.left[kind] <= 0) {
            return false;
        }
        --this.left[kind];
        return true;
    }

    // ---- in the slate of the level: only the numbers of the areas, one after the other

    /** Whoever runs the area, at the beginning of its tick: its part. */
    void readFrom(final Slate slate, final int index) {
        for (int kind = 0; kind < KINDS; ++kind) {
            this.left[kind] = slate.left[index * KINDS + kind];
            this.asked[kind] = 0;
        }
        this.noted = 0;
    }

    /** At its end: what it had use for, and what is left. */
    void writeTo(final Slate slate, final int index) {
        for (int kind = 0; kind < KINDS; ++kind) {
            slate.left[index * KINDS + kind] = this.left[kind];
            slate.asked[index * KINDS + kind] = this.asked[kind];
        }
        slate.ages[index] = this.ages;
        slate.noted[index] = this.noted;
    }

    /** Main thread at the front, after Paper has counted up what the level may do. */
    static void give(final Level level, final Slate slate, final int tick) {
        giveTnt(slate, Math.max(0, level.paperConfig().fixes.maxTntPerTick));
        final int first = first(tick);
        give(slate, ANIMALS, level.wakeupInactiveRemainingAnimals, first);
        give(slate, VILLAGERS, level.wakeupInactiveRemainingVillagers, first);
        give(slate, FLYING, level.wakeupInactiveRemainingFlying, first);
        give(slate, MONSTERS, level.wakeupInactiveRemainingMonsters, first);
        Arrays.fill(slate.asked, 0, slate.count * KINDS, 0); // of those that will not run in this tick
        Arrays.fill(slate.noted, 0, slate.count, 0);
    }

    /**
     * Explosives. In Paper the first ones in the list of the level go on, as many as the limit says, and the others stand still for that tick. A cannon lights all its charges in one tick, and they have to burn
     * down together, or they do not explode together. So each area gets what it had use for in the last tick, and the whole rest too: nobody knows where the next ones are lit. If that happens in several areas in
     * one tick, it can be more than the limit, in this one tick. If there are more than the limit, it is the oldest ones of the level that go on, as in Paper: some cannons as a whole and the others later, and
     * not a part of each.
     */
    static void giveTnt(final Slate slate, final int all) {
        long asked = 0L;
        for (int i = 0; i < slate.count; ++i) {
            asked += Math.min(slate.asked[i * KINDS + TNT], all);
        }
        if (asked <= all) {
            for (int i = 0; i < slate.count; ++i) {
                slate.left[i * KINDS + TNT] = Math.min(slate.asked[i * KINDS + TNT], all) + (int)(all - asked);
            }
            return;
        }
        int count = 0;
        for (int i = 0; i < slate.count; ++i) {
            count += slate.noted[i];
        }
        final long[] oldest = new long[count];
        count = 0;
        for (int i = 0; i < slate.count; ++i) {
            for (int k = 0; k < slate.noted[i]; ++k) {
                oldest[count++] = (long)-slate.ages[i][k] << 32 | i; // of the same age those of the first area
            }
            slate.left[i * KINDS + TNT] = 0;
        }
        Arrays.sort(oldest);
        for (int k = 0; k < Math.min(count, all); ++k) {
            ++slate.left[(int)oldest[k] * KINDS + TNT];
        }
    }

    /**
     * Which area is the first one. A mob that sleeps asks every 20 ticks (ActivationRange.checkIfActive), so the first one moves on by one from one time to the next, for each of the 20 ticks. The last area always gets
     * something if there is anything, and each one is the last once in as many times as there are areas. With one area after the other, tick by tick, it would be the same few each time a mob asks if there are 20 areas, or 10, or 40.
     */
    static int first(final int tick) {
        return tick / 20 + tick % 20;
    }

    static void give(final Slate slate, final int kind, final int all, final int first) {
        final int end = slate.count * KINDS;
        long weights = 0L;
        for (int i = kind; i < end; i += KINDS) {
            weights += weight(slate.asked[i], all);
        }
        long before = 0L;
        int given = 0;
        int next = first % slate.count * KINDS + kind; // another one is the first each time: the rest of the divisions goes around
        for (int i = 0; i < slate.count; ++i) {
            before += weight(slate.asked[next], all);
            final int share = (int)(all * before / weights) - given;
            slate.left[next] = share;
            given += share;
            next = next + KINDS < end ? next + KINDS : kind;
        }
    }

    private static long weight(final int asked, final int all) {
        return 1L + 64L * Math.min(asked, all);
    }

    /** Main thread at the end: what is left of the wake-ups is there for the next ticks. */
    static void takeBack(final Level level, final Slate slate) {
        level.wakeupInactiveRemainingAnimals = left(slate, ANIMALS);
        level.wakeupInactiveRemainingVillagers = left(slate, VILLAGERS);
        level.wakeupInactiveRemainingFlying = left(slate, FLYING);
        level.wakeupInactiveRemainingMonsters = left(slate, MONSTERS);
    }

    private static int left(final Slate slate, final int kind) {
        int left = 0;
        for (int i = kind; i < slate.count * KINDS; i += KINDS) {
            left += slate.left[i];
        }
        return left;
    }
}
