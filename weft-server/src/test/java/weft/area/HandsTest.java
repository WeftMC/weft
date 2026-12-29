package weft.area;

import ca.spottedleaf.moonrise.common.util.TickThread;
import com.destroystokyo.paper.event.block.BlockDestroyEvent;
import com.destroystokyo.paper.event.entity.EntityAddToWorldEvent;
import com.destroystokyo.paper.event.player.PlayerAttackEntityCooldownResetEvent;
import io.papermc.paper.event.entity.ItemTransportingEntitySortEvent;
import io.papermc.paper.event.entity.ItemTransportingEntityValidateTargetEvent;
import io.papermc.paper.event.player.PlayerItemGroupCooldownEvent;
import io.papermc.paper.configuration.WorldConfiguration;
import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiConsumer;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.Container;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.behavior.TransportItemsBetweenContainers;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.bukkit.Bukkit;
import org.bukkit.craftbukkit.block.CraftBlock;
import org.bukkit.event.Event;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockFadeEvent;
import org.bukkit.event.block.BlockReceiveGameEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityPoseChangeEvent;
import org.bukkit.event.entity.EntitySpawnEvent;
import org.bukkit.event.player.PlayerBedLeaveEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.plugin.RegisteredListener;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.spigotmc.SpigotWorldConfig;
import weft.entity.Unsafely;
import weft.lane.Lane;
import weft.lane.Steps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** What a player does with his hands is done by the server thread as a whole as soon as somebody listens to a part of it: no listener for somebody else may come between the event and what is written after it. */
class HandsTest {

    private static final RegisteredListener LISTENER = new RegisteredListener(new Listener() { }, (listener, event) -> { }, EventPriority.NORMAL, null, false);

    @Test
    void theServerThreadDoesItIfSomebodyListens() throws Exception {
        assumeTrue(Areas.ENABLED, "needs -Dweft.areas=true");
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        final ServerGamePacketListenerImpl listener = Mockito.mock(ServerGamePacketListenerImpl.class);
        Unsafely.set(ServerGamePacketListenerImpl.class, "weft$packets", listener, new ConcurrentLinkedQueue<>());
        listener.player = Mockito.mock(ServerPlayer.class);
        final AtomicReference<Throwable> failure = new AtomicReference<>();
        final Thread main = new TickThread(() -> {
            assertEquals(List.of("hands area", "move area"), run(listener, null));
            assertEquals(List.of("hands area", "move area"), run(listener, PlayerMoveEvent.getHandlerList()), "that has nothing to do with the hands");
            assertEquals(List.of("hands server", "move area"), run(listener, PlayerSwapHandItemsEvent.getHandlerList()));
            assertEquals(List.of("hands area", "hands server"), called(listener), "an event that is not in the list is in it from the first time on");
            assertEquals(List.of("first", "second"), handledElsewhere(listener), "once, and in the order in which he has sent them");
            for (final HandlerList part : List.of(BlockDestroyEvent.getHandlerList(), EntitySpawnEvent.getHandlerList(), EntityAddToWorldEvent.getHandlerList())) {
                assertEquals(List.of("server", "true", "server", "false"), breaks(listener, part), "a block that breaks is one step whoever listens to it or to what falls out, and only if it is there still");
            }
            assertEquals(List.of("area", "true", "area", "true"), breaks(listener, PlayerMoveEvent.getHandlerList()));
            assertEquals(List.of("area", "true", "area", "true"), breaks(listener, null));
            try {
                assertEquals(List.of("event server", "gone"), falls(listener, EntityChangeBlockEvent.getHandlerList()), "sand that begins to fall is one step, and only if it is there still");
                assertEquals(List.of("event area", "event area"), falls(listener, null));
            } catch (final ReflectiveOperationException renamed) {
                throw new AssertionError(renamed);
            }
            assertEquals(List.of("called", "never", "refused true, asked again false"), fades(listener));
            assertEquals(List.of("called", "never", "called"), takes(listener), "who is killed while his event waits takes nothing");
            try {
                final HandlerList target = ItemTransportingEntityValidateTargetEvent.getHandlerList();
                final HandlerList sort = ItemTransportingEntitySortEvent.getHandlerList();
                assertEquals(List.of("search server", "nothing"), golem(listener, target, true), "a golem looks through the chests in one step, and only if it is there still");
                assertEquals(List.of("search area", "search area"), golem(listener, null, true));
                assertEquals(List.of("search area", "search area"), golem(listener, sort, true));
                assertEquals(List.of("asks server", "not into a chest that has gone"), golem(listener, sort, false), "it puts down what it holds in one step with the event, and only into a chest that is there still");
                assertEquals(List.of("asks area", "asks area"), golem(listener, null, false));
            } catch (final ReflectiveOperationException renamed) {
                throw new AssertionError(renamed);
            }
            for (final HandlerList part : List.of(EntityDamageEvent.getHandlerList(), PlayerAttackEntityCooldownResetEvent.getHandlerList(), PlayerBedLeaveEvent.getHandlerList(), EntityPoseChangeEvent.getHandlerList(),
                PlayerItemGroupCooldownEvent.getHandlerList(), BlockReceiveGameEvent.getHandlerList())) {
                assertEquals(List.of(true), isHit(listener, part), "a hit is one step whoever listens to one of its events");
            }
            assertEquals(List.of(false), isHit(listener, PlayerMoveEvent.getHandlerList()));
            for (final Meanwhile meanwhile : Meanwhile.values()) {
                assertEquals(meanwhile.hits ? List.of("hit", "true") : List.of("false"), hits(listener, meanwhile), () -> "while the hit waits: " + meanwhile);
            }
            assertEquals(List.of(false), isHit(listener, null));
            for (final AtTheTouch atTheTouch : AtTheTouch.values()) {
                assertEquals(atTheTouch.then, touches(listener, atTheTouch), () -> "a player and what lies there: " + atTheTouch);
            }
        }, "test main");
        main.setUncaughtExceptionHandler((thread, thrown) -> failure.set(thrown));
        main.start();
        main.join(60_000L);
        assertTrue(!main.isAlive(), "it hangs");
        if (failure.get() != null) {
            throw new AssertionError(failure.get());
        }
    }

