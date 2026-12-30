package weft.entity;

import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.SynchedEntityData;
import weft.Switch;
import weft.Verify;

/**
 * Copies of values that every turn of an entity asks for, in fields of the entity itself. {@code SynchedEntityData} has an
 * object for every value behind an array, an {@code AttributeMap} finds them in a hash table. At the start of a tick none of
 * that is in the processor's cache, and a mob needs a dozen of them to find out that it is alive, does not sleep, does not
 * freeze and has no arrows in it.
 *
 * <p>{@code DataItem.setValue} reports every write to the entity. For attributes the {@code AttributeMap} counts its changes.</p>
 */
public final class DataMirror {

    public static final Switch SWITCH = Switch.of("datamirror", true);
    public static final Switch ATTRIBUTES = Switch.of("attributes", true);

    private DataMirror() {
    }

    /** To be called before a copy is used, only with {@link weft.Weft#VERIFY}. */
    public static <T> void verify(final SynchedEntityData data, final EntityDataAccessor<T> key, final T copy) {
        // a plugin can read on a thread of the network while the server writes, as in Paper (GrimAC: isHandRaised): then it gets the one or the other
        final T value = data.get(key);
        Verify.check("data", value.equals(copy) || !(Thread.currentThread() instanceof ca.spottedleaf.moonrise.common.util.TickThread) || isOfOthers(data), () -> key + " " + value + " " + copy + describe(data, key));
    }

    /**
     * Whether it belongs to another area, whose thread can be writing just now. Who looks for the nearest player goes through all of the level and asks each how visible he is (does he sneak, is he
     * invisible?) before he asks how far away he is: for those of other areas the answer is "too far" with the one value and with the other. What is wrong for longer is seen by their own area.
     */
    private static boolean isOfOthers(final SynchedEntityData data) {
        return data.weft$entity() instanceof final net.minecraft.server.level.ServerPlayer player && weft.area.Here.onAreaThread() && !weft.area.Here.owns(player);
    }

    /** Whether it is the same a moment later (then another thread was just writing), whose it is, and who asks. */
    private static String describe(final SynchedEntityData data, final EntityDataAccessor<?> key) {
        final weft.area.Here here = weft.area.Here.orNull();
        final StringBuilder out = new StringBuilder(", now ").append(data.get(key)).append(", of ").append(data.weft$entity());
        if (data.weft$entity() instanceof final net.minecraft.world.entity.Entity entity) {
            out.append(" of ").append(entity.weft$area);
        }
        out.append(", asked by ").append(Thread.currentThread()).append(" for ").append(here == null ? null : here.area).append(':');
        final StackTraceElement[] calls = Thread.currentThread().getStackTrace();
        for (int i = 4; i < calls.length && i < 16; ++i) {
            out.append(' ').append(calls[i].getFileName()).append(':').append(calls[i].getLineNumber());
        }
        return out.toString();
    }
}
