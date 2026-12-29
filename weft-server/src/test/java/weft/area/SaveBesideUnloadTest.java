package weft.area;

import ca.spottedleaf.moonrise.common.util.TickThread;
import ca.spottedleaf.moonrise.patches.chunk_system.level.chunk.ChunkData;
import ca.spottedleaf.moonrise.patches.chunk_system.level.entity.ChunkEntitySlices;
import ca.spottedleaf.moonrise.patches.chunk_system.level.entity.EntityLookup;
import ca.spottedleaf.moonrise.patches.chunk_system.scheduling.HolderPeer;
import com.mojang.serialization.DataResult;
import io.papermc.paper.configuration.WorldConfiguration;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.LockSupport;
import java.util.function.Consumer;
import net.kyori.adventure.util.TriState;
import net.minecraft.SharedConstants;
import net.minecraft.core.NonNullList;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.FullChunkStatus;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.attributes.AttributeMap;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.npc.WanderingTrader;
import net.minecraft.world.entity.vehicle.AbstractBoat;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.entity.EntityTickList;
import net.minecraft.world.phys.Vec3;
import org.bukkit.Bukkit;
import org.bukkit.Server;
import org.bukkit.craftbukkit.CraftWorld;
import org.bukkit.craftbukkit.entity.CraftWanderingTrader;
import org.bukkit.craftbukkit.inventory.CraftItemStack;
import org.bukkit.event.entity.VillagerAcquireTradeEvent;
import org.bukkit.inventory.MerchantRecipe;
import org.bukkit.plugin.PluginManager;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockSettings;
import org.mockito.Mockito;
import org.mockito.stubbing.Answer;
import org.spigotmc.SpigotWorldConfig;
import weft.entity.Unsafely;
import weft.lane.Lane;
import weft.save.SaveFlow;
import weft.save.WholeSave;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** The thread of an area saves a chunk that the server thread unloads at the same time. -Dweft.saves.whole=false is the code of before: it writes the chunk once more when it is empty. */
class SaveBesideUnloadTest {

    private static final List<String> PARTS = List.of("chunk", "poi", "entities");

    @BeforeAll
    static void start() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    /** Nothing goes to a file here, and what waits for that is counted. */
    @AfterEach
    void nothingWaits() throws ReflectiveOperationException {
        final Field bytes = SaveFlow.class.getDeclaredField("BYTES");
        bytes.setAccessible(true);
        ((AtomicLong) bytes.get(null)).set(0L);
    }

    private interface OnServerThread {
        /** @param over whether the area is done with its saves */
        void run(HolderPeer peer, Area area, AtomicBoolean over);
    }

    private static HolderPeer run(final boolean foreign, final HolderPeer.Reader reader, final OnServerThread server) throws InterruptedException, ReflectiveOperationException {
        return run(foreign, reader, server, made -> { });
    }

    private static HolderPeer run(final boolean foreign, final HolderPeer.Reader reader, final OnServerThread server, final Consumer<HolderPeer> before) throws InterruptedException, ReflectiveOperationException {
        assumeTrue(Areas.ENABLED, "needs -Dweft.areas=true");
        final AtomicReference<Throwable> failure = new AtomicReference<>();
        final AreaMap map = Mockito.mock(AreaMap.class);
        final Area area = new Area(null, 0, false);
        Unsafely.set(Area.class, "entities", area, new EntityTickList()); // a part of a divided level
        Mockito.when(map.at(Mockito.anyInt(), Mockito.anyInt())).thenReturn(area);
        Mockito.when(map.isDivided()).thenReturn(true);
        final HolderPeer peer = new HolderPeer(map);
        peer.reader = reader;
        before.accept(peer);
        peer.chunk.weft$area = foreign ? new Area(null, 1, false) : area; // a chunk that is not FULL any more says the one that it had
        final Thread main = new TickThread(() -> {
            final AtomicBoolean over = new AtomicBoolean();
            try {
                Unsafely.set(Area.class, "level", area, peer.level);
                assertTrue(peer.saveLater());
                Unsafely.set(Area.class, "level", area, null);
            } catch (final ReflectiveOperationException e) {
                throw new AssertionError(e);
            }
            Crew.start(1);
            Areas.begin(true);
            Crew.publish(new Work() {
                @Override
                protected void work() {
                    if (Crew.slot() != 1) {
                        return; // a spare thread
                    }
                    final Here here = Here.now();
                    try {
                        here.enter(area);
                        AreaRun.save(area);
                    } catch (final Throwable thrown) {
                        failure.compareAndSet(null, thrown);
                    } finally {
                        if (here.area != null) {
                            here.leave();
                        }
                        over.set(true);
                    }
                }
            }, 1);
            try {
                server.run(peer, area, over);
            } finally {
                while (!over.get()) {
                    Lane.serve();
                }
                Crew.withdraw();
                Areas.end();
                Crew.stop();
            }
        }, "test main");
        main.setUncaughtExceptionHandler((thread, thrown) -> failure.compareAndSet(null, thrown));
        main.start();
        main.join(60_000L);
        assertFalse(main.isAlive(), "it hangs");
        assertNull(failure.get(), () -> String.valueOf(failure.get()));
        for (final String part : PARTS) {
            assertTrue(peer.written.contains(part + " whole"), () -> part + " is lost: " + peer.written);
            assertFalse(peer.written.contains(part + " empty"), () -> part + " was written when it was empty: " + peer.written);
        }
        return peer;
    }