    /** Called in the middle of a packet for the hands, and in no list. */
    private static final class Unknown extends Event {

        private static final HandlerList HANDLERS = new HandlerList();

        @Override
        public HandlerList getHandlers() {
            return HANDLERS;
        }
    }

    private static List<String> called(final ServerGamePacketListenerImpl listener) {
        final Thread server = Thread.currentThread();
        final List<String> ran = new ArrayList<>();
        final Runnable packet = () -> {
            ran.add("hands " + (Thread.currentThread() == server ? "server" : "area"));
            try {
                Lane.call(Here.now(), new Unknown());
            } catch (final NullPointerException none) {
                assertNull(Bukkit.getServer(), "only because there is no server here that could call it");
            }
        };
        run(listener, Unknown.HANDLERS, List.of(new PacketRound.Queued(listener, true, true, packet), new PacketRound.Queued(listener, true, true, packet)), null);
        return ran;
    }

    /** Sand that begins to fall, twice. The second time a listener for somebody else has taken it before. */
    private static List<String> falls(final ServerGamePacketListenerImpl listener, final @Nullable HandlerList heard) throws ReflectiveOperationException {
        final Thread server = Thread.currentThread();
        final List<String> ran = new ArrayList<>();
        final ServerLevel level = Mockito.mock(ServerLevel.class);
        Unsafely.set(Level.class, "spigotConfig", level, Mockito.mock(SpigotWorldConfig.class));
        final Constructor<WorldConfiguration> config = WorldConfiguration.class.getDeclaredConstructor(SpigotWorldConfig.class, Identifier.class);
        config.setAccessible(true);
        final WorldConfiguration paper = config.newInstance(Mockito.mock(SpigotWorldConfig.class), Level.OVERWORLD.identifier());
        paper.entities = paper.new Entities();
        paper.entities.spawning = paper.entities.new Spawning();
        Mockito.when(level.paperConfig()).thenReturn(paper);
        Mockito.when(level.getBlockState(BlockPos.ZERO)).thenReturn(Blocks.SAND.defaultBlockState(), Blocks.AIR.defaultBlockState());
        Mockito.when(level.getCraftServer()).thenAnswer(event -> { // the event asks for it first, and here it ends
            ran.add("event " + (Thread.currentThread() == server ? "server" : "area"));
            throw new UnsupportedOperationException();
        });
        final Runnable falls = () -> {
            try {
                assertTrue(FallingBlockEntity.fall(level, BlockPos.ZERO, Blocks.SAND.defaultBlockState()) != null);
                ran.add("gone");
            } catch (final UnsupportedOperationException reached) {
                // it has got as far as the event
            }
        };
        run(listener, heard, List.of(new PacketRound.Queued(listener, true, false, falls), new PacketRound.Queued(listener, true, false, falls)), null);
        Mockito.verify(level, Mockito.never()).setBlock(Mockito.any(), Mockito.any(), Mockito.anyInt());
        return ran;
    }

