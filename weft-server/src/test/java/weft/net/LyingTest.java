package weft.net;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** {@link Lying} against the rule of Paper, with an item as the server moves it and clients as they move theirs. */
public class LyingTest {

    @BeforeAll
    static void isOn() {
        assumeTrue(Lying.SWITCH.enabled());
    }

    /** The item on the server: {@code ItemEntity.tick} on flat ground. There the ground takes the speed down away. */
    private static final class ServerItem {
        Vec3 speed = Vec3.ZERO;
        double x;
        double height;
        boolean onGround = true;
        boolean floor = true;
        boolean impulse;
        int turn;

        ServerItem(final int turn, final double height) {
            this.turn = turn;
            this.height = height;
            this.onGround = height == 0.0;
        }

        void tick() {
            ++this.turn;
            final Vec3 before = this.speed;
            this.speed = this.speed.add(0.0, -0.04, 0.0);
            if (!this.onGround || this.speed.horizontalDistanceSqr() > 1.0E-5F || this.turn % 4 == 0) {
                final double down = this.floor ? Math.max(this.speed.y, -this.height) : this.speed.y;
                this.height += down;
                this.x += this.speed.x;
                this.onGround = this.speed.y != down && this.speed.y < 0.0;
                if (this.onGround) {
                    this.speed = this.speed.multiply(1.0, 0.0, 1.0);
                }
                final double friction = this.onGround ? 0.6F * 0.98F : 0.98F;
                this.speed = this.speed.multiply(friction, 0.98, friction);
            }
            this.impulse = this.speed.subtract(before).lengthSqr() > 0.01;
        }
    }

    private record Sent(int tick, Vec3 speed, boolean place, double x, double height, boolean onGround) {
    }

    /** What one server sends to a client who has seen the item for long, in the order of ServerEntity.sendChanges. */
    private static final class Sender {
        Lying lying; // null: Paper
        Vec3 last;
        Vec3 paper;
        double base;
        double baseX;
        boolean wasOnGround;
        int count;
        final List<Sent> sent = new ArrayList<>();
        int speeds;

        Sender(final boolean ours, final int count, final double height) {
            this.base = height;
            this.last = Vec3.ZERO;
            this.lying = ours ? new Lying(this.last) : null;
            this.count = count;
        }

        void look(final int tick, final ServerItem item, final boolean somebodyCame) {
            if (somebodyCame || this.count % 20 == 0 || item.impulse
                || this.lying != null && this.lying.hasLeft(item.onGround, new Vec3(item.x, item.height, 0.0), new Vec3(this.baseX, this.base, 0.0))) {
                final boolean lies = this.wasOnGround && item.onGround && Lying.isStopped(item.x - this.baseX, item.height - this.base, 0.0, item.speed);
                Vec3 speed = null;
                if (this.lying != null) {
                    speed = this.lying.next(item.speed, lies, this.last, this.count % 60 == 0);
                } else {
                    final double d = item.speed.distanceToSqr(this.last);
                    if (d > 1.0E-7 || d > 0.0 && item.speed.lengthSqr() == 0.0) {
                        speed = item.speed;
                    }
                }
                if (speed != null) {
                    this.last = speed;
                    ++this.speeds;
                }
                // when somebody comes Paper sends the place to everybody
                final boolean place = this.wasOnGround != item.onGround || Math.hypot(item.x - this.baseX, item.height - this.base) >= 0.002762 || this.count % 60 == 0
                    || somebodyCame && (this.lying == null || item.x != this.baseX || !lies || !this.lying.isAtRest());
                if (place) {
                    this.base = item.height;
                    this.baseX = item.x;
                    this.wasOnGround = item.onGround;
                }
                if (place || speed != null) {
                    this.sent.add(new Sent(tick, speed, place, item.x, item.height, item.onGround));
                }
            }
            ++this.count;
        }
    }

    private static void take(final ClientItem client, final Sent sent) {
        if (sent.speed != null) {
            client.speed = sent.speed;
        }
        if (sent.place) {
            client.x = sent.x;
            client.height = sent.height;
            client.onGround = sent.onGround;
        }
    }

