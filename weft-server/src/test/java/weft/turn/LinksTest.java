package weft.turn;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.jar.JarFile;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityReference;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.cow.Cow;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import weft.entity.Unsafely;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The code that {@link Links} makes for each class against reflection, for every entity and every goal of the server. */
class LinksTest {

    private static final List<Class<?>> TYPES = new ArrayList<>();

    @BeforeAll
    static void start() throws Exception {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        final Set<String> names = new TreeSet<>();
        for (final String path : System.getProperty("java.class.path").split(File.pathSeparator)) {
            if (path.endsWith(".jar") && new File(path).isFile()) {
                try (final JarFile jar = new JarFile(path)) {
                    jar.stream().map(entry -> entry.getName()).filter(name -> name.startsWith("net/minecraft/world/entity/") && name.endsWith(".class")).forEach(names::add);
                }
            }
        }
        for (final String name : names) {
            final Class<?> type = Class.forName(name.substring(0, name.length() - 6).replace('/', '.'), false, LinksTest.class.getClassLoader());
            if (!Modifier.isAbstract(type.getModifiers()) && (Entity.class.isAssignableFrom(type) || Goal.class.isAssignableFrom(type))) {
                TYPES.add(type);
            }
        }
    }

    /** Somebody who fits into a field of this type. */
    private static Object somebody(final Class<?> field) throws Exception {
        if (field == EntityReference.class) {
            final Entity cow = Unsafely.allocate(Cow.class);
            Unsafely.set(Entity.class, "uuid", cow, java.util.UUID.randomUUID());
            return EntityReference.of(cow);
        }
        for (final Class<?> type : TYPES) {
            if (Entity.class.isAssignableFrom(type) && field.isAssignableFrom(type) && !net.minecraft.world.entity.player.Player.class.isAssignableFrom(type)) {
                return Unsafely.allocate(type);
            }
        }
        return null; // only a player fits, or nobody
    }

    private static List<Field> fields(final Class<?> type) {
        final List<Field> all = new ArrayList<>();
        for (Class<?> at = type; at != Object.class; at = at.getSuperclass()) {
            for (final Field field : at.getDeclaredFields()) {
                final Class<?> held = field.getType();
                if (!Modifier.isStatic(field.getModifiers()) && !Modifier.isFinal(field.getModifiers())
                    && (Entity.class.isAssignableFrom(held) || held == EntityReference.class || held.isInterface() && held.getName().startsWith("net.minecraft.world.entity."))) {
                    field.setAccessible(true);
                    all.add(field);
                }
            }
        }
        return all;
    }

    @Test
    void theCodeReadsWhatReflectionReads() throws Exception {
        int types = 0;
        int read = 0;
        final Mob asking = Unsafely.allocate(Cow.class);
        final List<Entity> found = new ArrayList<>();
        for (final Class<?> type : TYPES) {
            final Object object = Unsafely.allocate(type);
            final List<Field> fields = fields(type);
            final Links.Fields[] made = Links.fields(object);
            assertEquals(fields.stream().map(Field::getDeclaringClass).distinct().count(), made.length, type::getName);
            for (final Links.Fields one : made) {
                assertTrue(one.getClass().isHidden(), () -> "no code of its own for " + type.getName() + " but " + one.getClass());
                assertFalse(one.referToSomebody(object, asking), type::getName);
            }
            final List<Entity> expected = new ArrayList<>();
            for (final Field field : fields) {
                final Object other = somebody(field.getType());
                if (other == null) {
                    continue;
                }
                field.set(object, other);
                boolean refers = false;
                for (final Links.Fields one : made) {
                    refers |= one.referToSomebody(object, asking);
                }
                assertTrue(refers, () -> field + " is not seen");
                expected.add(Links.known(other));
                Links.ofFields(object, found);
                assertEquals(1, found.size(), field::toString);
                assertTrue(found.getFirst() == expected.getLast(), field::toString);
                found.clear();
                field.set(object, null);
                ++read;
            }
            ++types;
        }
        System.out.println("LinksTest: " + types + " classes, " + read + " fields compared");
        assertTrue(types > 300, "only " + types + " classes");
        assertTrue(read > 400, "only " + read + " fields");
    }

    /** Himself, players and those who are gone do not count. */
    @Test
    void whoDoesNotCount() throws Exception {
        final Mob mob = Unsafely.allocate(Cow.class);
        final Entity gone = Unsafely.allocate(Cow.class);
        Unsafely.set(Entity.class, "removalReason", gone, Entity.RemovalReason.KILLED);
        assertFalse(Links.isSomebody(null, mob));
        assertFalse(Links.isSomebody(mob, mob));
        assertFalse(Links.isSomebody(gone, mob));
        assertFalse(Links.isSomebody(Unsafely.allocate(ServerPlayer.class), mob));
        assertFalse(Links.isSomebody(EntityReference.of(java.util.UUID.randomUUID()), mob), "only its id is known");
        assertTrue(Links.isSomebody(Unsafely.allocate(Cow.class), mob));
    }
}
