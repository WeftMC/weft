package weft.skript.code215.org.skriptlang.skript.bukkit.text.elements.effects;

import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.Component;
import org.bukkit.event.Event;
import weft.compat.ClassTemplate.Replace;
import weft.skript.SkriptPatches;
import weft.skript.code.ch.njol.skript.lang.Expression;
import weft.skript.effect.Audiences;

public class EffActionBar {

    private Expression<? extends Component> message;
    private Expression<Audience> recipients;

    private native void weft$execute(Event event);

    @Replace
    protected void execute(final Event event) {
        if (!SkriptPatches.SEND.on()) {
            this.weft$execute(event);
            return;
        }
        final Component text = this.message.getSingle(event);
        if (text != null) {
            Audiences.send(this.recipients.getArray(event), text, Audiences.Place.BAR);
        }
    }
}
