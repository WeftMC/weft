package weft.area;

import ca.spottedleaf.moonrise.common.util.TickThread;
import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.opentest4j.TestAbortedException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** What the main thread hands out before the areas and takes back afterwards, and threads that stay awake for a while. */
class SlateTest {

    private static Slate slate(final int areas) {
        final Slate slate = new Slate();
        slate.count = areas;
        slate.asked = new int[areas * Budgets.KINDS + 3];
        slate.left = new int[areas * Budgets.KINDS + 3];
        slate.ages = new int[areas][];
        slate.noted = new int[areas];
        return slate;
    }

    @Test
    void budgetsAreHandedOutToTheLast() {
        final SplittableRandom random = new SplittableRandom(4);
        for (int round = 0; round < 20_000; ++round) {
            final int areas = 1 + random.nextInt(40);
            final int kind = random.nextInt(Budgets.KINDS);
            final int all = random.nextInt(4) == 0 ? 0 : random.nextInt(200);
            final int tick = random.nextInt(1 << 30);
            final Slate slate = slate(areas);
            final int[] asked = new int[areas];
            for (int i = 0; i < areas; ++i) {
                slate.asked[i * Budgets.KINDS + kind] = asked[i] = random.nextInt(3) == 0 ? random.nextInt(300) : 0;
            }
            Budgets.give(slate, kind, all, tick);
            // the rule as it was before there were tables: around once, beginning with another area each tick
            long weights = 0L;
            for (final int one : asked) {
                weights += 1L + 64L * Math.min(one, all);
            }
            long before = 0L;
            int given = 0;
            for (int i = 0; i < areas; ++i) {
                final int area = (tick % areas + i) % areas;
                before += 1L + 64L * Math.min(asked[area], all);
                final int share = (int)(all * before / weights) - given;
                given += share;
                assertEquals(share, slate.left[area * Budgets.KINDS + kind]);
            }
            assertEquals(all, given);
        }
    }

    /**
     * A mob that sleeps far from all players asks every 20 ticks whether it may wake up for a while. However many areas there are, whatever the others ask for, and in whichever of the 20 ticks it asks: its area gets
     * something at least once in as many times as there are areas, and all together never get more than there is.
     */
    @Test
    void whoAsksEveryTwentyTicksGetsItsTurn() {
        final SplittableRandom random = new SplittableRandom(5);
        for (int areas = 1; areas <= 120; ++areas) {
            final Slate slate = slate(areas);
            final int start = random.nextInt(100_000_000);
            for (int phase = 0; phase < 20; ++phase) {
                final int[] asked = new int[areas];
                for (int i = 0; i < areas; ++i) {
                    asked[i] = phase % 2 == 0 || random.nextInt(3) > 0 ? 0 : random.nextInt(30);
                }
                final int[] turns = new int[areas];
                for (int time = 0; time < areas; ++time) {
                    final int all = 1 + random.nextInt(4);
                    for (int i = 0; i < areas; ++i) {
                        slate.asked[i * Budgets.KINDS + Budgets.ANIMALS] = asked[i];
                    }
                    Budgets.give(slate, Budgets.ANIMALS, all, Budgets.first(start + 20 * time + phase));
                    int sum = 0;
                    for (int i = 0; i < areas; ++i) {
                        final int left = slate.left[i * Budgets.KINDS + Budgets.ANIMALS];
                        assertTrue(left >= 0);
                        sum += left;
                        turns[i] += left > 0 ? 1 : 0;
                    }
                    assertEquals(all, sum);
                }
                for (int i = 0; i < areas; ++i) {
                    assertTrue(turns[i] > 0, "area " + i + " of " + areas + " gets nothing in " + areas + " times, tick " + phase + " of 20");
                }
            }
        }
    }

    /** One of the explosives: in which area it burns, when it was lit, and when it has exploded. */
    private static final class Charge {
        final int area;
        final int lit;
        int fuse = FUSE;
        int fusePaper = FUSE;
        int gone = -1;
        int gonePaper = -1;

        Charge(final int area, final int lit) {
            this.area = area;
            this.lit = lit;
        }
    }

    private static final int FUSE = 20;

