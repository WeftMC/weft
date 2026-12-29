package weft.skript.code215.org.skriptlang.skript.bukkit.types;

import net.kyori.adventure.text.Component;
import org.bukkit.inventory.ItemStack;
import weft.compat.ClassTemplate.Replace;
import weft.skript.SkriptPatches;
import weft.skript.code.ch.njol.skript.aliases.ItemType;
import weft.text.ItemText;

public class ItemTypeClassInfo {

    static class ItemTypeNameHandler {

        private native Component weft$convert(ItemType item);

        @Replace
        public Component convert(final ItemType item) {
            final ItemStack stack = SkriptPatches.ITEMS_READ.on() ? item.weft$stack() : null;
            return stack == null ? this.weft$convert(item) : ItemText.title(stack);
        }
    }
}
