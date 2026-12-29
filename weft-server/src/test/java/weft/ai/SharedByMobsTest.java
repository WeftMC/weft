package weft.ai;

import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.entity.ai.behavior.BehaviorControl;
import net.minecraft.world.entity.ai.sensing.Sensor;
import net.minecraft.world.entity.schedule.Activity;
import net.minecraft.world.entity.schedule.Schedule;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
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
        final Path place = Path.of(BehaviorControl.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        final List<String> names;
        if (Files.isDirectory(place)) {
            names = names(place);
        } else {
            try (FileSystem jar = FileSystems.newFileSystem(URI.create("jar:" + place.toUri()), Map.of())) {
                names = names(jar.getPath("/"));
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

    /** Villagers of two worlds in which it is not the same time of day. */
    @Test
    void twoTimesOfDayAtOnce() throws InterruptedException {
        final int[] times = {1_000, 5_000, 10_000, 11_500, 15_000, 0};
        final Activity[] right = {Activity.IDLE, Activity.WORK, Activity.MEET, Activity.IDLE, Activity.REST, Activity.REST};
        final AtomicReference<String> wrong = new AtomicReference<>();
        final Thread[] threads = new Thread[times.length];
        for (int i = 0; i < threads.length; ++i) {
            final int time = times[i];
            final Activity wanted = right[i];
            threads[i] = new Thread(() -> {
                for (final long end = System.nanoTime() + 500_000_000L; System.nanoTime() < end && wrong.get() == null; ) {
                    final Activity found = Schedule.VILLAGER_DEFAULT.getActivityAt(time);
                    if (found != wanted) {
                        wrong.set(found + " at " + time);
                    }
                }
            });
            threads[i].start();
        }
        for (final Thread thread : threads) {
            thread.join();
        }
        assertNull(wrong.get());
    }
}
