package weft.skript.code2110.ch.njol.skript.effects;

import java.util.ArrayList;
import java.util.List;
import net.md_5.bungee.api.chat.BaseComponent;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.command.CommandSender;
import org.bukkit.event.Event;
import weft.compat.ClassTemplate.Replace;
import weft.skript.SkriptPatches;
import weft.skript.code.ch.njol.skript.expressions.ExprColoured;
import weft.skript.code.ch.njol.skript.registrations.Classes;
import weft.skript.code.ch.njol.skript.util.Utils;
import weft.skript.code.ch.njol.skript.util.chat.BungeeConverter;
import weft.skript.code.ch.njol.skript.util.chat.ChatMessages;
import weft.skript.code2110.ch.njol.skript.lang.VariableString;
import weft.skript.code213.ch.njol.skript.lang.Expression;

public class EffBroadcast {

    private Expression<World> worlds;

    private native Expression<?>[] getMessages();

    private static native boolean dispatchEvent(String message, List<CommandSender> receivers);

    private native void weft$execute(Event event);

    @Replace
    public void execute(final Event event) {
        if (!SkriptPatches.SEND.on()) {
            this.weft$execute(event);
            return;
        }
        final List<CommandSender> receivers = new ArrayList<>();
        if (this.worlds == null) {
            receivers.addAll(Bukkit.getOnlinePlayers());
            receivers.add(Bukkit.getConsoleSender());
        } else {
            for (final World world : this.worlds.getArray(event)) {
                receivers.addAll(world.getPlayers());
            }
        }
        for (final Expression<?> message : this.getMessages()) {
            if ((Object) message instanceof VariableString) {
                // asks its expressions a second time for what is sent
                if (dispatchEvent(((VariableString) (Object) message).toUnformattedString(event), receivers)) {
                    weft$send(receivers, BungeeConverter.convert(((VariableString) (Object) message).getMessageComponents(event)));
                }
            } else if ((Object) message instanceof final ExprColoured coloured && coloured.isUnsafeFormat()) {
                for (final Object value : message.getArray(event)) {
                    if (dispatchEvent(Utils.replaceChatStyles((String) value), receivers)) {
                        weft$send(receivers, BungeeConverter.convert(ChatMessages.parse((String) value)));
                    }
                }
            } else {
                for (final Object value : message.getArray(event)) {
                    final String text = value instanceof final String string ? string : Classes.toString(value);
                    if (dispatchEvent(Utils.replaceChatStyles(text), receivers)) {
                        receivers.forEach(receiver -> receiver.sendMessage(text));
                    }
                }
            }
        }
    }

    private static native void weft$send(List<CommandSender> receivers, BaseComponent[] text);
}
