package weft.ai;

import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.entity.ai.behavior.BehaviorControl;
import net.minecraft.world.entity.ai.sensing.Sensor;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What exists once for all mobs is used by several threads at the same time. A behaviour remembers whether it is running, so each brain needs its own. */
class SharedByMobsTest {

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void noBehaviourIsThereOnceForAllMobs() throws IOException, URISyntaxException {
        final Set<String> names = new TreeSet<>(); // the classes may be in more than one place: those that have changed since the last build beside the others
        for (final URL folder : Collections.list(BehaviorControl.class.getClassLoader().getResources("net/minecraft/world/entity/"))) {
            final String place = folder.toString();
            if (place.startsWith("jar:")) {
                try (FileSystem jar = FileSystems.newFileSystem(URI.create(place.substring(0, place.indexOf("!/"))), Map.of())) {
                    names.addAll(names(jar.getPath("/")));
                }
            } else {
                names.addAll(names(Path.of(folder.toURI()).resolve("../../../..").normalize()));
            }
        }
        final List<String> shared = new ArrayList<>();
        for (final String name : names) {
            try {
                for (final Field field : Class.forName(name, false, BehaviorControl.class.getClassLoader()).getDeclaredFields()) {
                    if (Modifier.isStatic(field.getModifiers()) && (BehaviorControl.class.isAssignableFrom(field.getType()) || Sensor.class.isAssignableFrom(field.getType()))) {
                        shared.add(name + "." + field.getName());
                    }
                }
            } catch (final ClassNotFoundException gone) {
                throw new AssertionError(name, gone);
            }
        }
        assertTrue(names.size() > 900, () -> "looked at " + names.size() + " classes only");
        assertEquals(List.of(), shared);
    }

    private static List<String> names(final Path root) throws IOException {
        try (Stream<Path> files = Files.walk(root.resolve("net/minecraft/world/entity"))) {
            return files.map(file -> root.relativize(file).toString().replace('/', '.')).filter(name -> name.endsWith(".class")).map(name -> name.substring(0, name.length() - 6)).toList();
        }
    }
}
