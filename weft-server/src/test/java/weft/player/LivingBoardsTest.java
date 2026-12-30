package weft.player;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.bukkit.craftbukkit.scoreboard.CraftScoreboard;
import org.bukkit.craftbukkit.util.WeakCollection;
import org.junit.jupiter.api.Test;

/** Several threads look at all scoreboards while some of them are forgotten. */
public class LivingBoardsTest {

    private static CraftScoreboard board() throws Exception {
        final java.lang.reflect.Constructor<CraftScoreboard> constructor = CraftScoreboard.class.getDeclaredConstructor(net.minecraft.world.scores.Scoreboard.class);
        constructor.setAccessible(true);
        return constructor.newInstance(new net.minecraft.world.scores.Scoreboard());
    }

    @Test
    public void severalLookWhileSomeAreForgotten() throws Exception {
        final WeakCollection<CraftScoreboard> all = new WeakCollection<>();
        final CraftScoreboard kept = board();
        all.add(kept);
        final AtomicReference<Throwable> thrown = new AtomicReference<>();
        final List<Thread> threads = new ArrayList<>();
        final long end = System.nanoTime() + 1_000_000_000L;
        for (int i = 0; i < 3; ++i) {
            final Thread thread = new Thread(() -> {
                try {
                    while (System.nanoTime() < end) {
                        BoardIndex.living(all);
                    }
                } catch (final Throwable e) {
                    thrown.set(e);
                }
            });
            thread.start();
            threads.add(thread);
        }
        while (System.nanoTime() < end) {
            for (int i = 0; i < 200; ++i) {
                synchronized (all) {
                    all.add(board());
                }
            }
            System.gc();
        }
        for (final Thread thread : threads) {
            thread.join();
        }
        assertEquals(null, thrown.get());
        System.gc();
        assertEquals(kept, BoardIndex.living(all).get(0));
    }
}