    @Test
    public void aClientHasALyingItemWherePaperHasIt() {
        final Random random = new Random(Long.getLong("weft.test.seed", 12L));
        int compared = 0;
        int jumping = 0;
        double furthest = 0.0;
        int paperSpeeds = 0;
        int ourSpeeds = 0;
        double worstPaper = 0.0;
        double worstOurs = 0.0;
        double sumPaper = 0.0;
        double sumOurs = 0.0;
        for (int run = 0; run < 4000; ++run) {
            final int gone = 400 + random.nextInt(800); // the block below is taken away
            final int late = random.nextInt(4) == 0 ? random.nextInt(30) : random.nextInt(4);
            final double height = run % 5 == 0 ? 0.0 : random.nextDouble() * 6.0;
            final ServerItem item = new ServerItem(run % 4, height);
            item.speed = new Vec3(run % 3 == 0 ? 0.0 : random.nextDouble() * 0.4, 0.0, 0.0);
            final Sender paper = new Sender(false, random.nextInt(60), height);
            final Sender ours = new Sender(true, paper.count, height);
            paper.wasOnGround = ours.wasOnGround = item.onGround;
            final int phase = random.nextInt(4);
            final ClientItem[] clients = {new ClientItem(Vec3.ZERO, phase), new ClientItem(Vec3.ZERO, phase)};
            paper.last = ours.last = item.speed;
            ours.lying = new Lying(item.speed);
            for (final ClientItem client : clients) {
                client.speed = item.speed;
                client.height = height;
                client.onGround = item.onGround;
            }
            final ArrayDeque<Sent> toPaper = new ArrayDeque<>();
            final ArrayDeque<Sent> toOurs = new ArrayDeque<>();
            final double[] way = new double[1300];
            int firstPaper = -1;
            int firstOurs = -1;
            for (int tick = 0; tick < gone + 40; ++tick) {
                item.floor = tick < gone;
                item.tick();
                way[tick] = item.height;
                final boolean came = random.nextInt(40) == 0;
                final int before = paper.sent.size();
                final int beforeOurs = ours.sent.size();
                paper.look(tick, item, came);
                ours.look(tick, item, came);
                paper.sent.subList(before, paper.sent.size()).forEach(toPaper::add);
                ours.sent.subList(beforeOurs, ours.sent.size()).forEach(toOurs::add);
                if (!item.onGround) {
                    // it is told earlier that it falls than Paper would tell, once. Whatever Paper sends is sent too
                    if (paper.sent.size() > before || !(tick >= gone && firstOurs < 0)) {
                        assertEquals(paper.sent.subList(before, paper.sent.size()), ours.sent.subList(beforeOurs, ours.sent.size()));
                    }
                    if (tick >= gone && firstPaper < 0 && paper.sent.size() > before) {
                        firstPaper = tick;
                    }
                    if (tick >= gone && firstOurs < 0 && ours.sent.size() > beforeOurs) {
                        firstOurs = tick;
                        assertNotNull(ours.sent.getLast().speed);
                    }
                }
                clients[0].floor = clients[1].floor = tick - late < gone; // he hears of the block as late as of the packets
                while (!toPaper.isEmpty() && toPaper.peek().tick <= tick - late) {
                    take(clients[0], toPaper.poll());
                }
                while (!toOurs.isEmpty() && toOurs.peek().tick <= tick - late) {
                    take(clients[1], toOurs.poll());
                }
                clients[0].tick();
                clients[1].tick();
                if (tick - late < gone) {
                    assertTrue(clients[0].isWhere(clients[1]), run + " " + tick + ": " + clients[0] + " and " + clients[1]);
                    ++compared;
                    furthest = Math.max(furthest, Math.abs(clients[0].x - clients[1].x));
                    if (clients[0].height != 0.0) {
                        ++jumping;
                    }
                } else if (firstPaper < 0 || tick - late < firstPaper) { // nobody has told him yet how fast it falls
                    final double there = way[tick - late];
                    worstPaper = Math.max(worstPaper, Math.abs(clients[0].height - there));
                    worstOurs = Math.max(worstOurs, Math.abs(clients[1].height - there));
                    sumPaper += Math.abs(clients[0].height - there);
                    sumOurs += Math.abs(clients[1].height - there);
                } else {
                    assertEquals(clients[0].height, clients[1].height, 1.0E-12);
                    assertEquals(clients[0].speed, clients[1].speed);
                    ++compared;
                }
            }
            assertTrue(firstOurs >= 0 && firstOurs <= firstPaper);
            paperSpeeds += paper.speeds;
            ourSpeeds += ours.speeds;
        }
        System.out.println("compared " + compared + " ticks of clients, " + jumping + " of them in the air, at most " + furthest + " apart; speeds sent: Paper " + paperSpeeds + ", here " + ourSpeeds
            + "; between the block and the first packet a client is away from the server by at most " + worstPaper + " with Paper, " + worstOurs + " here, in sum " + sumPaper + " and " + sumOurs);
        assertTrue(compared > 1_000_000 && jumping > 10_000);
        assertTrue(ourSpeeds * 2 < paperSpeeds);
        // where a client has the item between the block and Paper's first packet depends on his turn, and on the speed that he has heard last: a little further away than with Paper, but not further than there at the worst
        assertTrue(worstOurs <= worstPaper + 0.05, worstOurs + " " + worstPaper);
        assertTrue(sumOurs <= sumPaper * 1.2, sumOurs + " " + sumPaper);
    }

