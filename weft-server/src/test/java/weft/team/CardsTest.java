package weft.team;

import ca.spottedleaf.moonrise.common.list.IteratorSafeOrderedReferenceSet;
import com.google.common.collect.ImmutableList;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.SharedConstants;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Leashable;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.goal.GoalSelector;
import net.minecraft.world.entity.animal.cow.Cow;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.throwableitemprojectile.Snowball;
import net.minecraft.world.entity.vehicle.boat.Boat;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import weft.area.Here;
import weft.entity.ClassInfo;
import weft.entity.Unsafely;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What the plan knows of an entity is what the entity is, whoever has written it. */
class CardsTest {

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static <T extends Entity> T entity(final ServerLevel level, final Class<T> clazz, final EntityType<?> type) throws ReflectiveOperationException {
        final T entity = Unsafely.allocate(clazz);
        Unsafely.set(Entity.class, "level", entity, level);
        Unsafely.set(Entity.class, "type", entity, type);
        Unsafely.set(Entity.class, "bb", entity, new AABB(0.0, 0.0, 0.0, 0.25, 0.25, 0.25));
        Unsafely.set(Entity.class, "position", entity, Vec3.ZERO);
        Unsafely.set(Entity.class, "posLock", entity, new Object());
        Unsafely.set(Entity.class, "deltaMovement", entity, Vec3.ZERO);
        Unsafely.set(Entity.class, "passengers", entity, ImmutableList.of());
        Unsafely.set(Entity.class, "weft$classInfo", entity, ClassInfo.of(clazz));
        return entity;
    }

    @Test
    void whoeverGetsOffInTheTurnOfItsVehicleIsNotForgotten() throws InterruptedException {
        final AtomicReference<Throwable> thrown = new AtomicReference<>();
        final Thread main = new ca.spottedleaf.moonrise.common.util.TickThread(() -> {
            try {
                getsOff();
            } catch (final Throwable t) {
                thrown.set(t);
            }
        }, "test main");
        main.start();
        main.join();
        if (thrown.get() != null) {
            throw new AssertionError(thrown.get());
        }
    }

    private static void getsOff() throws ReflectiveOperationException {
        final ServerLevel level = Unsafely.allocate(ServerLevel.class);
        final Boat boat = entity(level, Boat.class, EntityTypes.OAK_BOAT);
        final ItemEntity rider = entity(level, ItemEntity.class, EntityTypes.ITEM);
        Unsafely.set(Entity.class, "passengers", boat, ImmutableList.of(rider));
        final IteratorSafeOrderedReferenceSet<Entity> list = new IteratorSafeOrderedReferenceSet<>();
        list.add(boat);
        list.add(rider);
        final Cards cards = new Cards(list);
        cards.update();

        final Constructor<Team> make = Team.class.getDeclaredConstructor();
        make.setAccessible(true);
        final Team team = make.newInstance();
        final CardPlan plan = new CardPlan();
        plan.prepare(cards, 2, 1, 1.0);
        Unsafely.set(Team.class, "plan", team, plan);
        Unsafely.set(Team.class, "cards", team, cards);
        final Member member = new Member(0);
        member.here = Here.now();
        final Method begin = Team.class.getDeclaredMethod("begin", int.class, Entity.class, Member.class);
        final Method end = Team.class.getDeclaredMethod("end", Entity.class, Member.class);
        begin.setAccessible(true);
        end.setAccessible(true);

        begin.invoke(team, 0, boat, member);
        Unsafely.set(Entity.class, "passengers", boat, ImmutableList.of()); // a listener throws it out
        end.invoke(team, boat, member);
        rider.setDeltaMovement(new Vec3(5.0, 0.0, 0.0)); // and somebody pushes it after that
        assertNotNull(cards.compare(1));
        cards.update(); // before the next plan
        assertNull(cards.compare(1));
        assertNull(cards.compare(0));
    }

    /** A player who is back in the world has shot something before, and it is far away by now. */
    @Test
    void whoeverRefersToSomebodyWhoComesLaterIsNotForgotten() throws ReflectiveOperationException {
        final ServerLevel level = Unsafely.allocate(ServerLevel.class);
        Unsafely.set(ServerLevel.class, "chunkSource", level, Mockito.mock(ServerChunkCache.class));
        final Snowball ball = entity(level, Snowball.class, EntityTypes.SNOWBALL);
        final ItemEntity owner = entity(level, ItemEntity.class, EntityTypes.ITEM);
        final AABB far = new AABB(500.0, 0.0, 500.0, 500.25, 0.25, 500.25);
        Unsafely.set(Entity.class, "bb", owner, far);
        Unsafely.set(Entity.class, "position", owner, far.getCenter());
        ball.owner = net.minecraft.world.entity.EntityReference.of(owner);
        final IteratorSafeOrderedReferenceSet<Entity> list = new IteratorSafeOrderedReferenceSet<>();
        list.add(ball);
        final Cards cards = new Cards(list);
        cards.update();
        final CardPlan plan = new CardPlan();
        final Member member = new Member(0);
        plan.prepare(cards, 1, 1, 1.0);
        plan.enter(member);
        plan.use(0);
        plan.link(member, 1);
        list.add(owner);
        cards.isAsBefore();
        assertTrue(!plan.follow(2, 1) || CardPlan.missedBy(plan, 2) == 0);
    }

