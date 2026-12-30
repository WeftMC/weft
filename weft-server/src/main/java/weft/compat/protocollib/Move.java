package weft.compat.protocollib;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.util.List;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundEntityPositionSyncPacket;
import net.minecraft.network.protocol.game.ClientboundMoveEntityPacket;
import net.minecraft.network.protocol.game.ClientboundRotateHeadPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.VecDelta;
import net.minecraft.world.entity.PositionPath;
import net.minecraft.world.entity.PositionStep;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import weft.net.Tape;

/**
 * What the encoder writes of one of the six packets for entities that move, as it was at one moment. A living entity goes its way in one step, and others in
 * none. A way with more steps (a minecart, something that bounces) is as long as it likes and rare: then it is a packet of its own, written as an object.
 */
public final class Move implements Seen {

    private static final VarHandle ENTITY = field(ClientboundMoveEntityPacket.class, "entityId", int.class);
    private static final VarHandle Y_ROT = field(ClientboundMoveEntityPacket.class, "yRot", byte.class);
    private static final VarHandle X_ROT = field(ClientboundMoveEntityPacket.class, "xRot", byte.class);
    private static final VarHandle HEAD_ENTITY = field(ClientboundRotateHeadPacket.class, "entityId", int.class);
    private static final VarHandle HEAD_ROT = field(ClientboundRotateHeadPacket.class, "yHeadRot", byte.class);

    /** In the order of the constants in {@link Tape}. */
    static final Class<?>[] CLASSES = {
        ClientboundMoveEntityPacket.Pos.class, ClientboundMoveEntityPacket.Rot.class, ClientboundMoveEntityPacket.PosRot.class,
        ClientboundRotateHeadPacket.class, ClientboundSetEntityMotionPacket.class, ClientboundEntityPositionSyncPacket.class
    };

    public final int kind;
    public int id;
    public int x;
    public int y;
    public int z;
    public int step; // the only one of the way, see Tape.step, 0 if it has none
    public byte yRot; // or of the head
    public byte xRot;
    public boolean onGround;
    public Vec3 delta; // only for Tape.MOTION
    public Vec3 position; // the rest: only for Tape.SYNC
    public float yRotExact;
    public float xRotExact;
    public float yHeadRotExact;
    /** The whole packet if its way has not one step but several, or something else that {@link #step} cannot say. Else null. The Tape never sees such a Move. */
    @Nullable
    private Packet<?> steps;