    /** A copper golem looks for a chest or puts something into one, twice. The second time a listener for somebody else has taken it or the chest before. */
    private static List<String> golem(final ServerGamePacketListenerImpl listener, final @Nullable HandlerList heard, final boolean looks) throws ReflectiveOperationException {
        final Thread server = Thread.currentThread();
        final List<String> ran = new ArrayList<>();
        final TransportItemsBetweenContainers behavior = Unsafely.allocate(TransportItemsBetweenContainers.class);
        final PathfinderMob golem = Mockito.mock(PathfinderMob.class);
        final ChestBlockEntity chest = Mockito.mock(ChestBlockEntity.class);
        Mockito.when(golem.blockPosition()).thenReturn(BlockPos.ZERO);
        Mockito.when(golem.isRemoved()).thenReturn(false, true);
        Mockito.when(golem.getMainHandItem()).thenReturn(Mockito.mock(ItemStack.class)); // not empty
        Mockito.when(chest.isRemoved()).thenReturn(false, true);
        Mockito.when(golem.isPassenger()).thenAnswer(first -> { // the search asks for it first, and here it ends
            ran.add("search " + (Thread.currentThread() == server ? "server" : "area"));
            throw new UnsupportedOperationException();
        });
        Mockito.when(golem.getBukkitEntity()).thenAnswer(event -> { // the event asks for it first
            ran.add("asks " + (Thread.currentThread() == server ? "server" : "area"));
            throw new UnsupportedOperationException();
        });
        final Method search = TransportItemsBetweenContainers.class.getDeclaredMethod("getTransportTarget", ServerLevel.class, PathfinderMob.class);
        final Method reached = TransportItemsBetweenContainers.class.getDeclaredMethod("doReachedTargetInteraction", PathfinderMob.class, Container.class, BiConsumer.class, BiConsumer.class, BiConsumer.class, BiConsumer.class);
        search.setAccessible(true);
        reached.setAccessible(true);
        final ServerLevel level = Mockito.mock(ServerLevel.class);
        Unsafely.set(ServerLevel.class, "weft$areas", level, Mockito.mock(AreaMap.class)); // the land belongs to nobody
        final BiConsumer<PathfinderMob, Container> never = (mob, container) -> ran.add("wrong");
        final BiConsumer<PathfinderMob, Container> failure = (mob, container) -> ran.add("not into a chest that has gone");
        final Runnable turn = () -> {
            try {
                if (!looks) {
                    Mockito.when(golem.isRemoved()).thenReturn(false);
                    reached.invoke(behavior, golem, chest, never, never, never, failure);
                } else if (search.invoke(behavior, level, golem) instanceof final Optional<?> found && found.isEmpty()) {
                    ran.add("nothing");
                }
            } catch (final InvocationTargetException reachedIt) {
                assertInstanceOf(UnsupportedOperationException.class, reachedIt.getCause());
            } catch (final IllegalAccessException impossible) {
                throw new AssertionError(impossible);
            }
        };
        run(listener, heard, List.of(new PacketRound.Queued(listener, true, false, turn), new PacketRound.Queued(listener, true, false, turn)), null);
        return ran;
    }

    /** Coral that dies, twice. The second time somebody else has taken it before the server thread comes to the event. */
    private static List<String> fades(final ServerGamePacketListenerImpl listener) {
        final Level level = Mockito.mock(Level.class);
        final BlockState coral = Blocks.TUBE_CORAL_BLOCK.defaultBlockState();
        Mockito.when(level.getBlockState(BlockPos.ZERO)).thenReturn(coral, coral, coral, Blocks.AIR.defaultBlockState());
        final List<String> ran = new ArrayList<>();
        final Runnable fades = () -> {
            final BlockFadeEvent event = new BlockFadeEvent(CraftBlock.at(level, BlockPos.ZERO), null);
            try {
                Lane.call(Here.now(), event);
                ran.add(event.isCancelled() ? "never" : "nobody was there");
                ran.add("refused " + Steps.isRefused(event) + ", asked again " + Steps.isRefused(event)); // it was not a plugin that has cancelled it
            } catch (final NullPointerException none) {
                ran.add("called"); // there is no server here that could call it
            }
        };
        run(listener, BlockFadeEvent.getHandlerList(), List.of(new PacketRound.Queued(listener, true, false, fades), new PacketRound.Queued(listener, true, false, fades)), null);
        return ran;
    }

