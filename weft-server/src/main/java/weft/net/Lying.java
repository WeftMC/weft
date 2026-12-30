package weft.net;

import java.util.List;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import weft.Switch;
import weft.Verify;

/**
 * The speed of an item that lies on the ground, as far as clients hear of it.
 *
 * <p>In every turn gravity pulls the item, and in every fourth one the ground takes that away again: its speed goes 0, -0.04, -0.08, -0.12, 0 for as long as it lies there. The jump back
 * to 0 counts as an impulse, so the tracker compares the speed with the last sent one every four ticks and once more every twenty. For three of four items that second look is in another turn
 * than the first one, and Paper sends the pull and then the 0 again, twice in a second to everybody who sees the item, for as long as it lies there.</p>
 *
 * <p>A client needs none of that. It pulls the item itself and moves it in the same way, in every fourth tick of its own count, which begins when it hears of the item. The ground holds the item
 * whatever the pull was. But when it has just landed a client lets it jump up again, and then each packet counts. So everything goes out as from Paper until the item has lain there from one
 * regular position to the next one, 60 ticks, and has been sent the 0 after that. From there on every client has the item on the ground and at rest, and the speed is not sent again as long as
 * only the pull changes it. With each of the next regular positions the 0 is sent once if Paper has sent something since the last one: a client that got something wrong (it had no ground there
 * yet, or had broken the block and got it back) has both right again.</p>
 *
 * <p>When its ground goes away, or something puts it elsewhere without a push, clients are told with the next of the two looks, up to 20 ticks later, as from Paper, and until then they let it fall
 * by themselves. An earlier look would be nearer to the server, but whoever has dug the block away himself has let the item fall already when the server's item begins to: he would see it jump back up.
 * Only in the up to three ticks behind a regular position that went out with the 0 in place of the pull it is looked at in the same tick: Paper's clients have the pull then and fall ahead of the others.
 * From there on everything goes out as from Paper.</p>
 *
 * <p>For the fourth item, whose looks are in the same turn, Paper itself sends nothing while it lies, nor for one that is too far from all players to be active.</p>
 */
public final class Lying {

    public static final Switch SWITCH = Switch.of("tracker.lying", true);

    /** {@code ItemEntity.getDefaultGravity}. */
    static final double PULL = 0.04;
    private static final double ONCE = 0.0 - PULL;
    private static final double TWICE = ONCE - PULL;
    private static final double THRICE = TWICE - PULL;

    /** What is left of sliding, in blocks and in blocks a tick. The friction takes the speed away in ever smaller steps, for minutes. Paper tells clients of a speed from 0.0003 on, and of a place from 0.0027 on. */
    private static final double SLOW = 1.0E-4;

    /** The item moves, or has moved since the last regular position: clients get what Paper sends. */
    static final int UNTOLD = 0;
    /** It has lain there since a regular position. They still get what Paper sends. */
    static final int LANDED = 1;
    /** It has lain there from one to the next. They get what Paper sends until the speed is 0. */
    static final int LAST = 2;
    /** All clients have it on the ground and at rest, and nothing else has been sent, also by Paper. */
    static final int TOLD = 3;
    /** The same, but Paper would have sent something since then. */
    static final int HELD = 4;

    /** What Paper would have sent last. */
    private Vec3 paper;
    private int state = UNTOLD;
    /** The last regular position went out with the 0 in place of the pull that Paper sends with it, and the ground has not taken the pull away since. */
    private boolean owes;

    public Lying(final Vec3 lastSent) {
        this.paper = lastSent;
    }

    /** Whether the item has been stopped by the ground where it was at the last packet, and gravity is all that has changed its speed since then. */
    public static boolean isStopped(final ItemEntity item, final Vec3 position, final Vec3 sentPosition, final Vec3 movement) {
        return isStopped(position.x - sentPosition.x, position.y - sentPosition.y, position.z - sentPosition.z, movement)
            && item.onGround() && !item.isNoGravity() && !item.isInWater() && !item.isInLava();
    }

    static boolean isStopped(final double x, final double y, final double z, final Vec3 movement) {
        return y == 0.0 && Math.abs(x) < SLOW && Math.abs(z) < SLOW && isPull(movement.y) && Math.abs(movement.x) < SLOW && Math.abs(movement.z) < SLOW;
    }

    /** The tracker has to look at an item at rest now, and not only when its next turn comes. Only while {@link #isWatched}. */
    public boolean hasLeft(final boolean onGround, final Vec3 position, final Vec3 sentPosition) {
        return this.isWatched()
            && (!onGround || position.y != sentPosition.y || Math.abs(position.x - sentPosition.x) >= SLOW || Math.abs(position.z - sentPosition.z) >= SLOW);
    }

    static boolean isPull(final double speed) {
        return speed == 0.0 || speed == ONCE || speed == TWICE || speed == THRICE;
    }

    /** The rule of {@code ServerEntity.sendChanges}. */
    static boolean differs(final Vec3 movement, final Vec3 sent) {
        final double distance = movement.distanceToSqr(sent);
        return distance > 1.0E-7 || distance > 0.0 && movement.lengthSqr() == 0.0;
    }