    private static VarHandle field(final Class<?> owner, final String name, final Class<?> type) {
        try {
            return MethodHandles.privateLookupIn(owner, MethodHandles.lookup()).findVarHandle(owner, name, type);
        } catch (final ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    Move(final int kind) {
        this.kind = kind;
    }

    /** @return -1 if it is not one of these packets */
    static int kind(final Packet<?> packet) {
        final Class<?> type = packet.getClass();
        for (int i = 0; i < CLASSES.length; ++i) {
            if (type == CLASSES[i]) {
                return i;
            }
        }
        return -1;
    }

    // Weft start - quiet
    /** The number of the entity in one of these packets. */
    static int entityId(final int kind, final Packet<?> packet) {
        return switch (kind) {
            case Tape.HEAD_ROT -> (int) HEAD_ENTITY.get((ClientboundRotateHeadPacket) packet);
            case Tape.MOTION -> ((ClientboundSetEntityMotionPacket) packet).id();
            case Tape.SYNC -> ((ClientboundEntityPositionSyncPacket) packet).id();
            default -> (int) ENTITY.get((ClientboundMoveEntityPacket) packet);
        };
    }
    // Weft end - quiet

    @Override
    public void read(final Packet<?> packet) {
        this.steps = null;
        switch (this.kind) {
            case Tape.POS, Tape.ROT, Tape.POS_ROT -> {
                final ClientboundMoveEntityPacket move = (ClientboundMoveEntityPacket) packet;
                this.id = (int) ENTITY.get(move);
                this.step = 0;
                switch (move.getPositionDelta()) {
                    case final VecDelta.Linear way -> {
                        this.x = way.xa();
                        this.y = way.ya();
                        this.z = way.za();
                    }
                    case final VecDelta.Stepped way when way.steps().size() == 1 && Tape.isStep(way.steps().getFirst().ticks()) -> {
                        final VecDelta.Stepped.DeltaStep step = way.steps().getFirst();
                        this.step = Tape.step(step.ticks(), way.startImmediately());
                        this.x = step.xa();
                        this.y = step.ya();
                        this.z = step.za();
                    }
                    case final VecDelta.Stepped way -> {
                        final VecDelta copy = new VecDelta.Stepped(List.copyOf(way.steps()), way.startImmediately());
                        this.steps = this.kind == Tape.POS ? new ClientboundMoveEntityPacket.Pos(this.id, copy, move.isOnGround())
                            : new ClientboundMoveEntityPacket.PosRot(this.id, copy, (byte) Y_ROT.get(move), (byte) X_ROT.get(move), move.isOnGround());
                    }
                }
                this.yRot = (byte) Y_ROT.get(move);
                this.xRot = (byte) X_ROT.get(move);
                this.onGround = move.isOnGround();
            }
            case Tape.HEAD_ROT -> {
                final ClientboundRotateHeadPacket head = (ClientboundRotateHeadPacket) packet;
                this.id = (int) HEAD_ENTITY.get(head);
                this.yRot = (byte) HEAD_ROT.get(head);
            }
            case Tape.MOTION -> {
                final ClientboundSetEntityMotionPacket motion = (ClientboundSetEntityMotionPacket) packet;
                this.id = motion.id();
                this.delta = copy(motion.movement());
            }
            default -> {
                final ClientboundEntityPositionSyncPacket sync = (ClientboundEntityPositionSyncPacket) packet;
                this.id = sync.id();
                this.step = 0;
                switch (sync.position()) {
                    case final PositionPath.Linear way -> this.position = copy(way.endPosition());
                    case final PositionPath.Stepped way when way.steps().size() == 1 && Tape.isStep(way.steps().getFirst().tickOffset()) -> {
                        this.step = Tape.step(way.steps().getFirst().tickOffset(), way.startImmediately());
                        this.position = copy(way.steps().getFirst().position());
                    }
                    case final PositionPath.Stepped way -> this.steps = new ClientboundEntityPositionSyncPacket(this.id,
                        PositionPath.stepped(way.steps().stream().map(step -> new PositionStep(copy(step.position()), step.tickOffset())).toList(), way.startImmediately()), sync.yRot(), sync.xRot(), sync.yHeadRot(), sync.onGround());
                }
                this.yRotExact = sync.yRot();
                this.xRotExact = sync.xRot();
                this.yHeadRotExact = sync.yHeadRot();
                this.onGround = sync.onGround();
            }
        }
    }

    private static Vec3 copy(final Vec3 vector) {
        return new Vec3(vector.x, vector.y, vector.z);
    }

    @Override
    public void write(final Tape tape, final weft.net.Roster roster, final weft.net.Audience audience) {
        if (this.steps != null) {
            tape.writeSeen(roster, audience, this.steps, false);
        } else {
            tape.writeSeen(roster, audience, this);
        }
    }

    /** Whether the encoder would write the same. */
    @Override
    public boolean sameAs(final Packet<?> packet) {
        switch (this.kind) {
            case Tape.HEAD_ROT -> {
                final ClientboundRotateHeadPacket head = (ClientboundRotateHeadPacket) packet;
                return this.yRot == (byte) HEAD_ROT.get(head) && this.id == (int) HEAD_ENTITY.get(head);
            }
            case Tape.POS, Tape.ROT, Tape.POS_ROT -> {
                final ClientboundMoveEntityPacket move = (ClientboundMoveEntityPacket) packet;
                final boolean sameWay = switch (move.getPositionDelta()) {
                    case final VecDelta.Linear way -> this.steps == null && this.step == 0 && this.x == way.xa() && this.y == way.ya() && this.z == way.za();
                    case final VecDelta.Stepped way when way.steps().size() == 1 && Tape.isStep(way.steps().getFirst().ticks()) -> {
                        final VecDelta.Stepped.DeltaStep step = way.steps().getFirst();
                        yield this.steps == null && this.step == Tape.step(step.ticks(), way.startImmediately()) && this.x == step.xa() && this.y == step.ya() && this.z == step.za();
                    }
                    case final VecDelta.Stepped way -> this.steps instanceof final ClientboundMoveEntityPacket before && way.equals(before.getPositionDelta());
                };
                return sameWay && this.id == (int) ENTITY.get(move)
                    && this.yRot == (byte) Y_ROT.get(move) && this.xRot == (byte) X_ROT.get(move) && this.onGround == move.isOnGround();
            }
            case Tape.MOTION -> {
                final ClientboundSetEntityMotionPacket motion = (ClientboundSetEntityMotionPacket) packet;
                return this.id == motion.id() && same(this.delta, motion.movement());
            }
            default -> {
                final ClientboundEntityPositionSyncPacket sync = (ClientboundEntityPositionSyncPacket) packet;
                final boolean sameWay = switch (sync.position()) {
                    case final PositionPath.Linear way -> this.steps == null && this.step == 0 && same(this.position, way.endPosition());
                    case final PositionPath.Stepped way when way.steps().size() == 1 && Tape.isStep(way.steps().getFirst().tickOffset()) ->
                        this.steps == null && this.step == Tape.step(way.steps().getFirst().tickOffset(), way.startImmediately()) && same(this.position, way.steps().getFirst().position());
                    case final PositionPath.Stepped way -> this.steps instanceof final ClientboundEntityPositionSyncPacket before && way.equals(before.position());
                };
                return sameWay && this.id == sync.id() && same(this.yRotExact, sync.yRot()) && same(this.xRotExact, sync.xRot()) && same(this.yHeadRotExact, sync.yHeadRot()) && this.onGround == sync.onGround();
            }
        }
    }

    private static boolean same(final Vec3 a, final Vec3 b) {
        return Double.doubleToRawLongBits(a.x) == Double.doubleToRawLongBits(b.x) && Double.doubleToRawLongBits(a.y) == Double.doubleToRawLongBits(b.y)
            && Double.doubleToRawLongBits(a.z) == Double.doubleToRawLongBits(b.z);
    }

    private static boolean same(final float a, final float b) {
        return Float.floatToRawIntBits(a) == Float.floatToRawIntBits(b);
    }
}
