package weft.entity;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import net.minecraft.SharedConstants;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SyncedDataHolder;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** The copies of {@link DataMirror}, with two threads that write the same value. */
class DataCopyTest {

    @BeforeAll
    static void start() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    /**
     * GrimAC lets a player stop using an item on a thread of the network while the server thread lets him start. If the second one writes the value and the copy between the two writes of the first one, the copy is wrong
     * from then on: the same value once more changes nothing, and he can neither eat nor block until he joins again.
     */
    @Test
    void theCopyIsOfTheOneWhoseValueStays() throws Exception {
        assumeTrue(DataMirror.SWITCH.enabled());
        final Slow holder = new Slow();
        final SynchedEntityData data = new SynchedEntityData.Builder(holder).define(Slow.NUMBER, 0).build();
        final Thread first = new Thread(() -> data.set(Slow.NUMBER, 1));
        final Thread second = new Thread(() -> {
            data.set(Slow.NUMBER, 2);
            holder.goOn.countDown();
        });
        first.start();
        assertTrue(holder.between.await(20L, TimeUnit.SECONDS), "nobody was told of the first value");
        second.start();
        first.join(20_000L);
        second.join(20_000L);
        assertEquals(2, data.get(Slow.NUMBER));
        assertEquals(2, holder.copy);
    }

    /** Is held up after the first value was written and before the copy is. */
    private static final class Slow implements SyncedDataHolder {

        private static final EntityDataAccessor<Integer> NUMBER = SynchedEntityData.defineId(Slow.class, EntityDataSerializers.INT);

        final CountDownLatch between = new CountDownLatch(1);
        final CountDownLatch goOn = new CountDownLatch(1);
        volatile int copy;

        @Override
        public void weft$dataChanged(final int id, final Object value) {
            if ((Integer) value == 1) {
                this.between.countDown();
                try {
                    this.goOn.await(500L, TimeUnit.MILLISECONDS); // in vain if the other one has to wait
                } catch (final InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
            this.copy = (Integer) value;
        }

        @Override
        public void onSyncedDataUpdated(final EntityDataAccessor<?> key) {
        }

        @Override
        public void onSyncedDataUpdated(final List<SynchedEntityData.DataValue<?>> values) {
        }
    }
}