    private static List<Boolean> isHit(final ServerGamePacketListenerImpl listener, final @Nullable HandlerList heard) {
        final List<Boolean> answers = new ArrayList<>();
        run(listener, heard, List.of(new PacketRound.Queued(listener, true, false, () -> answers.add(Steps.isHit()))), null);
        return answers;
    }

    /** An enderman takes a block: he lives, he is killed while his thread waits, he was dead before (then it is not for this to say). */
    private static List<String> takes(final ServerGamePacketListenerImpl listener) {
        final Thread server = Thread.currentThread();
        final Level level = Mockito.mock(Level.class);
        Mockito.when(level.getBlockState(BlockPos.ZERO)).thenReturn(Blocks.PUMPKIN.defaultBlockState());
        final List<String> ran = new ArrayList<>();
        final List<PacketRound.Queued> packets = new ArrayList<>();
        for (int i = 0; i < 3; ++i) {
            final int kind = i;
            final LivingEntity enderman = Mockito.mock(LivingEntity.class);
            enderman.valid = true;
            Mockito.when(enderman.isAlive()).thenAnswer(asked -> kind != 2 && !(kind == 1 && Thread.currentThread() == server));
            final org.bukkit.craftbukkit.entity.CraftEntity bukkit = Mockito.mock(org.bukkit.craftbukkit.entity.CraftEntity.class);
            Mockito.when(bukkit.getHandle()).thenReturn(enderman);
            packets.add(new PacketRound.Queued(listener, true, false, () -> {
                final EntityChangeBlockEvent event = new EntityChangeBlockEvent(bukkit, CraftBlock.at(level, BlockPos.ZERO), Mockito.mock(org.bukkit.block.data.BlockData.class));
                try {
                    Lane.call(Here.now(), event);
                    ran.add(event.isCancelled() && !Steps.isRefused(event) ? "never" : "?");
                } catch (final NullPointerException none) {
                    ran.add("called"); // there is no server here that could call it
                }
            }));
        }
        run(listener, EntityChangeBlockEvent.getHandlerList(), packets, null);
        return ran;
    }

    /** What a listener for somebody else does while a hit waits for the server thread. */
    private enum Meanwhile {
        NOTHING(true), HE_DIES(false), HE_IS_SENT_AWAY(false), HE_GOES_TO_ANOTHER_WORLD(false), THE_OTHER_ONE_IS_SENT_AWAY(false), BOTH_ARE_SENT_TO_THE_LOBBY(false), THEY_WALK_ON(true),
        THE_ARROW_IS_TAKEN_AWAY(false), THE_ARROW_HAD_GONE_BEFORE(true), HE_FALLS(true), HE_FALLS_AND_IS_SENT_AWAY(false);

        final boolean hits;

        Meanwhile(final boolean hits) {
            this.hits = hits;
        }
    }

    /** What happens to a player who takes something, while his thread waits for the server thread, or what has happened to him before. */
    private enum AtTheTouch {
        NOTHING("takes"), HE_WALKS_ON("takes"), HE_IS_KILLED("sent away"), HE_IS_SENT_AWAY("sent away"), HE_GOES_TO_ANOTHER_WORLD("sent away"), HE_LEAVES("sent away"), IT_IS_TAKEN_AWAY(),
        HE_WAS_DEAD_BEFORE("takes"), HIS_OWN_LISTENER_SENDS_HIM_AWAY("takes");

        final List<String> then;

        AtTheTouch(final String... then) {
            this.then = List.of(then);
        }
    }

