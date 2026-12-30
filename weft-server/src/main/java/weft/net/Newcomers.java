package weft.net;

import java.util.ArrayList;
import java.util.Set;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerPlayerConnection;
import org.jspecify.annotations.Nullable;
import weft.Switch;

/**
 * Who has begun to see an entity since the tracker has looked at it the last time.
 *
 * <p>A position that is sent as a difference is added to the last one that the client has. Somebody who has just come has the place of the entity from the packet that shows it, all others
 * have the last sent one. So that they do not drift apart Paper sends the whole position to everybody whenever somebody comes ("Fix entity tracker desync when new players are added to the tracker").
 * If the entity is exactly where the last packet has said, turned the same way and still on the ground (or not), and has been for so long that no client moves it any more, then those who have
 * seen it before have all of that already, and only the newcomers get the packet. What the tracker remembers is set as if it had gone to all of them, but not when all have been
 * sent the whole position the last time: they get it every 400 looks, as with Paper.</p>
 */
public final class Newcomers {

    public static final Switch SWITCH = Switch.of("tracker.newcomers", true);

    private final ArrayList<ServerPlayer> players = new ArrayList<>(2);

    public void add(final ServerPlayer player) {
        this.remove(player); // a player who is made anew has the same connection
        this.players.add(player);
    }

    /** He does not see it any more. */
    public void remove(final ServerPlayer player) {
        this.players.removeIf(other -> other.connection == player.connection);
    }

    /** Those of them who still see the entity, or null if there is nobody else who does. */
    public @Nullable ArrayList<ServerPlayer> among(final Set<ServerPlayerConnection> viewers) {
        this.players.removeIf(player -> !viewers.contains(player.connection));
        return this.players.size() < viewers.size() ? this.players : null;
    }

    @Override
    public String toString() {
        return this.players.toString();
    }
}
