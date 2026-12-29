package weft.team;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.SharedConstants;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.AttackRange;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What the plan knows of the kinds of entities that this version of the game has. */
class KnownKindsTest {

    @BeforeAll
    static void start() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    /** A name that has gone is no error anywhere else: the kind would only be learned again on every start. */
    @Test
    void everyNameInTheListIsAClassOfTheServer() throws Exception {
        final List<String> missing = new ArrayList<>();
        int lines = 0;
        try (final BufferedReader reader = new BufferedReader(new InputStreamReader(Kind.class.getResourceAsStream("/weft/team-known.txt"), StandardCharsets.UTF_8))) {
            for (String line; (line = reader.readLine()) != null; ) {
                if (line.startsWith("#") || line.isBlank()) {
                    continue;
                }
                ++lines;
                final String[] parts = line.split(" ");
                for (final String part : parts) {
                    if (part.startsWith("net.minecraft.")) {
                        try {
                            Class.forName(part, false, Kind.class.getClassLoader());
                        } catch (final ClassNotFoundException e) {
                            missing.add(part);
                        }
                    }
                }
                assertTrue(Entity.class.isAssignableFrom(Class.forName(parts[0], false, Kind.class.getClassLoader())), parts[0]);
            }
        }
        assertEquals(List.of(), missing);
        assertTrue(lines > 400);
    }

    /** Whoever charges with a spear hits others that he does not touch. */
    @Test
    void aSpearReachesFurther() {
        final Zombie zombie = Mockito.mock(Zombie.class);
        final ItemStack spear = new ItemStack(Items.IRON_SPEAR);
        assertTrue(spear.has(DataComponents.KINETIC_WEAPON), "the item is no such weapon any more: what is it now?");
        final AttackRange range = spear.get(DataComponents.ATTACK_RANGE);
        Mockito.when(zombie.getUseItem()).thenReturn(spear);
        Mockito.when(zombie.entityAttackRange()).thenReturn(range);
        Mockito.when(zombie.getKnownMovement()).thenReturn(new Vec3(0.0, 0.0, 2.0));
        assertEquals(0.0, Kind.ofSpear(zombie), "he only holds it");
        Mockito.when(zombie.isUsingItem()).thenReturn(true);
        assertEquals(range.effectiveMaxRange(zombie) + range.hitboxMargin() + 2.0, Kind.ofSpear(zombie), 1.0E-6);
        assertTrue(Kind.ofSpear(zombie) > 2.0);
        Mockito.when(zombie.getUseItem()).thenReturn(new ItemStack(Items.BOW));
        assertEquals(0.0, Kind.ofSpear(zombie));
        assertEquals(0.0, Kind.ofSpear(Mockito.mock(ItemEntity.class)));
    }
}