    private static List<String> touches(final ServerGamePacketListenerImpl listener, final AtTheTouch what) {
        final Thread server = Thread.currentThread();
        final java.util.function.BooleanSupplier later = () -> Thread.currentThread() == server;
        final AtomicBoolean own = new AtomicBoolean();
        final List<String> ran = new ArrayList<>();
        final ServerLevel level = Mockito.mock(ServerLevel.class);
        final ServerLevel elsewhere = Mockito.mock(ServerLevel.class);
        final ServerPlayer player = Mockito.mock(ServerPlayer.class);
        final Entity thing = Mockito.mock(Entity.class);
        final Vec3 near = new Vec3(1.0, 64.0, 2.0);
        final Vec3 step = new Vec3(1.5, 65.0, 2.0);
        final Vec3 lobby = new Vec3(1.0, 64.0, 1_002.0);
        Mockito.when(player.isAlive()).thenAnswer(asked -> what != AtTheTouch.HE_WAS_DEAD_BEFORE && !(what == AtTheTouch.HE_IS_KILLED && later.getAsBoolean()));
        Mockito.when(player.isRemoved()).thenAnswer(asked -> what == AtTheTouch.HE_LEAVES && later.getAsBoolean());
        Mockito.when(player.level()).thenAnswer(asked -> what == AtTheTouch.HE_GOES_TO_ANOTHER_WORLD && later.getAsBoolean() ? elsewhere : level);
        Mockito.when(player.position()).thenAnswer(asked -> own.get() || what == AtTheTouch.HE_IS_SENT_AWAY && later.getAsBoolean() ? lobby : what == AtTheTouch.HE_WALKS_ON && later.getAsBoolean() ? step : near);
        Mockito.when(thing.isRemoved()).thenAnswer(asked -> what == AtTheTouch.IT_IS_TAKEN_AWAY && later.getAsBoolean());
        run(listener, org.bukkit.event.entity.EntityPickupItemEvent.getHandlerList(), List.of(new PacketRound.Queued(listener, true, false, () -> {
            Steps.touch(player, thing, () -> {
                ran.add("takes");
                own.set(what == AtTheTouch.HIS_OWN_LISTENER_SENDS_HIM_AWAY);
            });
            if (player.weft$isSentAway) {
                ran.add("sent away");
            }
        })), null);
        return ran;
    }

    private static List<String> hits(final ServerGamePacketListenerImpl listener, final Meanwhile meanwhile) {
        final Thread server = Thread.currentThread();
        final java.util.function.BooleanSupplier later = () -> Thread.currentThread() == server;
        final List<String> ran = new ArrayList<>();
        final Level level = Mockito.mock(Level.class);
        final Level elsewhere = Mockito.mock(Level.class);
        final boolean arrow = meanwhile == Meanwhile.THE_ARROW_IS_TAKEN_AWAY || meanwhile == Meanwhile.THE_ARROW_HAD_GONE_BEFORE;
        final boolean falls = meanwhile == Meanwhile.HE_FALLS || meanwhile == Meanwhile.HE_FALLS_AND_IS_SENT_AWAY;
        final Entity by = arrow ? Mockito.mock(Projectile.class) : Mockito.mock(LivingEntity.class);
        final Entity target = Mockito.mock(LivingEntity.class);
        Mockito.when(by.isAlive()).thenAnswer(asked -> meanwhile != Meanwhile.HE_DIES || !later.getAsBoolean());
        Mockito.when(by.isRemoved()).thenAnswer(asked -> meanwhile == Meanwhile.THE_ARROW_HAD_GONE_BEFORE || meanwhile == Meanwhile.THE_ARROW_IS_TAKEN_AWAY && later.getAsBoolean());
        Mockito.when(by.level()).thenAnswer(asked -> meanwhile == Meanwhile.HE_GOES_TO_ANOTHER_WORLD && later.getAsBoolean() ? elsewhere : level);
        Mockito.when(target.level()).thenReturn(level);
        final Vec3 near = new Vec3(1.0, 64.0, 2.0);
        final Vec3 step = new Vec3(1.5, 65.0, 2.0);
        final Vec3 lobby = new Vec3(1.0, 64.0, 1_002.0);
        Mockito.when(by.position()).thenAnswer(asked -> !later.getAsBoolean() ? near : meanwhile == Meanwhile.HE_IS_SENT_AWAY || meanwhile == Meanwhile.BOTH_ARE_SENT_TO_THE_LOBBY ? lobby : meanwhile == Meanwhile.THEY_WALK_ON ? step : near);
        Mockito.when(target.position()).thenAnswer(asked -> !later.getAsBoolean() ? near
            : meanwhile == Meanwhile.THE_OTHER_ONE_IS_SENT_AWAY || meanwhile == Meanwhile.BOTH_ARE_SENT_TO_THE_LOBBY || meanwhile == Meanwhile.HE_FALLS_AND_IS_SENT_AWAY ? lobby : meanwhile == Meanwhile.THEY_WALK_ON ? step : near);
        final DamageSource source = Mockito.mock(DamageSource.class);
        Mockito.when(source.getDirectEntity()).thenReturn(falls ? null : by);
        run(listener, EntityDamageEvent.getHandlerList(), List.of(new PacketRound.Queued(listener, true, false, () -> ran.add(String.valueOf(Steps.hit(source, target, () -> ran.add("hit")))))), null);
        return ran;
    }

