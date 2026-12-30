package weft.net;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.nio.ByteOrder;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.PacketType;
import net.minecraft.network.protocol.game.GamePacketTypes;
import net.minecraft.network.protocol.game.GameProtocols;
import net.minecraft.network.protocol.game.VecDelta;
import net.minecraft.world.entity.PositionPath;
import net.minecraft.world.entity.PositionStep;
import net.minecraft.world.phys.Vec3;
import weft.Switch;

/**
 * The same bytes as from the codecs of Minecraft, for the small packets that a crowd consists of. A codec goes through a table and four or more objects for each packet, which takes many times longer
 * than to write ten bytes. A plugin that looks at every packet makes the server encode each of them once for every player: what it has changed in one of them counts, so the bytes that somebody
 * else has got cannot be taken. See {@code Packet.weft$put}.
 */
public final class QuickBytes {

    public static final Switch SWITCH = Switch.of("quickbytes", true);
    /** No packet that knows this way is longer. */
    static final int MOST = 96;

    private static final VarHandle SHORT = MethodHandles.byteArrayViewVarHandle(short[].class, ByteOrder.BIG_ENDIAN);
    private static final VarHandle INT = MethodHandles.byteArrayViewVarHandle(int[].class, ByteOrder.BIG_ENDIAN);
    private static final VarHandle LONG = MethodHandles.byteArrayViewVarHandle(long[].class, ByteOrder.BIG_ENDIAN);

    private static final Map<PacketType<?>, Integer> NUMBERS = new IdentityHashMap<>();

    static {
        GameProtocols.CLIENTBOUND_TEMPLATE.details().listPackets(NUMBERS::put);
    }

    // what the packet begins with, -1: there is no such packet
    public static final int MOVE = number(GamePacketTypes.CLIENTBOUND_MOVE_ENTITY_POS);
    public static final int MOVE_AND_TURN = number(GamePacketTypes.CLIENTBOUND_MOVE_ENTITY_POS_ROT);
    public static final int TURN = number(GamePacketTypes.CLIENTBOUND_MOVE_ENTITY_ROT);
    public static final int HEAD = number(GamePacketTypes.CLIENTBOUND_ROTATE_HEAD);
    public static final int MOTION = number(GamePacketTypes.CLIENTBOUND_SET_ENTITY_MOTION);
    public static final int SYNC = number(GamePacketTypes.CLIENTBOUND_ENTITY_POSITION_SYNC);
    public static final int ANIMATE = number(GamePacketTypes.CLIENTBOUND_ANIMATE);
    public static final int SWING = number(GamePacketTypes.CLIENTBOUND_SWING_ANIMATION);
    public static final int ENTITY_EVENT = number(GamePacketTypes.CLIENTBOUND_ENTITY_EVENT);
    public static final int BLOCK_CRACKS = number(GamePacketTypes.CLIENTBOUND_BLOCK_DESTRUCTION);
    public static final int BLOCK = number(GamePacketTypes.CLIENTBOUND_BLOCK_UPDATE);
    public static final int HURT = number(GamePacketTypes.CLIENTBOUND_HURT_ANIMATION);

    private static final boolean KNOWN = NUMBERS.size() > 0 && Math.min(Math.min(Math.min(Math.min(MOVE, MOVE_AND_TURN), Math.min(TURN, HEAD)), Math.min(Math.min(MOTION, SYNC), Math.min(ANIMATE, ENTITY_EVENT))),
        Math.min(Math.min(BLOCK_CRACKS, BLOCK), Math.min(HURT, SWING))) >= 0;

    private QuickBytes() {
    }

    static boolean isOn() {
        return KNOWN && SWITCH.on();
    }

    private static int number(final PacketType<?> type) {
        return NUMBERS.getOrDefault(type, -1);
    }

    // ---- each writes at a place and says where the next thing goes

    public static int varInt(final byte[] out, int at, int value) {
        while ((value & ~0x7F) != 0) {
            out[at++] = (byte) (value | 0x80);
            value >>>= 7;
        }
        out[at++] = (byte) value;
        return at;
    }

    public static int aByte(final byte[] out, final int at, final int value) {
        out[at] = (byte) value;
        return at + 1;
    }

    public static int aBoolean(final byte[] out, final int at, final boolean value) {
        out[at] = (byte) (value ? 1 : 0);
        return at + 1;
    }

    public static int aShort(final byte[] out, final int at, final int value) {
        SHORT.set(out, at, (short) value);
        return at + 2;
    }

    public static int anInt(final byte[] out, final int at, final int value) {
        INT.set(out, at, value);
        return at + 4;
    }

    public static int aLong(final byte[] out, final int at, final long value) {
        LONG.set(out, at, value);
        return at + 8;
    }

    public static int aFloat(final byte[] out, final int at, final float value) {
        return anInt(out, at, Float.floatToRawIntBits(value));
    }

    public static int aDouble(final byte[] out, final int at, final double value) {
        return aLong(out, at, Double.doubleToRawLongBits(value));
    }

    public static int position(final byte[] out, final int at, final BlockPos pos) {
        return aLong(out, at, pos.asLong());
    }

    /** As {@code VecDelta.write}, for at most one step. */
    public static int delta(final byte[] out, int at, final VecDelta delta) {
        if (delta instanceof VecDelta.Linear(short xa, short ya, short za)) {
            return aShort(out, aShort(out, aShort(out, at, xa), ya), za);
        }
        final VecDelta.Stepped way = (VecDelta.Stepped) delta;
        final List<VecDelta.Stepped.DeltaStep> steps = way.steps();
        at = aBoolean(out, at, way.startImmediately());
        if (!steps.isEmpty()) {
            final VecDelta.Stepped.DeltaStep step = steps.getFirst();
            at = varInt(out, at, step.ticks());
            at = aShort(out, aShort(out, aShort(out, at, step.xa()), step.ya()), step.za());
        }
        return at;
    }

    /** As {@code PositionPath.STREAM_CODEC}, for at most one step. */
    public static int path(final byte[] out, int at, final PositionPath path) {
        at = varInt(out, at, path.type().getId());
        if (!(path instanceof final PositionPath.Stepped stepped)) {
            return position(out, at, path.endPosition());
        }
        at = varInt(out, at, 1);
        final PositionStep step = stepped.steps().getFirst();
        return aBoolean(out, varInt(out, position(out, at, step.position()), step.tickOffset()), stepped.startImmediately());
    }

    private static int position(final byte[] out, final int at, final Vec3 position) {
        return aDouble(out, aDouble(out, aDouble(out, at, position.x), position.y), position.z);
    }
}