    /**
     * Whoever digs away the block below an item that has lain for long has it falling before the server's item does. Each packet with a place that comes then pulls it back up. With Paper that happens to some, here it may not
     * happen to more of them. {@code up} and {@code down}: how many ticks his packets and those of the server need.
     */
    @Test
    public void whoDigsBelowAnItemSeesItJumpBackNoMoreOftenThanWithPaper() {
        final Random random = new Random(Long.getLong("weft.test.seed", 12L));
        final int runs = 6000;
        for (final int depth : new int[]{1, 2}) {
            for (final int[] way : new int[][]{{0, 1}, {1, 1}, {1, 2}, {2, 2}, {3, 3}}) {
                final int up = way[0];
                final int down = way[1];
                final int[] jumps = new int[2];
                for (int run = 0; run < runs; ++run) {
                    final int dug = 200 + random.nextInt(60); // the tick in which the server takes the block away
                    final ServerItem item = new ServerItem(random.nextInt(4), 0.0);
                    final Sender[] senders = {new Sender(false, random.nextInt(60), 0.0), null};
                    senders[1] = new Sender(true, senders[0].count, 0.0);
                    senders[0].wasOnGround = senders[1].wasOnGround = true;
                    final int turn = item.turn + 3 - down;
                    final ClientItem[] clients = {new ClientItem(Vec3.ZERO, turn), new ClientItem(Vec3.ZERO, turn)};
                    final int[] next = new int[2];
                    final boolean[] jumped = new boolean[2];
                    for (int tick = 0; tick < dug + 40; ++tick) {
                        final double floor = tick >= dug - up ? -depth : 0.0; // he does not wait for the server
                        for (int i = 0; i < 2; ++i) {
                            final ClientItem client = clients[i];
                            final double before = client.height + (tick - 1 >= dug - up ? -depth : 0.0);
                            client.height = before - floor;
                            final List<Sent> sent = senders[i].sent;
                            while (next[i] < sent.size() && sent.get(next[i]).tick < tick - down) {
                                take(client, sent.get(next[i]++));
                                if (sent.get(next[i] - 1).place) {
                                    client.height -= floor;
                                }
                            }
                            client.tick();
                            jumped[i] |= tick > dug - up && client.height + floor - before > 0.07;
                        }
                        // the server's item counts its height from the first floor
                        senders[0].look(tick, item, false);
                        senders[1].look(tick, item, false);
                        final double ground = tick >= dug ? -depth : 0.0;
                        item.height -= ground;
                        item.tick();
                        item.height += ground;
                    }
                    jumps[0] += jumped[0] ? 1 : 0;
                    jumps[1] += jumped[1] ? 1 : 0;
                }
                System.out.println("LyingTest: " + depth + " deep, round trip " + (up + down) + ": of " + runs + " who dig it away " + jumps[0] + " see it jump up with Paper, " + jumps[1] + " here");
                assertTrue(jumps[0] > runs / 50 && jumps[1] <= jumps[0], jumps[0] + " " + jumps[1]);
            }
        }
    }

