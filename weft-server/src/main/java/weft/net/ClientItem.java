package weft.net;

import net.minecraft.world.phys.Vec3;

/**
 * An item on flat ground as a client moves it: {@code ItemEntity.tick} and {@code Entity.move} of 1.21.4 for {@code level.isClientSide}. For the check of {@link Lying} and its test.
 *
 * <p>On a client {@code isControlledByLocalInstance} is false for an item, so the ground does not take the speed away there. What is left of it after the friction is turned round by the
 * item itself: it is thrown back with half of it.</p>
 */
final class ClientItem {

    /** Above the ground, and how far it has moved. */
    double height;
    double x;
    double z;
    Vec3 speed;
    boolean onGround = true;
    /** Without ground it falls for ever. */
    boolean floor = true;
    private int turn;

    /** @param turn the item moves in every tick in which this and the ticks since then can be divided by four */
    ClientItem(final Vec3 speed, final int turn) {
        this.speed = speed;
        this.turn = turn;
    }

    /** The packet with a position: it is on the ground there. */
    void place() {
        this.height = 0.0;
        this.x = 0.0;
        this.z = 0.0;
        this.onGround = true;
    }

    void tick() {
        ++this.turn;
        this.speed = this.speed.add(0.0, -Lying.PULL, 0.0);
        if (this.onGround && !(this.speed.horizontalDistanceSqr() > 1.0E-5F) && this.turn % 4 != 0) {
            return;
        }
        final double down = this.floor ? Math.max(this.speed.y, -this.height) : this.speed.y;
        final double way = this.speed.x * this.speed.x + down * down + this.speed.z * this.speed.z;
        if (way > 1.0E-7 || this.speed.lengthSqr() - way < 1.0E-7) {
            this.height += down;
            this.x += this.speed.x;
            this.z += this.speed.z;
        }
        this.onGround = this.speed.y != down && this.speed.y < 0.0;
        final double friction = this.onGround ? 0.6F * 0.98F : 0.98F;
        this.speed = this.speed.multiply(friction, 0.98, friction);
        if (this.onGround && this.speed.y < 0.0) {
            this.speed = this.speed.multiply(1.0, -0.5, 1.0);
        }
    }

    /** Whether a player sees both at the same place. */
    boolean isWhere(final ClientItem other) {
        return Math.abs(this.height - other.height) < 1.0E-9 && Math.abs(this.x - other.x) < 2.0E-3 && Math.abs(this.z - other.z) < 2.0E-3 && this.onGround == other.onGround;
    }

    @Override
    public String toString() {
        return this.x + " " + this.height + " " + this.z + " with " + this.speed + (this.onGround ? " on the ground" : " in the air");
    }
}
