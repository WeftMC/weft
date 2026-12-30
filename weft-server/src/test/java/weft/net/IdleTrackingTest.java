package weft.net;

import com.google.common.collect.ImmutableList;
import java.util.Set;
import java.util.function.Consumer;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerPlayerConnection;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import weft.entity.ClassInfo;
import weft.entity.Unsafely;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** The second half of the tracker passes over what rests, and over nothing that the players have to hear of in this tick. */
class IdleTrackingTest {

    @BeforeAll
    static void start() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static final class Tracked extends IdleTracking {
        private Tracked(final Entity entity) {
            super(entity);
        }

        @Override
        public void updatePlayer(final ServerPlayer player) {
        }

        @Override
        public void removePlayer(final ServerPlayer player) {
        }
    }

    private static Entity thing() throws ReflectiveOperationException {
        final ItemEntity thing = Unsafely.allocate(ItemEntity.class);
        Unsafely.set(Entity.class, "passengers", thing, ImmutableList.of());
        Unsafely.set(Entity.class, "weft$classInfo", thing, ClassInfo.of(ItemEntity.class));
        thing.setId(1);
        return thing;
    }

    /** One that players see and that has rested for a while. */
    private static int skipAfter(final Consumer<Entity> what) throws ReflectiveOperationException {
        final Entity entity = thing();
        final Tracked tracked = new Tracked(entity);
        final Set<ServerPlayerConnection> seenBy = Set.of();
        tracked.weft$viewers = seenBy;
        tracked.weft$seen = true;
        tracked.weft$epoch = 1L;
        Unsafely.set(IdleTracking.class, "weft$callsLeft", tracked, 30);
        Unsafely.set(IdleTracking.class, "weft$untilCompare", tracked, 5);
        assertEquals(IdleTracking.COUNTED, tracked.weft$skip(entity, seenBy), "at rest");
        what.accept(entity);
        return tracked.weft$skip(entity, seenBy);
    }

    @Test
    void whatRestsIsPassedOver() throws ReflectiveOperationException {
        assertEquals(IdleTracking.COUNTED, skipAfter(entity -> { }));
    }

    @Test
    void whoGetsOnIsShownInTheSameTick() throws ReflectiveOperationException {
        final Entity rider = thing();
        assertEquals(IdleTracking.BUSY, skipAfter(entity -> entity.passengers = ImmutableList.of(rider)));
    }

    @Test
    void everyMarkIsSeen() throws ReflectiveOperationException {
        assertEquals(IdleTracking.BUSY, skipAfter(entity -> entity.weft$dataDirty = true));
        assertEquals(IdleTracking.BUSY, skipAfter(entity -> entity.needsSync = true));
        assertEquals(IdleTracking.BUSY, skipAfter(entity -> entity.syncVelocity = true));
        assertEquals(IdleTracking.BUSY, skipAfter(entity -> entity.syncPosition = true));
    }
}
