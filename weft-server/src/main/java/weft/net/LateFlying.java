package weft.net;

import net.minecraft.network.Connection;
import weft.Switch;

/**
 * How long somebody who is in the air is not blamed for it because nothing is heard of him.
 *
 * <p>Paper throws a player out who has been in the air for 80 ticks, and looks at the last place he has told. With full network threads his packets wait for seconds, his landing among them, and he is thrown out for flying
 * although he stands on the ground. A tick does not count here if his network thread is late by more than a second and none of his moves has come since the last tick. As soon as one says that he has landed the counting
 * begins anew, whether he is in the air again by the end of the tick or not.</p>
 *
 * <p>It has an end, because a thread can be full for minutes and those who really fly are players of it too: at most {@link #MOST} ticks from one landing to the next, then they count as in Paper. Who says nothing at all is
 * thrown out by the ping after 30 seconds anyway.</p>
 *
 * <p>One for the player and one for what he rides, used by whoever has the turn of his connection.</p>
 */
public final class LateFlying {

    private static final Switch SWITCH = Switch.of("net.lateflying", true);

    /** 30 seconds. */
    static final int MOST = 600;

    private int ticks;

    /**
     * Once per tick, only for somebody in the air.
     *
     * @param heard whether one of his moves has come since the last tick
     * @return whether this tick does not count
     */
    public boolean skips(final Connection connection, final boolean heard) {
        return !heard && this.ticks < MOST && SWITCH.on() && this.skips(LoopLoad.isSilent(connection.channel));
    }

    private boolean skips(final boolean silent) {
        if (silent) {
            ++this.ticks;
        }
        return silent;
    }

    /** He is on the ground, or does not fly for another reason. Returns whether ticks were left out since the last time. */
    public boolean lands() {
        final boolean late = this.ticks != 0;
        this.ticks = 0;
        return late;
    }
}
