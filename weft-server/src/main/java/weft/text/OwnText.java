package weft.text;

import io.papermc.paper.adventure.AdventureComponent;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.contents.PlainTextContents;
import org.jspecify.annotations.Nullable;

/**
 * A copy of a text for one player. A plugin that sees his packets may change the style of the text or of a part of it, or put something behind a part,
 * and nobody else must see that.
 *
 * <p>What can not be changed belongs to both: strings, colours and styles without a text or an item in them. A list of parts can be changed in the copy if it can be changed in the
 * original.</p>
 */
public final class OwnText {

    private static final int MAX_DEPTH = 64;

    private OwnText() {
    }

    /** Null if something is in there that this does not know: a translation, a selector, something to hover over, a dialog. */
    public static @Nullable Component of(final Component text) {
        if (text.getClass() == AdventureComponent.class) {
            // the text itself can not be changed, and a plugin that asks for one of the server's makes that in the object around it
            return new AdventureComponent(((AdventureComponent) text).adventure$component());
        }
        final MutableComponent copy = copy(text, 0);
        if (copy != null) {
            WrittenText.follow((MutableComponent) text, copy);
        }
        return copy;
    }

    private static @Nullable MutableComponent copy(final Component text, final int depth) {
        if (text.getClass() != MutableComponent.class || depth > MAX_DEPTH || text.getStyle().getHoverEvent() != null
            || text.getStyle().getClickEvent() instanceof net.minecraft.network.chat.ClickEvent.ShowDialog || text.getStyle().getClickEvent() instanceof net.minecraft.network.chat.ClickEvent.Custom) {
            return null;
        }
        if (text.getContents() != PlainTextContents.EMPTY && text.getContents().getClass() != PlainTextContents.LiteralContents.class) {
            return null;
        }
        final List<Component> parts = text.getSiblings();
        final int count = parts.size();
        final boolean grows = parts.getClass() == ArrayList.class;
        if (count == 0) {
            return new MutableComponent(text.getContents(), grows ? new ArrayList<>() : List.of(), text.getStyle());
        }
        final Component[] copies = new Component[count];
        for (int i = 0; i < count; ++i) {
            final Component part = copy(parts.get(i), depth + 1);
            if (part == null) {
                return null;
            }
            copies[i] = part;
        }
        return new MutableComponent(text.getContents(), grows ? new ArrayList<>(List.of(copies)) : List.of(copies), text.getStyle());
    }
}
