package weft.skript.code215.org.skriptlang.skript.bukkit.item.elements;

import net.kyori.adventure.text.Component;
import org.bukkit.event.Event;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import weft.compat.ClassTemplate.Replace;
import weft.skript.SkriptPatches;
import weft.skript.code.ch.njol.skript.aliases.ItemType;
import weft.skript.code.ch.njol.skript.lang.Expression;
import weft.text.ItemText;

public class ExprLore {

    private Expression<Number> line;
    private Expression<ItemType> item;

    private native Component[] weft$get(Event event);

    @Replace
    protected Component[] get(final Event event) {
        if (!SkriptPatches.ITEMS_READ.on()) {
            return this.weft$get(event);
        }
        final ItemType item = this.item.getSingle(event);
        if (item == null) {
            return null;
        }
        final ItemStack stack = item.weft$stack();
        final Component[] lore;
        if (stack != null) {
            lore = ItemText.texts(stack);
        } else {
            final ItemMeta meta = item.getItemMeta();
            lore = meta.hasLore() ? meta.lore().toArray(new Component[0]) : new Component[0];
        }
        if (this.line == null || lore.length == 0) {
            return lore;
        }
        final Number number = this.line.getSingle(event);
        final int line = (number == null ? 0 : number.intValue()) - 1;
        return line >= 0 && line < lore.length ? new Component[]{lore[line]} : new Component[0];
    }
}