    /**
     * Cannons that are all in areas of their own, beside Paper, where the first ones in the list of the level burn down.
     *
     * @param cannons for each: the area, the tick, how many charges
     * @return the most that have burned in one tick that was not the first one of a cannon
     */
    private static int burnDown(final int areas, final int all, final int[][] cannons, final List<List<Charge>> burned) {
        final Slate slate = slate(areas);
        final Budgets[] budgets = new Budgets[areas];
        for (int i = 0; i < areas; ++i) {
            budgets[i] = new Budgets();
        }
        final List<Charge> list = new ArrayList<>(); // in the order in which they were lit, as in the list of a level
        int most = 0;
        for (int tick = 0; tick < 4000; ++tick) {
            boolean isFirst = false;
            for (final int[] cannon : cannons) {
                if (cannon[1] == tick) {
                    isFirst = true;
                    final List<Charge> charges = new ArrayList<>();
                    for (int i = 0; i < cannon[2]; ++i) {
                        charges.add(new Charge(cannon[0], tick));
                    }
                    burned.add(charges);
                    list.addAll(charges);
                }
            }
            Budgets.giveTnt(slate, all);
            Arrays.fill(slate.asked, 0);
            int now = 0;
            int nowPaper = 0;
            for (int i = 0; i < areas; ++i) {
                budgets[i].readFrom(slate, i);
            }
            for (final Charge charge : list) {
                if (charge.gone < 0 && budgets[charge.area].takeTnt(tick - charge.lit, charge.fuse <= 1, all)) {
                    ++now;
                    if (--charge.fuse == 0) {
                        charge.gone = tick;
                    }
                }
                if (charge.gonePaper < 0 && ++nowPaper <= all && --charge.fusePaper == 0) {
                    charge.gonePaper = tick;
                }
            }
            for (int i = 0; i < areas; ++i) {
                budgets[i].writeTo(slate, i);
            }
            if (!isFirst) {
                most = Math.max(most, now);
            }
            list.removeIf(charge -> charge.gone >= 0 && charge.gonePaper >= 0);
        }
        assertTrue(list.isEmpty(), () -> list.size() + " never explode");
        return most;
    }

    private static Map<Integer, Integer> ticks(final List<Charge> charges, final boolean paper) {
        final Map<Integer, Integer> ticks = new TreeMap<>();
        for (final Charge charge : charges) {
            ticks.merge(paper ? charge.gonePaper : charge.gone, 1, Integer::sum);
        }
        return ticks;
    }

    /** All charges of a cannon are lit in one tick, and only if they explode in one tick too does the shot fly as far as in Paper. */
    @Test
    void theChargesOfACannonBurnDownTogether() {
        for (int areas = 1; areas <= 40; ++areas) {
            for (final int charges : new int[] {2, 32, 99, 100}) {
                final List<List<Charge>> burned = new ArrayList<>();
                burnDown(areas, 100, new int[][] {{areas / 2, 3, charges}, {areas - 1, 60, charges}}, burned);
                for (final List<Charge> cannon : burned) {
                    assertEquals(ticks(cannon, true), ticks(cannon, false), charges + " charges in one of " + areas + " areas");
                }
            }
            // several in one tick that are no more than the limit together
            final List<List<Charge>> burned = new ArrayList<>();
            assertTrue(burnDown(areas, 100, new int[][] {{0, 5, 32}, {areas / 2, 5, 32}, {areas - 1, 5, 32}}, burned) <= 100);
            for (final List<Charge> cannon : burned) {
                assertEquals(Map.of(5 + FUSE - 1, 32), ticks(cannon, false), "three cannons in " + areas + " areas");
            }
        }
    }

    /** More than the limit: some cannons burn down as a whole and the others later, and not a part of each. */
    @Test
    void ifThereAreTooManyTheOldestExplosivesGoFirst() {
        final List<List<Charge>> burned = new ArrayList<>();
        final int most = burnDown(12, 100, new int[][] {{1, 0, 32}, {3, 0, 32}, {4, 0, 32}, {7, 0, 32}, {9, 0, 32}}, burned);
        assertEquals(100, most);
        for (int i = 0; i < 3; ++i) {
            assertEquals(Map.of(FUSE - 1, 32), ticks(burned.get(i), false), "cannon " + i);
        }
        assertEquals(List.of(4, 28), List.copyOf(ticks(burned.get(3), true).values()), "Paper parts the fourth");
        assertEquals(List.of(4, 28), List.copyOf(ticks(burned.get(3), false).values()));
        assertEquals(List.of(32), List.copyOf(ticks(burned.get(4), false).values()));
        // at random, in the order of the areas if some fire in the same tick
        final SplittableRandom random = new SplittableRandom(11);
        int cannons = 0;
        int whole = 0;
        int wholeInPaper = 0;
        for (int round = 0; round < 300; ++round) {
            final int count = 1 + random.nextInt(8);
            final int[][] fire = new int[count][];
            int tick = 0;
            for (int i = 0; i < count; ++i) {
                tick += random.nextInt(3) == 0 ? 0 : random.nextInt(15);
                fire[i] = new int[] {i, tick, 1 + random.nextInt(60)};
            }
            burned.clear();
            assertTrue(burnDown(count + random.nextInt(20), 100, fire, burned) <= 100);
            for (final List<Charge> cannon : burned) {
                ++cannons;
                whole += ticks(cannon, false).size() == 1 ? 1 : 0;
                wholeInPaper += ticks(cannon, true).size() == 1 ? 1 : 0;
            }
        }
        final String result = whole + " of " + cannons + " cannons as a whole, in Paper " + wholeInPaper;
        assertTrue(whole >= wholeInPaper * 97 / 100, result);
    }