    /** The ground comes late to a client, so the item falls there. How long after the next regular position does it take until he has it at rest? */
    @Test
    public void aClientWithoutGroundGetsItBackAsSoonAsWithPaper() {
        final Random random = new Random(Long.getLong("weft.test.seed", 12L));
        final int[] ticks = new int[2];
        final int[] most = new int[2];
        for (int run = 0; run < 8000; ++run) {
            final ServerItem item = new ServerItem(run % 4, 0.0);
            final Sender[] senders = {new Sender(false, random.nextInt(60), 0.0), null};
            senders[1] = new Sender(true, senders[0].count, 0.0);
            senders[0].wasOnGround = senders[1].wasOnGround = true;
            final int comes = 200 + random.nextInt(200); // he begins to see it
            final int ground = comes + random.nextInt(100);
            final int phase = random.nextInt(4);
            for (int i = 0; i < 2; ++i) {
                item.turn = run % 4;
                item.speed = Vec3.ZERO;
                ClientItem client = null;
                int placed = -1;
                int moved = -1;
                for (int tick = 0; tick < ground + 150; ++tick) {
                    item.tick();
                    final int before = senders[i].sent.size();
                    senders[i].look(tick, item, tick == comes);
                    if (tick == comes) {
                        client = new ClientItem(senders[i].last, phase);
                        client.floor = false;
                    }
                    if (client != null) {
                        client.floor = tick >= ground;
                        for (final Sent sent : senders[i].sent.subList(before, senders[i].sent.size())) {
                            take(client, sent);
                            if (tick >= ground && sent.place && placed < 0) {
                                placed = tick;
                            }
                        }
                        client.tick();
                        if (client.height != 0.0) {
                            moved = tick;
                        }
                    }
                }
                assertTrue(placed >= 0 && client.height == 0.0);
                ticks[i] += Math.max(0, moved - placed + 1);
                most[i] = Math.max(most[i], moved - placed + 1);
            }
        }
        System.out.println("the ground comes late: at rest after the regular position in " + ticks[0] / 8000.0 + " ticks on average, at most " + most[0] + " with Paper, in " + ticks[1] / 8000.0
            + ", at most " + most[1] + " here");
        assertTrue(ticks[1] <= ticks[0] && most[1] <= most[0]);
    }