    /** The thread that makes the plan ahead is none of those that tick: asking the level for the holder of a lead is an error there, and with a mob on a lead no plan was made ahead any more. */
    @Test
    void aThreadThatPlansDoesNotAskTheLevelWhoHoldsALead() throws Exception {
        org.junit.jupiter.api.Assumptions.assumeFalse("false".equals(System.getProperty("weft.all"))); // there is nothing to see then
        final ServerLevel level = Mockito.mock(ServerLevel.class);
        Mockito.when(level.getEntity(Mockito.anyInt())).thenThrow(new IllegalStateException("asked on another thread"));
        final Cow cow = entity(level, Cow.class, EntityTypes.COW);
        final SynchedEntityData data = Mockito.mock(SynchedEntityData.class);
        Mockito.when(data.get(Mockito.any())).thenReturn(10.0F); // the health
        Unsafely.set(Entity.class, "entityData", cow, data);
        cow.setId(1);
        Unsafely.set(Mob.class, "goalSelector", cow, new GoalSelector());
        Unsafely.set(Mob.class, "targetSelector", cow, new GoalSelector());
        Unsafely.set(LivingEntity.class, "brain", cow, Mockito.mock(Brain.class));
        final ItemEntity holder = entity(level, ItemEntity.class, EntityTypes.ITEM); // too far away to be found by looking around
        final AABB far = new AABB(500.0, 0.0, 500.0, 500.25, 0.25, 500.25);
        Unsafely.set(Entity.class, "bb", holder, far);
        Unsafely.set(Entity.class, "position", holder, far.getCenter());
        final Leashable.LeashData lead = Unsafely.allocate(Leashable.LeashData.class);
        lead.setLeashHolder(holder);
        cow.setLeashData(lead);
        final IteratorSafeOrderedReferenceSet<Entity> list = new IteratorSafeOrderedReferenceSet<>();
        list.add(holder);
        list.add(cow);
        final Cards cards = new Cards(list);
        cards.update();
        final CardPlan plan = new CardPlan();
        final AtomicReference<Throwable> thrown = new AtomicReference<>();
        final Thread plans = new Thread(() -> {
            try {
                final Member member = new Member(0);
                plan.prepare(cards, 2, 1, 1.0);
                plan.enter(member);
                for (int piece = 0; piece < plan.pieceCount; ++piece) {
                    plan.use(piece);
                }
                plan.link(member, 1);
            } catch (final Throwable t) {
                thrown.set(t);
            }
        }, "test plan");
        plans.start();
        plans.join();
        if (thrown.get() != null) {
            throw new AssertionError(thrown.get());
        }
        assertEquals(0, plan.waits[0]);
        assertEquals(1, plan.waits[1], "the cow waits for whoever holds it");
    }

    /** Two that come together, one on the other, are one for the plan: whoever reaches the rider waits for those who reach the vehicle. */
    @Test
    void whoeverReachesTheRiderOfOneThatIsNewReachesTheVehicle() throws ReflectiveOperationException {
        final ServerLevel level = Unsafely.allocate(ServerLevel.class);
        Unsafely.set(ServerLevel.class, "chunkSource", level, Mockito.mock(ServerChunkCache.class));
        final IteratorSafeOrderedReferenceSet<Entity> list = new IteratorSafeOrderedReferenceSet<>();
        final int before = 3;
        for (int i = 0; i < before; ++i) {
            final ItemEntity item = entity(level, ItemEntity.class, EntityTypes.ITEM);
            final AABB box = new AABB(i * 40.0, 0.0, 0.0, i * 40.0 + 0.25, 0.25, 0.25); // the first at the rider, the second at the vehicle, the third at nobody
            Unsafely.set(Entity.class, "bb", item, box);
            Unsafely.set(Entity.class, "position", item, box.getCenter());
            list.add(item);
        }
        final Cards cards = new Cards(list);
        cards.update();
        final CardPlan plan = new CardPlan();
        final Member member = new Member(0);
        plan.prepare(cards, before, 1, 1.0);
        plan.enter(member);
        plan.use(0);
        plan.link(member, 1);
        assertTrue(plan.waits[0] == 0 && plan.waits[1] == 0 && plan.waits[2] == 0);
        final ItemEntity vehicle = entity(level, ItemEntity.class, EntityTypes.ITEM);
        final AABB there = new AABB(40.0, 0.0, 0.0, 40.25, 0.25, 0.25);
        Unsafely.set(Entity.class, "bb", vehicle, there);
        Unsafely.set(Entity.class, "position", vehicle, there.getCenter());
        final ItemEntity rider = entity(level, ItemEntity.class, EntityTypes.ITEM);
        Unsafely.set(Entity.class, "passengers", vehicle, ImmutableList.of(rider));
        Unsafely.set(Entity.class, "vehicle", rider, vehicle);
        list.add(vehicle);
        list.add(rider);
        cards.isAsBefore();
        assertTrue(plan.follow(before + 2, 1));
        assertEquals(0, CardPlan.missedBy(plan, before + 2));
        assertEquals(1, plan.waits[0] + plan.waits[1]);
        assertEquals(0, plan.waits[2]);
    }