    /** The land of a cannon goes to another area while it burns. */
    @Test
    void whatGoesToAnotherAreaTakesItsPartAlong() {
        final Slate slate = slate(3);
        final Budgets from = new Budgets();
        final Budgets to = new Budgets();
        final Budgets full = new Budgets();
        for (int i = 0; i < 60; ++i) {
            from.takeTnt(7, false, 100);
            full.takeTnt(9, false, 100);
        }
        for (int i = 0; i < 30; ++i) {
            to.takeOver(from, 7);
        }
        to.takeOver(from, 8); // that is not one of them
        from.writeTo(slate, 0);
        to.writeTo(slate, 1);
        full.writeTo(slate, 2);
        assertEquals(List.of(30, 30, 60), List.of(slate.asked[Budgets.TNT], slate.asked[Budgets.KINDS + Budgets.TNT], slate.asked[2 * Budgets.KINDS + Budgets.TNT]));
        Budgets.giveTnt(slate, 100);
        assertEquals(List.of(30, 10, 60), List.of(slate.left[Budgets.TNT], slate.left[Budgets.KINDS + Budgets.TNT], slate.left[2 * Budgets.KINDS + Budgets.TNT]), "the oldest ones first");
    }

    @Test
    void threadsStayAwakeAndGoToSleep() throws InterruptedException {
        final AtomicReference<Throwable> failure = new AtomicReference<>();
        final Thread main = new TickThread(() -> {
            Crew.start(3);
            final AtomicInteger done = new AtomicInteger();
            for (int round = 1; round <= 2_000; ++round) {
                if (round % 3 != 0) {
                    Crew.expectWork(round % 7 == 0 ? 1L : 200_000L);
                }
                if (round % 5 == 0) {
                    Crew.release();
                }
                if (round % 400 == 0) {
                    try {
                        Thread.sleep(2L);
                    } catch (final InterruptedException exception) {
                        throw new AssertionError(exception);
                    }
                }
                final AtomicInteger left = new AtomicInteger(3);
                Crew.publish(new Work() {
                    @Override
                    protected void work() {
                        done.incrementAndGet();
                        left.decrementAndGet();
                    }
                }, 3);
                final long start = System.nanoTime();
                while (left.get() != 0) { // every thread comes, however long it has slept
                    assertTrue(System.nanoTime() - start < 10_000_000_000L, "a thread was not woken");
                    Thread.onSpinWait();
                }
                Crew.withdraw();
            }
            assertEquals(6_000, done.get());
            Crew.stop();
        }, "test main");
        main.setUncaughtExceptionHandler((thread, thrown) -> failure.set(thrown));
        main.start();
        main.join(60_000L);
        assertTrue(!main.isAlive(), "it hangs");
        if (failure.get() != null) {
            throw new AssertionError(failure.get());
        }
    }

    @Test
    void whoDoesNotTakePartSleeps() throws InterruptedException {
        final AtomicReference<Throwable> failure = new AtomicReference<>();
        final Thread main = new TickThread(() -> {
            Crew.start(3);
            try {
                assumeTrue(Crew.haveOwnCores());
                final ThreadMXBean beans = ManagementFactory.getThreadMXBean();
                Crew.hold();
                Thread.sleep(20L); // all three are awake
                Crew.use(1);
                Thread.sleep(20L);
                long before = Crew.cpuNanos(beans);
                long start = System.nanoTime();
                for (int i = 0; i < 150; ++i) { // or they sleep after a while, see below
                    Crew.hold();
                    Thread.sleep(2L);
                }
                final double busy = (double)(Crew.cpuNanos(beans) - before) / (System.nanoTime() - start);
                assertTrue(busy < 1.2, () -> busy + " threads are awake, one takes part");
                Crew.use(3);
                Crew.hold(); // and now the main thread waits for a chunk
                Thread.sleep(20L);
                before = Crew.cpuNanos(beans);
                start = System.nanoTime();
                Thread.sleep(300L);
                final double left = (double)(Crew.cpuNanos(beans) - before) / (System.nanoTime() - start);
                assertTrue(left < 0.3, () -> left + " threads are still awake");
            } catch (final InterruptedException exception) {
                throw new AssertionError(exception);
            } finally {
                Crew.release();
                Crew.stop();
            }
        }, "test main");
        main.setUncaughtExceptionHandler((thread, thrown) -> failure.set(thrown));
        main.start();
        main.join(60_000L);
        assertTrue(!main.isAlive(), "it hangs");
        if (failure.get() != null && !(failure.get() instanceof TestAbortedException)) {
            throw new AssertionError(failure.get());
        }
    }

    /** max-tnt-per-tick is there to protect a server: it also holds if all explosives are in one area, and if it is 0. */
    @Test
    void theLimitHoldsForOneAreaAlone() {
        for (final int areas : new int[]{1, 2, 7}) {
            for (final int all : new int[]{0, 1, 5, 100}) {
                final Slate slate = slate(areas);
                final Budgets budgets = new Budgets();
                for (int tick = 0; tick < 50; ++tick) {
                    Budgets.giveTnt(slate, all);
                    Arrays.fill(slate.asked, 0);
                    Arrays.fill(slate.noted, 0);
                    budgets.readFrom(slate, areas - 1);
                    int now = 0;
                    for (int i = 0; i < 500; ++i) {
                        if (budgets.takeTnt(tick, false, all)) {
                            ++now;
                        }
                    }
                    budgets.writeTo(slate, areas - 1);
                    assertEquals(all, now, areas + " areas, tick " + tick);
                }
            }
        }
    }
}
