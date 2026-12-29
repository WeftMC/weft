package weft.net;

import java.util.Set;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerPlayerConnection;
import net.minecraft.world.entity.Entity;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import weft.entity.ClassInfo;
import weft.entity.Unsafely;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Something is sent about an entity that nobody sees while its area is so new that its view has not looked at any player: a teleport of a few players out of a crowd makes such an area.
 * The next look at the trackers ended the server.
 */
class NewViewTest {

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static final class Tracker extends TrackedViewers {

        Tracker(final Entity entity) {
            super(entity);
        }

        @Override
        public void updatePlayer(final ServerPlayer player) {
        }

        @Override
        public void removePlayer(final ServerPlayer player) {
        }
    }

    @Test
    void sendingBeforeTheFirstLookLeavesTheTrackerUsable() throws ReflectiveOperationException {
        org.junit.jupiter.api.Assumptions.assumeFalse("false".equals(System.getProperty("weft.all"))); // there is nothing to see then
        final ServerPlayer entity = Unsafely.allocate(ServerPlayer.class);
        entity.setId(1);
        Unsafely.set(Entity.class, "weft$classInfo", entity, ClassInfo.of(ServerPlayer.class));
        final Tracker tracker = new Tracker(entity);
        final Set<ServerPlayerConnection> nobody = SeenBySet.create(tracker);
        tracker.weft$range = Unsafely.allocate(ChunkAudience.Range.class); // from the old area
        final ViewTracker view = new ViewTracker(new PlayerNumbers());
        assertEquals(0, view.words);

        assertTrue(SeenBySet.reportsTo(tracker, nobody));
        assertNotNull(tracker.weft$audience(nobody, view));

        assertNotNull(tracker.weft$range); // that is the state the server ended in
        assertEquals(0, tracker.weft$touchBits());
    }
}
