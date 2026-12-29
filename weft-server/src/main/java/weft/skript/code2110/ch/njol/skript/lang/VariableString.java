package weft.skript.code2110.ch.njol.skript.lang;

import java.util.List;
import org.bukkit.event.Event;
import weft.skript.code.ch.njol.skript.util.chat.MessageComponent;

public class VariableString {

    public native String toUnformattedString(Event event);

    public native List<MessageComponent> getMessageComponents(Event event);
}