    /** One look of the tracker in every fourth tick, one in every twentieth. */
    @Test
    public void whatIsSentWhileItLies() {
        final Vec3 pulled = new Vec3(0.0, 0.0 - 0.04, 0.0);
        final Vec3 fall = new Vec3(0.01, -0.3, 0.0);
        final Lying lying = new Lying(fall);
        // it has landed: Paper's packet goes out as it is
        final Vec3 slides = new Vec3(0.005, 0.0, 0.0);
        assertSame(slides, lying.next(slides, false, fall, false));
        // it lies: as from Paper until the second regular position goes out
        assertSame(pulled, lying.next(pulled, true, slides, false));
        assertNull(lying.next(pulled, true, pulled, false));
        assertSame(Vec3.ZERO, lying.next(Vec3.ZERO, true, pulled, false));
        assertTrue(!lying.isAtRest());
        assertSame(pulled, lying.next(pulled, true, Vec3.ZERO, true));
        assertSame(Vec3.ZERO, lying.next(Vec3.ZERO, true, pulled, false));
        assertTrue(!lying.isAtRest());
        // then until the 0
        assertNull(lying.next(Vec3.ZERO, true, Vec3.ZERO, true));
        assertSame(pulled, lying.next(pulled, true, Vec3.ZERO, false));
        assertTrue(!lying.isAtRest());
        assertTrue(!lying.isSent(Vec3.ZERO, true, pulled));
        assertSame(Vec3.ZERO, lying.next(Vec3.ZERO, true, pulled, false));
        assertTrue(lying.isAtRest());
        // and nothing more
        assertNull(lying.next(Vec3.ZERO, true, Vec3.ZERO, true));
        assertTrue(!lying.isSent(pulled, true, Vec3.ZERO)); // it has to hear of it
        assertNull(lying.next(pulled, true, Vec3.ZERO, false));
        assertTrue(lying.isSent(pulled, true, Vec3.ZERO));
        assertNull(lying.next(Vec3.ZERO, true, Vec3.ZERO, false));
        // with the regular position once, without the pull
        assertEquals(Vec3.ZERO, lying.next(pulled, true, Vec3.ZERO, true));
        assertNull(lying.next(pulled, true, Vec3.ZERO, true));
        assertNull(lying.next(Vec3.ZERO, true, Vec3.ZERO, false)); // an item too far from all players is not pulled any more: Paper says nothing either
        assertTrue(lying.isAtRest());
        // only behind a 0 in the place of the pull it is looked at out of turn, until the ground has taken the pull away
        final Vec3 there = new Vec3(0.5, 64.0, 0.5);
        final Vec3 lower = new Vec3(0.5, 63.9, 0.5);
        assertTrue(!lying.isWatched() && !lying.hasLeft(false, lower, there));
        assertNull(lying.next(pulled, true, Vec3.ZERO, false));
        assertTrue(!lying.isWatched());
        assertEquals(Vec3.ZERO, lying.next(pulled, true, Vec3.ZERO, true));
        assertTrue(lying.isWatched() && lying.hasLeft(false, there, there) && lying.hasLeft(true, lower, there) && !lying.hasLeft(true, there, there));
        assertTrue(!lying.isSent(Vec3.ZERO, true, Vec3.ZERO)); // it has to hear of the 0
        assertNull(lying.next(Vec3.ZERO, true, Vec3.ZERO, false));
        assertTrue(!lying.isWatched() && !lying.hasLeft(false, lower, there) && lying.isAtRest());
        // it begins to move so slowly that Paper alone would not notice against what it has said last: said here, for the clients have not heard that
        assertNull(lying.next(pulled, true, Vec3.ZERO, false));
        final Vec3 slow = new Vec3(0.0002, pulled.y, 0.0);
        assertSame(slow, lying.next(slow, false, Vec3.ZERO, false));
        assertNull(lying.next(slow, false, slow, false));
    }

    @Test
    public void afterTheSpeedOfAPluginTheNextOneGoesOut() {
        final Vec3 pulled = new Vec3(0.0, 0.0 - 0.04, 0.0);
        final Lying lying = new Lying(Vec3.ZERO);
        assertSame(pulled, lying.next(pulled, true, Vec3.ZERO, true));
        assertNull(lying.next(pulled, true, pulled, true));
        assertSame(Vec3.ZERO, lying.next(Vec3.ZERO, true, pulled, false));
        assertTrue(lying.isAtRest());
        lying.toldAnother();
        assertTrue(!lying.isAtRest());
        assertTrue(lying.isSent(Vec3.ZERO, true, Vec3.ZERO)); // Paper would not send it either
        assertSame(pulled, lying.next(pulled, true, Vec3.ZERO, false));
        assertSame(Vec3.ZERO, lying.next(Vec3.ZERO, true, pulled, false));
    }

    @Test
    public void onlyThePullOfGravity() {
        for (final double speed : new double[]{0.0, -0.0, -0.04, -0.08, -0.04 - 0.04 - 0.04}) {
            assertTrue(Lying.isPull(speed), speed + "");
        }
        for (final double speed : new double[]{0.04, -0.039, -0.16, 0.125, -0.05, Double.NaN}) {
            assertTrue(!Lying.isPull(speed), speed + "");
        }
    }
}
