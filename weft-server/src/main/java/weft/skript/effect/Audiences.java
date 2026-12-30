package weft.skript.effect;

import ca.spottedleaf.moonrise.common.util.TickThread;
import io.papermc.paper.adventure.PaperAdventure;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.title.Title;
import net.kyori.adventure.title.TitlePart;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundSetActionBarTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import org.bukkit.Bukkit;
import org.bukkit.Server;
import org.bukkit.command.BlockCommandSender;
import org.bukkit.command.CommandSender;
import org.bukkit.craftbukkit.entity.CraftPlayer;
import org.bukkit.entity.Player;
import org.bukkit.event.server.BroadcastMessageEvent;
import org.bukkit.permissions.Permissible;
import weft.net.Repeated;
import weft.net.TextBytes;

/**
 * What a script sends since Skript 2.15: a component of Adventure, to several audiences or to one after the other. Paper makes a packet of it for each player; here it is one for all of them, and
 * for the next ones who get the same text. Everybody gets the same packets in the same order.
 */
public final class Audiences {

    /** Where a text is shown. */
    public enum Place {
        CHAT, BAR, SUBTITLE, TITLE;

        private Packet<?> packet(final Component text) {
            return switch (this) {
                case CHAT -> new ClientboundSystemChatPacket(text, false);
                case BAR -> new ClientboundSetActionBarTextPacket(PaperAdventure.asVanillaNullToEmpty(text));
                case SUBTITLE -> new ClientboundSetSubtitleTextPacket(PaperAdventure.asVanilla(text));
                case TITLE -> new ClientboundSetTitleTextPacket(PaperAdventure.asVanilla(text));
            };
        }

        private void send(final Audience to, final Component text) {
            switch (this) {
                case CHAT -> to.sendMessage(text);
                case BAR -> to.sendActionBar(text);
                case SUBTITLE -> to.sendTitlePart(TitlePart.SUBTITLE, text);
                case TITLE -> to.sendTitlePart(TitlePart.TITLE, text);
            }
        }
    }

    /** The packets for a text that was sent before. Two threads that both make one do no harm. */
    private record Known(Component text, Repeated[] packets) {
    }

    private static final Known[] KNOWN = new Known[256]; // a power of two

    private Audiences() {
    }

    /** {@code Audience.audience(receivers)} and what it does with the text: everybody gets it, one after the other. */
    public static void send(final Object[] receivers, final Component text, final Place place) {
        if (!TextBytes.isFixed(text)) {
            // in another language, or made by a plugin
            for (final Object receiver : receivers) {
                place.send((Audience) receiver, text);
            }
            return;
        }
        final List<Player> players = new ArrayList<>(receivers.length);
        for (final Object receiver : receivers) {
            if (isConnected(receiver)) {
                players.add((Player) receiver);
            } else { // whatever a plugin does there comes after the ones before
                packet(players, text, place);
                players.clear();
                place.send((Audience) receiver, text);
            }
        }
        packet(players, text, place);
    }

    /** What {@code CraftPlayer} does with a text is to send a packet. */
    private static boolean isConnected(final Object receiver) {
        return Broadcasts.isPlayer(receiver) && ((CraftPlayer) receiver).getHandle().connection != null;
    }

    private static void packet(final List<Player> players, final Component text, final Place place) {
        if (players.isEmpty()) {
            return;
        }
        final int at = System.identityHashCode(text) & KNOWN.length - 1;
        Known known = KNOWN[at];
        if (known == null || known.text != text) {
            KNOWN[at] = known = new Known(text, new Repeated[Place.values().length]);
        }
        Repeated packet = known.packets[place.ordinal()];
        if (packet == null) {
            known.packets[place.ordinal()] = packet = new Repeated(place.packet(text));
        }
        Broadcasts.send(players, packet, () -> place.packet(text));
    }

    /** {@code sendTitlePart} with the times. */
    public static void times(final Object[] receivers, final Title.Times times) {
        final Supplier<Packet<?>> packet = () -> new ClientboundSetTitlesAnimationPacket(ticks(times.fadeIn()), ticks(times.stay()), ticks(times.fadeOut()));
        final List<Player> players = new ArrayList<>(receivers.length);
        for (final Object receiver : receivers) {
            if (isConnected(receiver)) {
                players.add((Player) receiver);
            } else {
                times(players, packet);
                players.clear();
                ((Audience) receiver).sendTitlePart(TitlePart.TIMES, times);
            }
        }
        times(players, packet);
    }

    private static void times(final List<Player> players, final Supplier<Packet<?>> packet) {
        if (!players.isEmpty()) {
            Broadcasts.send(players, new Repeated(packet.get()), packet);
        }
    }

    private static int ticks(final Duration duration) {
        return (int) (duration.toMillis() / 50L);
    }

    /** {@code Bukkit.broadcast(text)}. */
    public static void broadcast(final Component text) {
        final Set<CommandSender> recipients = new HashSet<>();
        for (final Permissible permissible : Bukkit.getPluginManager().getPermissionSubscriptions(Server.BROADCAST_CHANNEL_USERS)) {
            if (permissible instanceof final CommandSender sender && !(permissible instanceof BlockCommandSender) && permissible.hasPermission(Server.BROADCAST_CHANNEL_USERS)) {
                recipients.add(sender);
            }
        }
        final BroadcastMessageEvent event = new BroadcastMessageEvent(!TickThread.isTickThread(), text, recipients);
        Bukkit.getPluginManager().callEvent(event);
        if (!event.isCancelled()) {
            send(recipients.toArray(), event.message(), Place.CHAT);
        }
    }
}