    /** Up to 16 new ones among 60, some on others, in a place where they touch each other now and then: the plan that follows them knows what a new one would know. */
    @Test
    void whoComesLaterIsKnownAsIfHeHadBeenThere() throws ReflectiveOperationException {
        final ServerLevel level = Unsafely.allocate(ServerLevel.class);
        Unsafely.set(ServerLevel.class, "chunkSource", level, Mockito.mock(ServerChunkCache.class));
        final java.util.Random random = new java.util.Random(263L);
        int followed = 0;
        int ridden = 0;
        for (int round = 0; round < 3_000; ++round) {
            final IteratorSafeOrderedReferenceSet<Entity> list = new IteratorSafeOrderedReferenceSet<>();
            final double wide = 4.0 + random.nextInt(4) * 12.0;
            final int before = 1 + random.nextInt(60);
            final java.util.List<Entity> all = new java.util.ArrayList<>();
            for (int i = 0; i < before; ++i) {
                all.add(somewhere(level, random, wide));
                if (i > 0 && random.nextInt(6) == 0) {
                    rides(all.get(i), all.get(random.nextInt(i)));
                }
                list.add(all.get(i));
            }
            final Cards cards = new Cards(list);
            cards.update();
            final CardPlan plan = new CardPlan();
            final Member member = new Member(0);
            plan.prepare(cards, before, 1, 1.0);
            plan.enter(member);
            for (int piece = 0; piece < plan.pieceCount; ++piece) {
                plan.use(piece);
            }
            plan.link(member, 1);
            final int end = before + 1 + random.nextInt(16);
            int riders = 0;
            for (int i = before; i < end; ++i) {
                all.add(somewhere(level, random, wide));
                if (i > before && random.nextInt(3) == 0) {
                    riders += rides(all.get(i), all.get(before + random.nextInt(i - before))) ? 1 : 0;
                } else if (random.nextInt(200) == 0) {
                    rides(all.get(i), all.get(random.nextInt(before))); // the plan has to be made again
                }
            }
            final java.util.List<Entity> late = all.subList(before, end);
            java.util.Collections.shuffle(late, random); // the rider can come first
            late.forEach(list::add);
            cards.isAsBefore();
            if (plan.follow(end, 1)) {
                assertEquals(0, CardPlan.missedBy(plan, end), "round " + round);
                ++followed;
                ridden += riders;
            }
        }
        assertTrue(followed > 1_500 && ridden > 1_500, followed + " followed, " + ridden + " new ones on others");
    }

    private static Entity somewhere(final ServerLevel level, final java.util.Random random, final double wide) throws ReflectiveOperationException {
        final Entity entity = random.nextInt(4) == 0 ? entity(level, Boat.class, EntityTypes.OAK_BOAT) : entity(level, ItemEntity.class, EntityTypes.ITEM);
        final double x = random.nextDouble() * wide;
        final double z = random.nextDouble() * wide;
        final double size = entity instanceof Boat ? 1.375 : 0.25;
        final AABB box = new AABB(x, 0.0, z, x + size, size, z + size);
        Unsafely.set(Entity.class, "bb", entity, box);
        Unsafely.set(Entity.class, "position", entity, box.getCenter());
        return entity;
    }

    private static boolean rides(final Entity rider, final Entity vehicle) throws ReflectiveOperationException {
        if (vehicle.getRootVehicle() == rider || rider.isPassenger()) {
            return false;
        }
        Unsafely.set(Entity.class, "vehicle", rider, vehicle);
        Unsafely.set(Entity.class, "passengers", vehicle, ImmutableList.<Entity>builder().addAll(vehicle.getPassengers()).add(rider).build());
        return true;
    }

