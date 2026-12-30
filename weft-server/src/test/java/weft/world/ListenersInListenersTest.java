package weft.world;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.debug.LevelDebugSynchronizers;
import net.minecraft.world.level.gameevent.EuclideanGameEventListenerRegistry;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.gameevent.GameEventListener;
import net.minecraft.world.level.gameevent.PositionSource;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * The sensors and catalysts of a section are gone through for one game event, and a listener for somebody else causes the next one in the middle of that. The thread of an area waits there, so it can be any listener of the
 * server. What comes and goes meanwhile has to wait for the end of the first pass, not only for that of the second.
 */
class ListenersInListenersTest {

    @BeforeAll
    static void start() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private final List<GameEventListener> told = new ArrayList<>();
    private final EuclideanGameEventListenerRegistry section = new EuclideanGameEventListenerRegistry(level(), 0, y -> {});

    private static ServerLevel level() {
        final ServerLevel level = Mockito.mock(ServerLevel.class);
        Mockito.when(level.debugSynchronizers()).thenReturn(Mockito.mock(LevelDebugSynchronizers.class));
        return level;
    }

    private static GameEventListener listener() {
        final PositionSource at = Mockito.mock(PositionSource.class);
        Mockito.when(at.getPosition(Mockito.any())).thenReturn(Optional.of(Vec3.ZERO));
        final GameEventListener listener = Mockito.mock(GameEventListener.class);
        Mockito.when(listener.getListenerSource()).thenReturn(at);
        Mockito.when(listener.getListenerRadius()).thenReturn(8);
        return listener;
    }

    private void visit(final Runnable inTheMiddle) {
        this.section.visitInRangeListeners(GameEvent.STEP, Vec3.ZERO, GameEvent.Context.of((net.minecraft.world.entity.Entity) null), (listener, at) -> {
            this.told.add(listener);
            inTheMiddle.run();
        });
    }

    @Test
    void whoComesAndGoesInTheSecondPassWaitsForTheEndOfTheFirst() {
        final GameEventListener first = listener();
        final GameEventListener second = listener();
        final GameEventListener third = listener();
        final GameEventListener late = listener();
        this.section.register(first);
        this.section.register(second);
        this.section.register(third);
        final boolean[] isOver = new boolean[1];
        this.visit(() -> {
            if (!isOver[0]) {
                isOver[0] = true;
                this.visit(() -> {}); // another game event in the same section
                this.section.register(late); // a sensor that is placed behind it
                this.section.unregister(second); // and one that is broken
                this.visit(() -> {});
            }
        });
        // the first pass tells the first; the second pass tells all three; the third pass and the rest of the first one leave out what has gone
        assertEquals(List.of(first, first, second, third, first, third, third), this.told);
        this.told.clear();
        this.visit(() -> {});
        assertEquals(List.of(first, third, late), this.told);
    }
}
