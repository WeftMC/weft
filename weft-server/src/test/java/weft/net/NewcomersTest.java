package weft.net;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.common.collect.ImmutableList;
import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundEntityPositionSyncPacket;
import net.minecraft.network.protocol.game.ClientboundMoveEntityPacket;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.server.network.ServerPlayerConnection;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Marker;
import net.minecraft.world.entity.PositionMoveRotation;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import weft.entity.Unsafely;

/** Who gets the whole position when somebody begins to see an entity. */
public class NewcomersTest {

    @BeforeAll
    static void start() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static ServerPlayer player() throws Exception {
        final ServerPlayer player = Unsafely.allocate(ServerPlayer.class);
        player.connection = Unsafely.allocate(ServerGamePacketListenerImpl.class);
        return player;
    }

    @Test
    public void onlyThoseWhoCameAndAreStillThere() throws Exception {
        final ServerPlayer old = player();
        final ServerPlayer first = player();
        final ServerPlayer second = player();
        final Set<ServerPlayerConnection> viewers = new HashSet<>(List.of(old.connection, first.connection, second.connection));
        final Newcomers newcomers = new Newcomers();
        newcomers.add(first);
        newcomers.add(second);
        newcomers.add(first);
        assertEquals(2, newcomers.among(viewers).size());
        assertTrue(newcomers.among(viewers).stream().anyMatch(player -> player == first) && newcomers.among(viewers).stream().anyMatch(player -> player == second));
        // one goes in the same tick
        viewers.remove(first.connection);
        assertEquals(1, newcomers.among(viewers).size());
        assertSame(second, newcomers.among(viewers).get(0));
        newcomers.remove(second);
        assertEquals(List.of(), newcomers.among(viewers));
    }

    @Test
    public void nobodyIsLeftOutIfAllAreNew() throws Exception {
        final ServerPlayer first = player();
        final ServerPlayer second = player();
        final Set<ServerPlayerConnection> viewers = new HashSet<>(List.of(first.connection, second.connection));
        final Newcomers newcomers = new Newcomers();
        newcomers.add(first);
        newcomers.add(second);
        assertNull(newcomers.among(viewers));
    }

    /** What the check compares with: the differences added up as a client does it. */
    @Test
    public void theCopyOfAClientAddsUpWhatItIsSent() {
        final Vec3 start = new Vec3(10.123456789, 64.0, -3.987654321);
        final ClientCopy copy = new ClientCopy(new ClientboundEntityPositionSyncPacket(1, new PositionMoveRotation(start, Vec3.ZERO, 12.34F, 5.6F), true));
        assertTrue(copy.has(start, 12.34F, 5.6F, true));
        copy.move(Tape.POS, 0, 0, 0, (byte) 0, (byte) 0, true);
        copy.move(Tape.MOTION, 100, 100, 100, (byte) 0, (byte) 0, false);
        assertTrue(copy.has(start, 12.34F, 5.6F, true));
        copy.move(Tape.POS, 4096, 0, 0, (byte) 0, (byte) 0, true);
        assertTrue(!copy.has(start.add(1.0, 0.0, 0.0), 12.34F, 5.6F, true)); // rounded: a newcomer would have another base than this one
        copy.move(Tape.ROT, 0, 0, 0, (byte) 64, (byte) 0, true);
        assertTrue(!copy.has(start, 12.34F, 5.6F, true));
    }

    /** A line that keeps what is sent to it alone. */
    private static final class Line extends ServerGamePacketListenerImpl {

        List<Packet<?>> sent;

        private Line() {
            super(null, null, null, null); // never runs
        }

        @Override
        public void send(final Packet<?> packet) {
            this.sent.add(packet);
        }
    }

    private static ServerPlayer listener(final List<Packet<?>> sent) throws Exception {
        final ServerPlayer player = Unsafely.allocate(ServerPlayer.class);
        final Line line = Unsafely.allocate(Line.class);
        line.sent = sent;
        player.connection = line;
        return player;
    }

    /** One chunk that is everywhere, or none. */
    private static final class Chunks extends ServerChunkCache {

        LevelChunk chunk;

        private Chunks() {
            super(null, null, null, null, null, null, 0, 0, false, null, null, null); // never runs
        }

        @Override
        public LevelChunk getChunkAtIfLoadedImmediately(final int x, final int z) {
            return this.chunk;
        }
    }