    /** The things of all who died on a field in five minutes. Each turn comes once, after everybody in the same crowded place who stands before it in the list. */
    @Test
    void aListOfVeryManyIsPlannedAsWell() throws ReflectiveOperationException {
        final ServerLevel level = Unsafely.allocate(ServerLevel.class);
        final IteratorSafeOrderedReferenceSet<Entity> list = new IteratorSafeOrderedReferenceSet<>();
        final int size = 40000;
        final int heaps = 1500;
        for (int i = 0; i < size; ++i) {
            final ItemEntity item = entity(level, ItemEntity.class, EntityTypes.ITEM);
            final int heap = i % heaps;
            final double x = heap % 40 * 16;
            final double z = heap / 40 * 16;
            final AABB box = new AABB(x, 0.0, z, x + 0.25, 0.25, z + 0.25);
            Unsafely.set(Entity.class, "bb", item, box);
            Unsafely.set(Entity.class, "position", item, box.getCenter());
            list.add(item);
        }
        final Cards cards = new Cards(list);
        cards.update();
        cards.sort();
        final CardPlan plan = new CardPlan();
        final Member member = new Member(0);
        plan.prepare(cards, size, 1, 1.0);
        plan.enter(member);
        for (int piece = 0; piece < plan.pieceCount; ++piece) {
            plan.use(piece);
        }
        plan.link(member, 1);
        // the last one that may go goes first
        final java.util.ArrayDeque<Integer> free = new java.util.ArrayDeque<>();
        final int[] waits = java.util.Arrays.copyOf(plan.waits, size);
        for (int i = 0; i < size; ++i) {
            if (waits[i] == 0) {
                free.push(i);
            }
        }
        final int[] last = new int[heaps];
        java.util.Arrays.fill(last, -1);
        int turns = 0;
        while (!free.isEmpty()) {
            final int turn = free.pop();
            ++turns;
            assertTrue(last[turn % heaps] < turn, "turn " + turn + " after " + last[turn % heaps]);
            last[turn % heaps] = turn;
            for (int node = plan.followers[turn]; node != -1; node = plan.nextFollower(node)) {
                if (--waits[plan.followerTurn(node)] == 0) {
                    free.push(plan.followerTurn(node));
                }
            }
        }
        org.junit.jupiter.api.Assertions.assertEquals(size, turns);
    }

    /** The thread that makes the plan writes the card of somebody at the moment when the main thread pushes him: that has to wait, and to say afterwards that the card is out of date. */
    @Test
    void whoeverIsPushedWhileHisCardIsWrittenIsNotForgotten() throws Exception {
        final ServerLevel level = Unsafely.allocate(ServerLevel.class);
        final ItemEntity item = entity(level, ItemEntity.class, EntityTypes.ITEM);
        final IteratorSafeOrderedReferenceSet<Entity> list = new IteratorSafeOrderedReferenceSet<>();
        list.add(item);
        final Cards cards = new Cards(list);
        cards.update();
        item.setDeltaMovement(new Vec3(0.5, 0.0, 0.0)); // in his last turn, for example
        cards.beginAhead();
        assertNull(item.weft$cards);

        final java.lang.reflect.Field team = Team.class.getDeclaredField("TEAM");
        team.setAccessible(true);
        final java.lang.reflect.Field ahead = Team.class.getDeclaredField("ahead");
        ahead.setAccessible(true);
        final java.lang.reflect.Field field = Ahead.class.getDeclaredField("state");
        field.setAccessible(true);
        final java.util.concurrent.atomic.AtomicInteger state = (java.util.concurrent.atomic.AtomicInteger)field.get(ahead.get(team.get(null)));
        state.set(2); // somebody has taken it
        Cards.unsettled = true;
        try {
            final Thread other = new Thread(() -> {
                try {
                    Thread.sleep(100L);
                } catch (final InterruptedException e) {
                    throw new IllegalStateException(e);
                }
                cards.finishAhead();
                Cards.unsettled = false;
                state.set(3);
            }, "test plan");
            other.start();
            weft.area.Gate.writes(item, weft.area.Cause.DAMAGE); // this asks whether he has a card,
            other.join(); // then he gets one,
            Unsafely.set(Entity.class, "deltaMovement", item, new Vec3(5.0, 0.0, 0.0)); // and then he is written
        } finally {
            Cards.unsettled = false;
            state.set(0);
        }
        cards.update();
        assertNull(cards.compare(0));
    }
}
