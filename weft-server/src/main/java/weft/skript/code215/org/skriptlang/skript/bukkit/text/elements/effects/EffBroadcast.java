package weft.skript.code215.org.skriptlang.skript.bukkit.text.elements.effects;

import com.google.common.collect.ImmutableSet;
import java.util.Set;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.command.CommandSender;
import org.bukkit.event.Event;
import org.bukkit.event.server.BroadcastMessageEvent;
import weft.compat.ClassTemplate.Replace;
import weft.skript.SkriptPatches;
import weft.skript.code.ch.njol.skript.lang.Expression;
import weft.skript.effect.Audiences;

public class EffBroadcast {

    private Expression<? extends Component> messages;
    private Expression<World> worlds;

    private native void weft$execute(Event event);

    @Replace
    protected void execute(final Event event) {
        if (!SkriptPatches.SEND.on()) {
            this.weft$execute(event);
            return;
        }
        if (this.worlds == null) {
            for (final Object text : this.messages.getArray(event)) {
                Audiences.broadcast((Component) text);
            }
            return;
        }
        final ImmutableSet.Builder<CommandSender> builder = ImmutableSet.builder();
        for (final Object world : this.worlds.getArray(event)) {
            builder.addAll(((World) world).getPlayers());
        }
        final Set<CommandSender> recipients = builder.build();
        final Object[] receivers = recipients.toArray();
        final boolean isAsync = !Bukkit.isPrimaryThread();
        for (final Object text : this.messages.getArray(event)) {
            if (new BroadcastMessageEvent(isAsync, (Component) text, recipients).callEvent()) {
                Audiences.send(receivers, (Component) text, Audiences.Place.CHAT);
            }
        }
    }
}