    private static ServerLevel level() throws Exception {
        final ServerLevel level = Unsafely.allocate(ServerLevel.class);
        final Chunks chunks = Unsafely.allocate(Chunks.class);
        chunks.chunk = Unsafely.allocate(LevelChunk.class);
        Unsafely.set(ServerLevel.class, "chunkSource", level, chunks);
        return level;
    }

    /** An entity of which there is as much as the tracker reads. For it, blocks are at 4, 63, 7. */
    private static Marker entity(final Vec3 position) throws Exception {
        final Marker entity = Unsafely.allocate(Marker.class);
        final SynchedEntityData data = Unsafely.allocate(SynchedEntityData.class);
        final Field items = SynchedEntityData.class.getDeclaredField("itemsById");
        Unsafely.set(SynchedEntityData.class, "itemsById", data, Array.newInstance(items.getType().getComponentType(), 0));
        Unsafely.set(Entity.class, "entityData", entity, data);
        Unsafely.set(Entity.class, "position", entity, position);
        Unsafely.set(Entity.class, "deltaMovement", entity, Vec3.ZERO);
        Unsafely.set(Entity.class, "onGround", entity, true);
        Unsafely.set(Entity.class, "bb", entity, new AABB(4.4, 64.0, 7.4, 4.6, 64.25, 7.6));
        entity.passengers = ImmutableList.of();
        return entity;
    }

    /**
     * {@link ServerEntity#sendChanges} itself, for things that go a little, turn, stand still and are seen by somebody new now and then. Paper sends the whole position to everybody then. Whoever is
     * not sent it here has to have the very same numbers: a step reaches a client only rounded, so the place that the tracker remembers is not proof enough.
     */
    @Test
    public void whoIsNotToldHasExactlyWhatPaperSends() throws Exception {
        final Random random = new Random(7);
        int toOne = 0;
        int toAll = 0;
        int behindBlock = 0;
        for (int round = 0; round < 400; round++) {
            final List<Packet<?>> toEverybody = new ArrayList<>();
            final List<Packet<?>> toNewcomer = new ArrayList<>();
            final Set<ServerPlayerConnection> viewers = new HashSet<>();
            final Marker entity = entity(new Vec3(random.nextDouble() * 100.0, 64.0, random.nextDouble() * 100.0));
            final ServerLevel level = level();
            final ServerEntity tracker = new ServerEntity(level, entity, 1 + random.nextInt(20), false, toEverybody::add, viewers);
            final ServerPlayer old = listener(new ArrayList<>());
            viewers.add(old.connection);
            tracker.onPlayerAdd(old);
            ClientCopy client = null;
            int still = 0;
            int block = Integer.MIN_VALUE / 2;
            for (int tick = 0; tick < 1200; tick++) {
                MinecraftServer.currentTick = 1000 + tick;
                if (random.nextInt(300) == 0) {
                    BlockNews.at(level, new BlockPos(4, 63, 7));
                    block = tick;
                }
                if (still > 0) {
                    still--;
                } else if (random.nextInt(12) == 0) {
                    still = random.nextInt(300);
                } else {
                    final double most = random.nextInt(3) == 0 ? 0.0001 : 0.2;
                    if (random.nextInt(4) != 0) Unsafely.set(Entity.class, "position", entity, entity.position().add(random.nextDouble() * most, 0.0, random.nextDouble() * most));
                    if (random.nextInt(4) == 0) entity.setYRot(random.nextInt(3) == 0 ? 90.0F : random.nextFloat() * 180.0F);
                }
                final boolean comes = tick > 0 && random.nextInt(25) == 0;
                if (comes) {
                    viewers.removeIf(connection -> connection != old.connection);
                    final ServerPlayer newcomer = listener(toNewcomer);
                    viewers.add(newcomer.connection);
                    tracker.onPlayerAdd(newcomer);
                }
                toEverybody.clear();
                toNewcomer.clear();
                tracker.sendChanges();
                for (final Packet<?> packet : toEverybody) {
                    if (packet instanceof final ClientboundEntityPositionSyncPacket sync) {
                        client = new ClientCopy(sync);
                    } else if (packet instanceof final ClientboundMoveEntityPacket move) {
                        final int kind = !move.hasPosition() ? Tape.ROT : move.hasRotation() ? Tape.POS_ROT : Tape.POS;
                        client.move(kind, move.getXa(), move.getYa(), move.getZa(), Mth.packDegrees(move.getyRot()), Mth.packDegrees(move.getxRot()), move.isOnGround());
                    }
                }
                if (comes) {
                    if (toNewcomer.isEmpty()) {
                        toAll++;
                        assertTrue(toEverybody.stream().anyMatch(packet -> packet instanceof ClientboundEntityPositionSyncPacket));
                    } else {
                        toOne++;
                        assertEquals(1, toNewcomer.size());
                        assertEquals(PositionMoveRotation.of(entity), ((ClientboundEntityPositionSyncPacket) toNewcomer.get(0)).values());
                    }
                    if (tick - block <= ServerEntity.FORCED_POS_UPDATE_PERIOD) {
                        behindBlock++;
                        assertTrue(toNewcomer.isEmpty(), "a block has changed there, and somebody may have it too low");
                    }
                    assertTrue(client.has(entity.position(), entity.getYRot(), entity.getXRot(), entity.onGround()), () -> "somebody who has seen it for longer has not the place " + entity.position());
                }
            }
        }
        System.out.println("NewcomersTest: " + (toOne + toAll) + " came: the position went to one of them " + toOne + " times, to all " + toAll + " times, " + behindBlock + " of them soon after a block had changed");
        assertTrue(!Newcomers.SWITCH.enabled() || toOne > 1000);
        assertTrue(toAll > 1000 && behindBlock > 1000);
    }

