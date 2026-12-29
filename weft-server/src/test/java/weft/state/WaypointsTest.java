package weft.state;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.waypoints.ServerWaypointManager;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.waypoints.WaypointTransmitter;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** The locator bar while several threads tick: nothing of it is written before all are at rest, and nothing is forgotten. */
class WaypointsTest {

    @BeforeAll
    static void start() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void changesComeFirstAndMovesOnce() {
        final Waypoints waypoints = new Waypoints();
        final ServerWaypointManager manager = mock(ServerWaypointManager.class);
        final WaypointTransmitter shown = mock(WaypointTransmitter.class);
        final ServerPlayer receiver = mock(ServerPlayer.class);
        final ServerPlayer left = mock(ServerPlayer.class);
        final List<String> order = new ArrayList<>();
        when(manager.weft$receives(receiver)).thenReturn(true);
        doAnswer(call -> order.add("moved")).when(manager).updateWaypoint(any());
        doAnswer(call -> order.add("receiver")).when(manager).updatePlayer(any());
        waypoints.moved(manager, shown);
        waypoints.moved(manager, shown);
        waypoints.moved(manager, receiver);
        waypoints.moved(manager, left);
        waypoints.change(() -> order.add("comes"));
        waypoints.change(() -> order.add("goes"));
        verify(manager, never()).updateWaypoint(any());
        waypoints.catchUp();
        assertEquals(List.of("comes", "goes", "moved", "receiver"), order);
        verify(manager, never()).updatePlayer(left);
        waypoints.catchUp();
        verify(manager, times(1)).updateWaypoint(shown);
        assertEquals(4, order.size());
    }

    /** The check finds who still has an old place, and says nothing if only the kind of the connection is another one after the next move, as in Paper. */
    @Test
    void anOldPlaceIsFound() {
        final ServerLevel level = mock(ServerLevel.class);
        final GameRules rules = mock(GameRules.class);
        when(level.getGameRules()).thenReturn(rules);
        when(rules.get(GameRules.LOCATOR_BAR)).thenReturn(true);
        final ServerWaypointManager manager = new ServerWaypointManager();
        final ServerPlayer other = mock(ServerPlayer.class);
        when(other.level()).thenReturn(level);
        final WaypointTransmitter shown = mock(WaypointTransmitter.class);
        final WaypointTransmitter.ChunkConnection connection = mock(WaypointTransmitter.ChunkConnection.class);
        when(shown.makeWaypointConnectionWith(other)).thenReturn(java.util.Optional.of(connection));
        manager.addPlayer(other);
        manager.trackWaypoint(shown);
        when(connection.isBroken()).thenReturn(true);
        assertNull(manager.weft$stale(shown, false));
        when(connection.distanceChessboard()).thenReturn(1);
        assertNotNull(manager.weft$stale(shown, false));
        assertNotNull(manager.weft$stale(other, true));
        assertNull(manager.weft$stale(mock(WaypointTransmitter.class), false), "that is somebody else");
    }

    /** Whoever looks round without a step writes only what he sees himself. Somebody who has been teleported in the tick in which he joined still has an old place of him then, as in Paper: that is no fault of the notes. */
    @Test
    void whoOnlyLooksRoundSaysNothingAboutHisPlaceForOthers() {
        final ServerLevel level = mock(ServerLevel.class);
        final GameRules rules = mock(GameRules.class);
        when(level.getGameRules()).thenReturn(rules);
        when(rules.get(GameRules.LOCATOR_BAR)).thenReturn(true);
        final ServerWaypointManager manager = new ServerWaypointManager();
        final ServerPlayer looks = mock(ServerPlayer.class);
        final ServerPlayer joins = mock(ServerPlayer.class);
        when(looks.level()).thenReturn(level);
        when(joins.level()).thenReturn(level);
        final WaypointTransmitter.ChunkConnection old = mock(WaypointTransmitter.ChunkConnection.class);
        when(looks.makeWaypointConnectionWith(joins)).thenReturn(java.util.Optional.of(old));
        when(joins.makeWaypointConnectionWith(looks)).thenReturn(java.util.Optional.empty());
        when(looks.isTransmittingWaypoint()).thenReturn(true);
        manager.addPlayer(looks);
        manager.addPlayer(joins);
        when(old.distanceChessboard()).thenReturn(1); // he is somewhere else now, and has not told the bar
        manager.updatePlayer(looks);
        assertNull(manager.weft$stale(looks, true));
        assertNotNull(manager.weft$stale(joins, true));
        assertNotNull(manager.weft$stale(looks, false), "if he had moved, that would have been a fault");
    }

    /** The server thread handles many packets of somebody who moves: all others are looked at once, at the end, and he is where he is then. */
    @Test
    void manyPacketsOfOneWhoMoves() {
        assumeTrue(weft.Switch.of("waypoints.once", true).on());
        final ServerLevel level = mock(ServerLevel.class);
        final GameRules rules = mock(GameRules.class);
        when(level.getGameRules()).thenReturn(rules);
        when(rules.get(GameRules.LOCATOR_BAR)).thenReturn(true);
        final ServerWaypointManager manager = new ServerWaypointManager();
        final ServerPlayer other = mock(ServerPlayer.class);
        when(other.level()).thenReturn(level);
        final WaypointTransmitter shown = mock(WaypointTransmitter.class);
        final WaypointTransmitter.Connection connection = mock(WaypointTransmitter.Connection.class);
        when(shown.makeWaypointConnectionWith(other)).thenReturn(java.util.Optional.of(connection));
        manager.addPlayer(other);
        manager.trackWaypoint(shown);
        verify(connection, times(1)).connect();
        manager.updateWaypoint(shown);
        verify(connection, times(1)).update();
        final Waypoints waypoints = Waypoints.OF_ALL_LEVELS;
        final boolean outer = waypoints.beginPackets();
        final boolean inner = waypoints.beginPackets(); // a round within the loop at the start of the tick
        for (int i = 0; i < 100; ++i) {
            manager.updateWaypoint(shown);
            manager.updatePlayer(other);
        }
        waypoints.endPackets(inner);
        verify(connection, times(1)).update();
        waypoints.endPackets(outer);
        verify(connection, times(3)).update(); // once for the one who is shown, once for the one who has the bar
        manager.updateWaypoint(shown);
        verify(connection, times(4)).update();
        assertTrue(waypoints.beginPackets());
        manager.updateWaypoint(shown);
        manager.untrackWaypoint(shown); // he leaves before the end
        waypoints.endPackets(true);
        verify(connection, times(4)).update();
        verify(connection, times(1)).disconnect();
    }

    @Test
    void severalThreadsAtOnce() throws InterruptedException {
        final Waypoints waypoints = new Waypoints();
        final int[] count = {0};
        final CountDownLatch go = new CountDownLatch(1);
        final List<Thread> threads = new ArrayList<>();
        for (int i = 0; i < 4; ++i) {
            final Thread thread = new Thread(() -> {
                try {
                    go.await();
                } catch (final InterruptedException e) {
                    return;
                }
                for (int j = 0; j < 50_000; ++j) {
                    waypoints.change(() -> ++count[0]);
                }
            });
            thread.start();
            threads.add(thread);
        }
        go.countDown();
        for (final Thread thread : threads) {
            thread.join();
        }
        waypoints.catchUp();
        assertEquals(200_000, count[0]);
    }
}