    /** Every way in which it can come to wait: the part that is being read, and how. */
    private static HolderPeer.Reader waiting(final String way) {
        final String part = way.substring(0, way.indexOf(' '));
        final AtomicBoolean waited = new AtomicBoolean();
        return now -> {
            if (!now.equals(part) || !Here.onAreaThread() || waited.getAndSet(true)) {
                return;
            }
            final Here here = Here.now();
            switch (way.substring(way.indexOf(' ') + 1)) {
                case "of another area" -> Lane.touches(here, new Area(null, 2, false), "test");
                case "asks" -> Lane.ask(() -> 1);
                case "action" -> Lane.action(() -> { });
                case "caught" -> {
                    try {
                        Lane.call(() -> { });
                    } catch (final Throwable thrown) { // and it goes on with what it has
                    }
                }
                default -> Lane.call(() -> { });
            }
        };
    }

    private static void unload(final HolderPeer peer, final Area area, final AtomicBoolean over) {
        assertTrue(HolderPeer.waitFor(() -> over.get() || Lane.isCalled() && area.isAtRest()));
        peer.unload(() -> Lane.reach(area));
        Lane.over();
    }

    @ParameterizedTest
    @ValueSource(strings = {"chunk calls", "chunk asks", "chunk action", "chunk of another area", "chunk caught", "poi calls", "poi of another area", "poi caught", "entities calls", "entities of another area",
        "entities caught"})
    void whatIsReadBeforeAWaitIsNotWrittenBehindIt(final String way) throws InterruptedException, ReflectiveOperationException {
        run(false, waiting(way), SaveBesideUnloadTest::unload);
    }

    @Test
    void aChunkThatSaysTheAreaOfBefore() throws InterruptedException, ReflectiveOperationException {
        run(true, part -> { // as LevelChunk.getBlockEntity does it
            if (part.equals("chunk") && Here.onAreaThread()) {
                Lane.touches(Here.now(), new Area(null, 2, false), Cause.BLOCK_ENTITY);
            }
        }, SaveBesideUnloadTest::unload);
    }

    @ParameterizedTest
    @ValueSource(strings = {"chunk calls", "poi caught", "entities of another area", "nothing waits"})
    void withoutAnUnloadAllOfItIsSavedOnce(final String way) throws InterruptedException, ReflectiveOperationException {
        final HolderPeer peer = run(false, waiting(way), (made, area, over) -> { });
        assertEquals(PARTS.size(), peer.written.size(), () -> "each part once: " + peer.written);
    }

