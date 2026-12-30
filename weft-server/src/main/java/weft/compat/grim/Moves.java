package weft.compat.grim;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.nio.ByteOrder;
import java.util.List;
import net.minecraft.SharedConstants;
import org.jspecify.annotations.Nullable;
import weft.Switch;

/**
 * Packets that say where an entity goes. In a fight they are most of what GrimAC gets: every player sees every other one move in every tick. Only one
 * of its checks wants them, and all it needs are a few numbers. So it is given those from the bytes of the packet: no buffer, no event, no wrapper and no
 * promise, and the packet goes on as in {@link weft.net.Pass}. What it does with the numbers, the transactions it sends and the tasks it keeps are the same.
 *
 * <p>The layout is that of the packets of Minecraft 26.3, the newest that GrimAC 2.3.74 knows. In 26.4 a way with steps also says whether it starts at once, and a place comes with the yaw of the head: what
 * GrimAC will make of that nobody can know yet. So on any other version than 26.3 GrimAC gets these packets itself ({@link #isOurs}), until there is one that knows 26.4 and its class is read again.
 * A place is a way: straight to it, or steps that take so and so many ticks. Nearly every one
 * that the server sends is straight or has one step, see {@code ServerEntity.sendChanges}; a longer one is left to GrimAC. Only for clients of the server's
 * own version.</p>
 *
 * <pre>
 * STEP               number of the entity, steps * 2 + (on the ground ? 1 : 0), [ticks of the step], 3 shorts
 * STEP_AND_ROTATION  the same, yaw, pitch
 * ROTATION           number of the entity, on the ground, yaw, pitch
 * SYNC               number of the entity, 0 or 1 for steps, [number of steps], 3 doubles, [ticks of the step], yaw and pitch as floats, on the ground
 * </pre>
 */
public final class Moves {

    public static final Switch SWITCH = Grim.part("moves");
    /** That of Minecraft 26.3, whose packets are read here. */
    private static final int PROTOCOL = 777;

    public static final int STEP = 0;
    public static final int STEP_AND_ROTATION = 1;
    public static final int ROTATION = 2;
    public static final int SYNC = 3;
    /** Their names in GrimAC, by these numbers. */
    static final List<String> TYPES = List.of("ENTITY_RELATIVE_MOVE", "ENTITY_RELATIVE_MOVE_AND_ROTATION", "ENTITY_ROTATION", "ENTITY_POSITION_SYNC");
    /** Bytes behind the number of the entity if the way is straight, and how many more there are if it has one step. */
    private static final int[] LENGTHS = {1 + 3 * 2, 1 + 3 * 2 + 2, 1 + 2, 1 + 3 * 8 + 2 * 4 + 1};
    private static final int[] MORE = {1, 1, 0, 2};

    private static final VarHandle LONG = MethodHandles.byteArrayViewVarHandle(long[].class, ByteOrder.BIG_ENDIAN);
    private static final VarHandle INT = MethodHandles.byteArrayViewVarHandle(int[].class, ByteOrder.BIG_ENDIAN);
    private static final VarHandle SHORT = MethodHandles.byteArrayViewVarHandle(short[].class, ByteOrder.BIG_ENDIAN);
    private static final Float[] ANGLES = new Float[256];

    static {
        for (int i = 0; i < ANGLES.length; ++i) {
            ANGLES[i] = (byte) i / 0.7111111F; // for clients before 26.3 it multiplies again when it uses it
        }
    }

    private Moves() {
    }

    /** Whether this server writes these packets as they are read here. */
    static boolean isOurs() {
        return SharedConstants.getProtocolVersion() == PROTOCOL;
    }

    /** Where the number of the entity starts. */
    private static int start(final byte[] bytes, final int from) {
        return bytes[from] >= 0 ? from + 1 : from + 2;
    }

    /** Where the content behind the number of the entity starts, -1 if the way has more than one step or the packet is not as long as it has to be. */
    public static int content(final int kind, final byte[] bytes, final int from, final int to) {
        int at = start(bytes, from);
        final int last = Math.min(to, at + 5);
        while (at < last) {
            if (bytes[at++] >= 0) {
                return isKnown(kind, bytes, at, to) ? at : -1;
            }
        }
        return -1;
    }

    private static boolean isKnown(final int kind, final byte[] bytes, final int at, final int to) {
        final int length = to - at;
        if (length < LENGTHS[kind]) {
            return false;
        }
        return switch (steps(kind, bytes, at)) {
            case 0 -> length == LENGTHS[kind];
            case 1 -> length == LENGTHS[kind] + MORE[kind] && ticks(kind, bytes, at) >= 0 && (kind != SYNC || bytes[at + 1] == 1);
            default -> false;
        };
    }

    /** 0 if the way is straight. Neither 0 nor 1 if it is one that is not read here. */
    private static int steps(final int kind, final byte[] bytes, final int at) {
        return kind == ROTATION ? 0 : kind == SYNC ? bytes[at] : bytes[at] >> 1;
    }

    /** @param at the {@link #content} @return how many ticks the only step takes, -1 if the way is straight */
    public static int ticks(final int kind, final byte[] bytes, final int at) {
        return steps(kind, bytes, at) == 0 ? -1 : kind == SYNC ? bytes[at + 2 + 3 * 8] : bytes[at + 1];
    }

    /** Where the three numbers of the place start, for all but {@link #ROTATION}. @param at the {@link #content} */
    public static int numbers(final int kind, final byte[] bytes, final int at) {
        return at + 1 + steps(kind, bytes, at);
    }

    /** Only if {@link #content} has found something. */
    public static int entity(final byte[] bytes, final int from) {
        int entity = 0;
        for (int at = start(bytes, from), shift = 0; ; ++at, shift += 7) {
            entity |= (bytes[at] & 127) << shift;
            if (bytes[at] >= 0) {
                return entity;
            }
        }
    }

    public static double step(final byte[] bytes, final int at) {
        return (short) SHORT.get(bytes, at) / 4096.0;
    }

    /** Where a step leads to: as {@code VecDelta.decode} there, on whole parts of 1/4096 unless nothing changes. */
    public static double after(final double before, final byte[] bytes, final int at) {
        final short step = (short) SHORT.get(bytes, at);
        return step == 0 ? before : (Math.round(before * 4096.0) + step) / 4096.0;
    }

    public static double place(final byte[] bytes, final int at) {
        return Double.longBitsToDouble((long) LONG.get(bytes, at));
    }

    /** @param at the {@link #content} */
    public static @Nullable Float yaw(final int kind, final byte[] bytes, final int at) {
        return rotation(kind, bytes, at, 0);
    }

    public static @Nullable Float pitch(final int kind, final byte[] bytes, final int at) {
        return rotation(kind, bytes, at, 1);
    }

    private static @Nullable Float rotation(final int kind, final byte[] bytes, final int at, final int which) {
        return switch (kind) {
            case STEP_AND_ROTATION -> ANGLES[bytes[numbers(kind, bytes, at) + 3 * 2 + which] & 255];
            case ROTATION -> ANGLES[bytes[at + 1 + which] & 255];
            case SYNC -> Float.intBitsToFloat((int) INT.get(bytes, at + 1 + 3 * 8 + 2 * steps(kind, bytes, at) + 4 * which));
            default -> null;
        };
    }

    /** Verify mode. */
    public static String state(final double x, final double y, final double z, final float yaw, final float pitch, final int used, final int sent) {
        return x + " " + y + " " + z + " " + yaw + " " + pitch + " " + used + " " + sent;
    }
}