    /** The same block twice. A listener for somebody else has taken it before the second time, but only the server thread looks at it again. */
    private static List<String> breaks(final ServerGamePacketListenerImpl listener, final HandlerList heard) {
        final Thread server = Thread.currentThread();
        final Level level = Mockito.mock(Level.class);
        Mockito.when(level.getBlockState(BlockPos.ZERO)).thenReturn(Blocks.CACTUS.defaultBlockState(), Blocks.AIR.defaultBlockState());
        final List<String> ran = new ArrayList<>();
        final Runnable breaks = () -> {
            final boolean step = Steps.isBreak(BlockDestroyEvent.getHandlerList());
            final java.util.function.BooleanSupplier end = () -> true;
            ran.add(step ? "server" : "area");
            ran.add(String.valueOf(step ? Steps.atBlock(level, BlockPos.ZERO, Blocks.CACTUS, () -> Thread.currentThread() == server && end.getAsBoolean()) : end.getAsBoolean()));
        };
        run(listener, heard, List.of(new PacketRound.Queued(listener, true, false, breaks), new PacketRound.Queued(listener, true, false, breaks)), null);
        return ran;
    }

    /** While an area thread waits with a packet, a listener for somebody else takes the player to another area, and there it is handled with the next one before the server thread answers. */
    private static List<String> handledElsewhere(final ServerGamePacketListenerImpl listener) {
        final List<String> ran = new ArrayList<>();
        final PacketRound.Queued first = new PacketRound.Queued(listener, true, true, () -> ran.add("first"));
        final PacketRound.Queued second = new PacketRound.Queued(listener, true, true, () -> ran.add("second"));
        listener.weft$packets.add(first);
        listener.weft$packets.add(second);
        run(listener, PlayerSwapHandItemsEvent.getHandlerList(), List.of(first, second), () -> {
            for (PacketRound.Queued next; (next = (PacketRound.Queued)listener.weft$packets.peek()) != null; ) {
                next.run(); // this is the server thread, but the same happens on that of the other area
            }
        });
        return ran;
    }

    private static List<String> run(final ServerGamePacketListenerImpl listener, final HandlerList heard) {
        final Thread server = Thread.currentThread();
        final List<String> ran = new ArrayList<>(); // one after the other: the area waits meanwhile
        final List<PacketRound.Queued> packets = new ArrayList<>();
        for (final boolean hands : new boolean[] {true, false}) {
            packets.add(new PacketRound.Queued(listener, true, hands, () -> ran.add((hands ? "hands " : "move ") + (Thread.currentThread() == server ? "server" : "area"))));
        }
        run(listener, heard, packets, null);
        return ran;
    }

    private static void run(final ServerGamePacketListenerImpl listener, final HandlerList heard, final List<PacketRound.Queued> packets, @Nullable final Runnable whileItWaits) {
        final Area area = new Area(null, 0, false);
        final AtomicReference<Throwable> thrown = new AtomicReference<>();
        final AtomicBoolean done = new AtomicBoolean();
        if (heard != null) {
            heard.register(LISTENER);
        }
        Crew.start(1);
        Areas.begin(true);
        try {
            Crew.publish(new Work() {
                @Override
                protected void work() {
                    if (Crew.slot() != 1) {
                        return; // a spare thread
                    }
                    final Here here = Here.now();
                    here.enter(area);
                    try {
                        for (final PacketRound.Queued packet : packets) {
                            packet.run();
                            assertTrue(!here.hands);
                        }
                    } catch (final Throwable failure) {
                        thrown.set(failure);
                    } finally {
                        here.leave();
                        done.set(true);
                        Lane.wakeMain();
                    }
                }
            }, 1);
            if (whileItWaits != null) {
                while (!Lane.isCalled() && !done.get()) {
                    Thread.onSpinWait();
                }
                whileItWaits.run();
            }
            Lane.serveUntil(done::get);
        } finally {
            Crew.withdraw();
            Areas.end();
            Crew.stop();
            if (heard != null) {
                heard.unregister(LISTENER);
            }
        }
        assertNull(thrown.get(), () -> thrown.get().toString());
    }
}