    /** The arrow of a cannon comes from far away into a chunk between its last save and its unload: it is not in the file, so it is not taken out of the world. */
    @Test
    void whoComesBetweenTheSaveAndTheUnloadStays() throws ReflectiveOperationException {
        assumeTrue(Areas.ENABLED, "needs -Dweft.areas=true"); // with one thread nobody comes in between
        final ServerLevel level = Mockito.mock(ServerLevel.class);
        final Constructor<WorldConfiguration> config = WorldConfiguration.class.getDeclaredConstructor(SpigotWorldConfig.class, ResourceLocation.class);
        config.setAccessible(true);
        final WorldConfiguration paper = config.newInstance(Mockito.mock(SpigotWorldConfig.class), Level.OVERWORLD.location());
        paper.chunks = paper.new Chunks();
        Mockito.when(level.paperConfig()).thenReturn(paper);
        Mockito.when(level.moonrise$getEntityLookup()).thenReturn(Mockito.mock(EntityLookup.class));
        final ChunkEntitySlices slices = new ChunkEntitySlices(level, 3, -2, FullChunkStatus.INACCESSIBLE, new ChunkData(), -4, 19);
        final List<String> file = new ArrayList<>(), unloaded = new ArrayList<>();
        final Entity late = entity("late", slices, file, unloaded, () -> { });
        slices.addEntity(entity("a", slices, file, unloaded, () -> slices.addEntity(late, 4)), 4);
        slices.addEntity(entity("b", slices, file, unloaded, () -> { }), 4);
        slices.weft$saveLast();
        assertEquals(List.of("a", "b"), file);
        assertTrue(slices.unload(), "somebody is still here");
        assertEquals(List.of("a", "b"), unloaded);
        assertEquals(List.of(late), slices.getAllEntities());
        slices.weft$saveLast(); // and the next time he goes with it
        assertFalse(slices.unload());
        assertEquals(List.of("a", "b", "late"), file);
        assertEquals(file, unloaded);
    }

    private static Entity entity(final String name, final ChunkEntitySlices slices, final List<String> file, final List<String> unloaded, final Runnable saved) {
        return Mockito.mock(ArmorStand.class, Mockito.withSettings().defaultAnswer(call -> switch (call.getMethod().getName()) {
            case "getType" -> EntityType.ARMOR_STAND;
            case "getId" -> name.hashCode();
            case "hashCode" -> name.hashCode();
            case "equals" -> call.getMock() == call.getArgument(0);
            case "toString", "getScoreboardName" -> name;
            case "registryAccess" -> RegistryAccess.EMPTY;
            case "shouldBeSaved" -> true;
            case "isRemoved" -> unloaded.contains(name);
            case "save" -> {
                file.add(name);
                saved.run();
                yield true;
            }
            case "setRemoved" -> {
                unloaded.add(name);
                slices.removeEntity((Entity) call.getMock(), 4);
                yield null;
            }
            default -> Mockito.RETURNS_DEFAULTS.answer(call);
        }));
    }

    /** A villager of another area takes a point in the chunk when its points have just been read, and before anything else happens. */
    @Test
    void whoTakesAPointMeanwhileIsNotForgotten() throws InterruptedException, ReflectiveOperationException {
        final AtomicBoolean taken = new AtomicBoolean();
        final HolderPeer peer = run(false, part -> { }, (made, area, over) -> { }, made -> made.behindPoints = () -> {
            if (!taken.getAndSet(true)) {
                made.takePoint();
            }
        });
        assertTrue(taken.get());
        assertTrue(peer.hasPointsToSave(), "the points are due once more");
    }

    /** Real code from the save of a boat to the event for the one who sits in it: both of them and the chunk have a catch for everything. */
    private static final class Passenger {
        final List<String> events = new CopyOnWriteArrayList<>();
        final WanderingTrader trader;
        final AbstractBoat boat;
        final Server server = Mockito.mock(Server.class);

