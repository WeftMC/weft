package weft.net;

import net.minecraft.network.protocol.game.ClientboundEntityPositionSyncPacket;
import net.minecraft.network.protocol.game.VecDeltaCodec;
import net.minecraft.world.phys.Vec3;

/** Verify only: the place of an entity as a client has it who was sent all packets that went to everybody. It adds the differences up as a client does. */
public final class ClientCopy {

    private final VecDeltaCodec codec = new VecDeltaCodec();
    private float yRot;
    private float xRot;
    private boolean onGround;

    public ClientCopy(final ClientboundEntityPositionSyncPacket packet) {
        this.codec.setBase(packet.values().position());
        this.yRot = packet.values().yRot();
        this.xRot = packet.values().xRot();
        this.onGround = packet.onGround();
    }

    /** One of the packets of {@link Tape#move}. */
    public void move(final int kind, final int x, final int y, final int z, final byte yRot, final byte xRot, final boolean onGround) {
        if (kind == Tape.HEAD_ROT || kind == Tape.MOTION) {
            return;
        }
        if (kind != Tape.ROT) {
            this.codec.setBase(this.codec.decode(x, y, z));
        }
        if (kind != Tape.POS) {
            this.yRot = net.minecraft.util.Mth.unpackDegrees(yRot);
            this.xRot = net.minecraft.util.Mth.unpackDegrees(xRot);
        }
        this.onGround = onGround;
    }

    public boolean has(final Vec3 position, final float yRot, final float xRot, final boolean onGround) {
        return this.codec.getBase().equals(position) && this.yRot == yRot && this.xRot == xRot && this.onGround == onGround;
    }

    @Override
    public String toString() {
        return this.codec.getBase() + " " + this.yRot + " " + this.xRot + " " + this.onGround;
    }
}
