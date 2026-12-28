package weft.area;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import it.unimi.dsi.fastutil.ints.IntSet;
import net.minecraft.world.entity.Entity;
import org.junit.jupiter.api.Test;

/** The ids that an area is given for the entities that it makes. */
public class EntityIdsTest {

    @org.junit.jupiter.api.BeforeAll
    public static void bootstrap() {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
    }

    private static int taken() {
        return Entity.weft$takeIds(1);
    }

    /** A front and a tick in which the area makes so many entities. */
    private static void tick(final Area area, final int entities, final IntSet seen) {
        final int wanted = area.wantedEntityIds();
        if (wanted != 0) {
            area.giveEntityIds(wanted);
        }
        area.countEntityIds();
        for (int i = 0; i < entities; ++i) {
            assertTrue(seen.add(area.nextEntityId()), "twice");
        }
    }

    @Test
    public void oneEntityInEachTickTakesOneId() {
        final Area area = new Area(null, 1, false);
        final IntSet seen = new IntOpenHashSet();
        final int before = taken();
        for (int i = 0; i < 10_000; ++i) {
            tick(area, 1, seen);
        }
        final int used = taken() - before;
        assertTrue(used < 10_100, () -> used + " ids for 10000 entities");
    }

    @Test
    public void noIdComesTwice() {
        final Area[] areas = {new Area(null, 1, false), new Area(null, 2, false)};
        final IntSet seen = new IntOpenHashSet();
        final java.util.Random random = new java.util.Random(4);
        int all = 0;
        for (int i = 0; i < 5000; ++i) {
            for (final Area area : areas) {
                final int entities = random.nextInt(10) == 0 ? random.nextInt(200) : random.nextInt(4);
                tick(area, entities, seen);
                all += entities;
            }
        }
        assertEquals(all, seen.size());
    }
}
