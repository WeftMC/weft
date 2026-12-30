package weft.net;

import io.netty.channel.EventLoop;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.SharedConstants;
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** At the end of a tick every event loop flushes. Not all of them are woken by the server thread. */
class TapeEndTest {

    private static final class Loop {

        final TapeReader reader = new LoopQueue(16).reader;
        final List<Runnable> tasks = new ArrayList<>();

        Loop() {
            this.reader.loop = Mockito.mock(EventLoop.class);
            Mockito.doAnswer(call -> this.tasks.add(call.getArgument(0))).when(this.reader.loop).execute(Mockito.any());
        }

        void run() {
            List.copyOf(this.tasks).forEach(Runnable::run);
        }
    }

    /** One is in a handler of a plugin that waits for a database, for example. Its queue is empty, so it looks as if it slept. The players of the others must not wait for that. */
    @Test
    void oneThatStandsHoldsUpNobodyElse() {
        for (int count = 1; count < 7; ++count) {
            for (int stands = -1; stands < count; ++stands) {
                final List<Loop> loops = new ArrayList<>();
                for (int i = 0; i < count; ++i) {
                    loops.add(new Loop());
                }
                Tape.tell(loops.stream().map(loop -> loop.reader).toArray(TapeReader[]::new), true);
                for (int i = 0; i < count; ++i) {
                    if (i != stands && !loops.get(i).tasks.isEmpty()) {
                        loops.get(i).run();
                    }
                }
                for (final Loop loop : loops) {
                    assertEquals(1, loop.tasks.size(), count + " event loops, " + stands + " stands");
                }
            }
        }
    }

    /** The last players have left and nobody gets another packet: the tape does not keep them until somebody joins. */
    @Test
    void whoHasLeftIsNotKept() throws Exception {
        org.junit.jupiter.api.Assumptions.assumeFalse("false".equals(System.getProperty("weft.all"))); // there is nothing to see then
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        final Tape tape = Tape.create();
        final Loop loop = new Loop();
        final Field field = TapeReader.class.getDeclaredField("ALL"); // those of other tests do not read any more
        field.setAccessible(true);
        @SuppressWarnings("unchecked") final List<TapeReader> all = (List<TapeReader>) field.get(null);
        final List<TapeReader> others = List.copyOf(all);
        all.retainAll(List.of(loop.reader));
        try {
            tape.writeSeen(new Roster(new PlayerNumbers()), Audience.NOBODY, new ClientboundRemoveEntitiesPacket(1), true);
            tape.clean();
            assertFalse(tape.isClean(), "nobody has read it yet");
            loop.reader.read(loop.reader.cursors[tape.index], tape.head());
            loop.reader.flushAll(true);
            loop.run();
            tape.clean();
            assertTrue(tape.isClean());
        } finally {
            all.clear();
            all.addAll(others);
        }
    }
}