    /**
     * The tracker compares the speed.
     *
     * @param lies whether it lies as {@link #isStopped} says, where it was at the last packet
     * @param sent the last sent speed
     * @param full whether the position goes out in any case
     * @return what has to be sent now, or null for nothing
     */
    public @Nullable Vec3 next(final Vec3 movement, final boolean lies, final Vec3 sent, final boolean full) {
        final boolean paperSends = differs(movement, this.paper);
        if (paperSends) {
            this.paper = movement;
        }
        if (!lies || !SWITCH.on()) {
            final boolean sends = paperSends || this.state > TOLD || differs(movement, sent);
            this.state = UNTOLD;
            this.owes = false;
            if (!sends) {
                return null;
            }
            this.paper = movement;
            return movement;
        }
        switch (this.state) {
            case UNTOLD, LANDED -> {
                if (full) {
                    ++this.state;
                }
            }
            case LAST -> {
                if (movement.y == 0.0) {
                    this.state = TOLD;
                }
            }
            default -> {
                if (paperSends) {
                    this.state = HELD;
                }
                if (movement.y == 0.0) {
                    this.owes = false;
                }
                if (!full || this.state != HELD) {
                    return null;
                }
                this.state = TOLD;
                this.owes = movement.y != 0.0;
                return movement.y == 0.0 ? movement : new Vec3(movement.x, 0.0, movement.z);
            }
        }
        return paperSends ? movement : null;
    }

    /** Whether {@link #next} would return null and change nothing, if the position does not go out in any case. */
    public boolean isSent(final Vec3 movement, final boolean lies, final Vec3 sent) {
        if (differs(movement, this.paper)) {
            return false;
        }
        return lies && SWITCH.on() ? movement.y != 0.0 || this.state != LAST && !this.owes : this.state == UNTOLD && !differs(movement, sent);
    }

    /** The clients have been sent a speed past the comparison, as after {@code setVelocity} of a plugin. */
    public void toldAnother() {
        this.state = UNTOLD;
        this.owes = false;
    }

    /** Whether all who see the item have it on the ground and at rest. */
    public boolean isAtRest() {
        return this.state >= TOLD && SWITCH.on();
    }

    /** Whether {@link #hasLeft} has to be asked in every tick. */
    public boolean isWatched() {
        return this.owes && this.isAtRest();
    }

    // verify only

    /** Clients that get the packets of Paper, one for each turn, and beside each of them one that gets ours. Null while the item does not lie. */
    private ClientItem @Nullable [] clients;
    private @Nullable Vec3 paperSent;
    private boolean paperSends;
    private boolean rested;
    private int ticks;

    /** Before {@link #next}: what Paper would send now, by its own rule. */
    public void verify(final Vec3 movement) {
        if (this.paperSent == null) {
            this.paperSent = this.paper;
        }
        final double distance = movement.distanceToSqr(this.paperSent);
        this.paperSends = distance > 1.0E-7 || distance > 0.0 && movement.lengthSqr() == 0.0;
        if (this.paperSends) {
            this.paperSent = movement;
        }
    }

    /**
     * After it: the clients go on to this tick and get what is sent. As long as the item lies they have to have it at the same place, whatever turn it is for them, also while they let it jump
     * after it has landed; as soon as it does not lie, nothing of what Paper sends may be missing.
     *
     * @param speed what is sent, or null
     * @param full  whether the position is sent to everybody
     * @param tick  how often the tracker has looked at the item, with those times when it did not have to
     */
    public void verifySent(final @Nullable Vec3 speed, final Vec3 movement, final boolean lies, final boolean full, final int tick, final ItemEntity item) {
        if (!lies) {
            this.clients = null;
            Verify.check("tracker.lying.moves", !this.paperSends || movement.equals(speed), () -> item + " does not lie, Paper sends " + movement + ", here " + speed + " is sent, " + this);
            return;
        }
        final ClientItem[] clients;
        if (this.clients == null) {
            clients = this.clients = new ClientItem[8];
            for (int turn = 0; turn < 4; ++turn) { // what they have been sent before is the same; it has just landed
                clients[turn] = new ClientItem(new Vec3(movement.x, 0.3, movement.z), turn);
                clients[turn + 4] = new ClientItem(clients[turn].speed, turn);
            }
            this.rested = false;
        } else {
            clients = this.clients;
            for (int i = Math.min(tick - this.ticks, 200); i > 0; --i) {
                for (final ClientItem client : clients) {
                    client.tick();
                }
            }
        }
        this.ticks = tick;
        final boolean rested = this.rested;
        this.rested = this.isAtRest();
        for (int turn = 0; turn < 4; ++turn) {
            final ClientItem paper = clients[turn];
            final ClientItem ours = clients[turn + 4];
            final int number = turn;
            Verify.check("tracker.lying", paper.isWhere(ours) && (!rested || ours.height == 0.0), () -> item + " lies, a client of turn " + number + " has it at " + ours + ", with Paper at " + paper + ", " + this);
            if (this.paperSends) {
                paper.speed = movement;
            }
            if (speed != null) {
                ours.speed = speed;
            }
            if (full) {
                paper.place();
                ours.place();
            }
        }
    }

    @Override
    public String toString() {
        return List.of("untold", "landed", "last", "told", "held").get(this.state) + (this.owes ? ", owes the pull" : "") + ", Paper " + this.paper;
    }
}