        Passenger(final boolean cancels) throws ReflectiveOperationException {
            final CraftWorld world = Mockito.mock(CraftWorld.class);
            Mockito.when(world.getUID()).thenReturn(new UUID(1L, 2L));
            final ServerLevel level = Mockito.mock(ServerLevel.class);
            Mockito.when(level.getWorld()).thenReturn(world);
            Mockito.when(level.enabledFeatures()).thenReturn(FeatureFlags.VANILLA_SET);
            final RegistryAccess registries = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
            final AttributeMap attributes = Mockito.mock(AttributeMap.class);
            Mockito.when(attributes.save()).thenReturn(new ListTag());
            final CraftWanderingTrader bukkit = Mockito.mock(CraftWanderingTrader.class);
            final PluginManager plugins = Mockito.mock(PluginManager.class);
            Mockito.when(this.server.getPluginManager()).thenReturn(plugins);
            Mockito.doAnswer(call -> {
                final VillagerAcquireTradeEvent event = call.getArgument(0);
                this.events.add(Thread.currentThread().getName());
                event.setCancelled(cancels);
                final MerchantRecipe recipe = new MerchantRecipe(CraftItemStack.asCraftMirror(new ItemStack(Items.DIAMOND)), 7);
                recipe.setIngredients(List.of(CraftItemStack.asCraftMirror(new ItemStack(Items.EMERALD))));
                event.setRecipe(recipe);
                return null;
            }).when(plugins).callEvent(Mockito.any());
            this.trader = Mockito.mock(WanderingTrader.class, real(level, registries, call -> switch (call.getMethod().getName()) {
                case "weft$offersToSave", "getOffers", "updateTrades", "addOffersFromItemListings" -> call.callRealMethod();
                case "getEncodeId" -> "minecraft:wandering_trader";
                case "getBukkitEntity" -> bukkit;
                case "getAttributes" -> attributes;
                case "getInventory" -> new SimpleContainer(8);
                default -> null;
            }));
            final Brain<?> brain = Mockito.mock(Brain.class);
            Mockito.when(brain.serializeStart(Mockito.any())).thenReturn(DataResult.success(new CompoundTag()));
            Unsafely.set(Entity.class, "random", this.trader, RandomSource.create(5L));
            Unsafely.set(Entity.class, "valid", this.trader, true); // he is in the world
            Unsafely.set(LivingEntity.class, "frictionState", this.trader, TriState.NOT_SET);
            Unsafely.set(LivingEntity.class, "activeEffects", this.trader, Map.of());
            Unsafely.set(LivingEntity.class, "brain", this.trader, brain);
            Unsafely.set(Mob.class, "armorItems", this.trader, NonNullList.create());
            Unsafely.set(Mob.class, "handItems", this.trader, NonNullList.create());
            Unsafely.set(Mob.class, "armorDropChances", this.trader, new float[0]);
            Unsafely.set(Mob.class, "handDropChances", this.trader, new float[0]);
            Unsafely.set(Mob.class, "bodyArmorItem", this.trader, ItemStack.EMPTY);
            Unsafely.set(Mob.class, "lootTable", this.trader, Optional.empty());
            this.boat = Mockito.mock(AbstractBoat.class, real(level, registries, call -> switch (call.getMethod().getName()) {
                case "getEncodeId" -> "minecraft:oak_boat";
                case "isVehicle" -> true;
                case "getPassengers" -> List.of(this.trader);
                default -> null;
            }));
            for (final Entity entity : List.of(this.trader, this.boat)) {
                Unsafely.set(Entity.class, "level", entity, level);
                Unsafely.set(Entity.class, "tags", entity, Set.of());
                Unsafely.set(Entity.class, "persist", entity, true);
            }
        }

        private static MockSettings real(final ServerLevel level, final RegistryAccess registries, final Answer<Object> own) {
            return Mockito.withSettings().defaultAnswer(call -> switch (call.getMethod().getName()) {
                case "save", "saveAsPassenger", "saveWithoutId", "addAdditionalSaveData", "newDoubleList", "newFloatList" -> call.callRealMethod();
                case "level" -> level;
                case "registryAccess" -> registries;
                case "getDeltaMovement" -> Vec3.ZERO;
                case "getUUID" -> new UUID(3L, 4L);
                default -> {
                    final Object value = own.answer(call);
                    yield value != null ? value : Mockito.RETURNS_DEFAULTS.answer(call);
                }
            });
        }

        @Nullable
        Object offers() {
            try {
                return Unsafely.get(AbstractVillager.class, "offers", this.trader);
            } catch (final NoSuchFieldException e) {
                throw new AssertionError(e);
            }
        }
    }