    /** Paper sends everybody the whole position after 400 looks without one. A client whose own numbers have been spoiled by a plugin gets them right that way, also where somebody comes all the time. */
    @Test
    public void theOthersGetTheWholePositionNowAndThen() throws Exception {
        final List<Packet<?>> toEverybody = new ArrayList<>();
        final List<Packet<?>> toNewcomer = new ArrayList<>();
        final Set<ServerPlayerConnection> viewers = new HashSet<>();
        MinecraftServer.currentTick = 1000;
        final ServerEntity tracker = new ServerEntity(level(), entity(new Vec3(1.5, 64.0, 2.5)), 1, false, toEverybody::add, viewers);
        final ServerPlayer old = listener(new ArrayList<>());
        viewers.add(old.connection);
        tracker.onPlayerAdd(old);
        int last = 0;
        int longest = 0;
        for (int tick = 0; tick < 4000; tick++) {
            if (tick % 50 == 49) {
                viewers.removeIf(connection -> connection != old.connection);
                final ServerPlayer newcomer = listener(toNewcomer);
                viewers.add(newcomer.connection);
                tracker.onPlayerAdd(newcomer);
            }
            toEverybody.clear();
            tracker.sendChanges();
            if (toEverybody.stream().anyMatch(packet -> packet instanceof ClientboundEntityPositionSyncPacket)) {
                longest = Math.max(longest, tick - last);
                last = tick;
            }
        }
        longest = Math.max(longest, 4000 - last);
        System.out.println("NewcomersTest: the others wait at most " + longest + " looks for the whole position, " + toNewcomer.size() + " came alone");
        assertTrue(longest <= 401, longest + " looks without it");
        assertTrue(!Newcomers.SWITCH.enabled() || toNewcomer.size() > 40);
    }

    @Test
    public void whereABlockHasChangedLately() throws Exception {
        org.junit.jupiter.api.Assumptions.assumeTrue(Newcomers.SWITCH.enabled());
        final ServerLevel level = level();
        MinecraftServer.currentTick = 70_000;
        final AABB lies = new AABB(4.4, 64.0, 7.4, 4.6, 64.25, 7.6);
        final AABB onTheEdge = new AABB(4.9, 64.0, 7.4, 5.15, 64.25, 7.65);
        assertTrue(!BlockNews.isRecent(level, lies));
        BlockNews.at(level, new BlockPos(5, 10, 7));
        assertTrue(!BlockNews.isRecent(level, lies) && BlockNews.isRecent(level, onTheEdge));
        BlockNews.at(level, new BlockPos(3, 64, 7), Direction.UP);
        assertTrue(!BlockNews.isRecent(level, lies));
        BlockNews.at(level, new BlockPos(3, 64, 7), Direction.EAST); // somebody puts a block where it lies
        assertTrue(BlockNews.isRecent(level, lies));
        MinecraftServer.currentTick += ServerEntity.FORCED_POS_UPDATE_PERIOD + 1;
        assertTrue(BlockNews.isRecent(level, lies));
        MinecraftServer.currentTick += 10;
        assertTrue(!BlockNews.isRecent(level, lies) && !BlockNews.isRecent(level, onTheEdge));
        ((Chunks) level.getChunkSource()).chunk = null;
        assertTrue(BlockNews.isRecent(level, lies)); // nobody knows
    }
}
