package weft.area;

import ca.spottedleaf.moonrise.common.util.TickThread;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import net.minecraft.network.Connection;
import net.minecraft.server.MinecraftServer;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import weft.compat.protocollib.Door;
import weft.entity.Unsafely;
import weft.lane.PluginChannels;
import weft.net.RandomItems;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;

/** What the areas have put down for the server thread is sent before a crowded area runs, also if all of them were done before the server thread was. */
class PutDownTest {

    @BeforeAll
    static void start() throws Exception {
        RandomItems.registries();
    }

    private static Field field(final Class<?> owner, final String name) throws ReflectiveOperationException {
        final Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    @Test
    @SuppressWarnings("unchecked")
    void nothingIsLeftForTheCrowdToPass() throws ReflectiveOperationException, InterruptedException {
        final List<String> sent = new ArrayList<>();
        final Connection connection = mock(Connection.class);
        Unsafely.set(Connection.class, "weft$door", connection, new Door());
        doAnswer(call -> {
            sent.add("put down");
            return null;
        }).when(connection).weft$sendKept(any(), any(), anyBoolean(), anyInt());
        final Constructor<?> constructor = Class.forName("weft.lane.PluginChannels$Sent").getDeclaredConstructors()[0];
        constructor.setAccessible(true);
        final Queue<Object> queue = (Queue<Object>)field(PluginChannels.class, "QUEUE").get(null);
        queue.add(constructor.newInstance(connection, null, null, true, 0));
        final Throwable[] thrown = {null};
        final boolean[] waits = {true};
        final Thread main = new TickThread(() -> {
            try {
                final Field server = field(MinecraftServer.class, "SERVER");
                final Object before = server.get(null);
                server.set(null, mock(MinecraftServer.class));
                try {
                    AreaRun.handOver();
                    waits[0] = PluginChannels.isWaiting();
                    sent.add("the crowd");
                } finally {
                    server.set(null, before);
                }
            } catch (final Throwable t) {
                thrown[0] = t;
            }
        }, "test main");
        main.start();
        main.join();
        queue.clear();
        assertNull(thrown[0], () -> String.valueOf(thrown[0]));
        assertFalse(waits[0]);
        assertEquals(List.of("put down", "the crowd"), sent);
    }
}