    /** To make the trades of a villager is to ask listeners, and they are asked only while he is in the world. So the area does not leave them out: its save ends before he has a list, and the server thread makes them at once. */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void whoHasNoTradesYetGetsThemInTheSaveOfTheServerThread(final boolean cancels) throws InterruptedException, ReflectiveOperationException {
        assumeTrue(Areas.ENABLED && WholeSave.isOn());
        final Passenger passenger = new Passenger(cancels);
        final Field server = Bukkit.class.getDeclaredField("server");
        server.setAccessible(true);
        final Object before = server.get(null);
        server.set(null, passenger.server);
        try {
            final List<String> tries = new CopyOnWriteArrayList<>();
            final List<CompoundTag> saved = new CopyOnWriteArrayList<>();
            final HolderPeer.Reader reader = part -> {
                if (!part.equals("entities")) {
                    return;
                }
                final String who = Here.onAreaThread() ? "area" : "server";
                final CompoundTag tag = new CompoundTag();
                try {
                    assertTrue(passenger.boat.save(tag));
                } catch (final Throwable thrown) {
                    tries.add(who + " ended, " + (passenger.offers() == null ? "no list" : "a list") + ", " + passenger.events.size() + " events");
                    throw thrown;
                }
                tries.add(who + " saved");
                saved.add(tag);
            };
            final long again = WholeSave.again();
            final HolderPeer first = run(false, reader, (made, area, over) -> { });
            assertEquals(List.of("area ended, no list, 0 events", "server saved"), tries);
            assertEquals(again + 1, WholeSave.again());
            assertEquals(PARTS.size(), first.written.size(), () -> "what was written before the end is not written once more: " + first.written);
            assertEquals(Collections.nCopies(6, "test main"), passenger.events, "one for each trade");
            final HolderPeer second = run(false, reader, (made, area, over) -> { });
            assertEquals(List.of("area ended, no list, 0 events", "server saved", "area saved"), tries, "once for him");
            assertEquals(again + 1, WholeSave.again());
            assertEquals(PARTS.size(), second.written.size());
            assertEquals(6, passenger.events.size());
            for (final CompoundTag tag : saved) {
                final CompoundTag he = tag.getList("Passengers", Tag.TAG_COMPOUND).getCompound(0);
                assertEquals("minecraft:wandering_trader", he.getString("id"));
                final ListTag trades = he.getCompound("Offers").getList("Recipes", Tag.TAG_COMPOUND);
                assertEquals(cancels ? 0 : 6, trades.size());
                for (int i = 0; i < trades.size(); ++i) {
                    assertEquals("minecraft:diamond", trades.getCompound(i).getCompound("sell").getString("id"), "what the listener wants");
                }
            }
        } finally {
            server.set(null, before);
        }
    }

    /** The server thread comes at any moment: it gets the chunk when the area is done with it. */
    @Test
    void theUnloadWaitsForTheSave() throws InterruptedException, ReflectiveOperationException {
        for (int i = 0; i < 60; ++i) {
            final long before = ThreadLocalRandom.current().nextLong(400_000L);
            final AtomicBoolean reads = new AtomicBoolean();
            run(false, part -> {
                if (Here.onAreaThread()) {
                    reads.set(true);
                    LockSupport.parkNanos(100_000L);
                    reads.set(false);
                }
            }, (peer, area, over) -> {
                LockSupport.parkNanos(before);
                peer.unload(() -> {
                    Lane.reach(area);
                    assertFalse(reads.get(), "in the middle of a save");
                });
                Lane.over();
            });
        }
    }

    @Test
    void whoSavesDoesNotWait() throws InterruptedException {
        assumeTrue(Areas.ENABLED && weft.Switch.of("saves.whole", true).on());
        final AtomicReference<Throwable> failure = new AtomicReference<>();
        final Thread main = new TickThread(() -> {
            Crew.start(1);
            Areas.begin(true);
            final Area area = new Area(null, 0, false);
            final AtomicBoolean over = new AtomicBoolean();
            Crew.publish(new Work() {
                @Override
                protected void work() {
                    if (Crew.slot() != 1) {
                        return;
                    }
                    final Here here = Here.now();
                    try {
                        here.enter(area);
                        final int[] ran = new int[2];
                        assertTrue(WholeSave.run(() -> ++ran[0]));
                        final long again = WholeSave.again();
                        assertFalse(WholeSave.run(() -> Lane.call(() -> ++ran[1])));
                        assertEquals(again + 1, WholeSave.again());
                        assertEquals(1, ran[0]);
                        assertEquals(0, ran[1]);
                        Lane.call(() -> ++ran[1]); // afterwards it may again
                        assertEquals(1, ran[1]);
                        final IllegalStateException other = new IllegalStateException();
                        try {
                            WholeSave.run(() -> {
                                throw other;
                            });
                            throw new AssertionError("it is lost");
                        } catch (final IllegalStateException thrown) {
                            assertEquals(other, thrown);
                        }
                        Lane.call(() -> ++ran[1]);
                        assertEquals(2, ran[1]);
                    } catch (final Throwable thrown) {
                        failure.compareAndSet(null, thrown);
                    } finally {
                        if (here.area != null) {
                            here.leave();
                        }
                        over.set(true);
                    }
                }
            }, 1);
            while (!over.get()) {
                Lane.serve();
            }
            Crew.withdraw();
            Areas.end();
            Crew.stop();
        }, "test main");
        main.setUncaughtExceptionHandler((thread, thrown) -> failure.compareAndSet(null, thrown));
        main.start();
        main.join(60_000L);
        assertFalse(main.isAlive(), "it hangs");
        assertNull(failure.get(), () -> String.valueOf(failure.get()));
    }
}
