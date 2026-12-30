package weft.skript.code215.org.skriptlang.skript.bukkit.types;

import net.kyori.adventure.text.Component;
import org.bukkit.inventory.ItemStack;
import weft.compat.ClassTemplate.Replace;
import weft.skript.SkriptPatches;
import weft.skript.code.ch.njol.skript.util.slot.Slot;
import weft.text.ItemText;

public class SlotClassInfo {

    static class SlotNameHandler {

        private native Component weft$convert(Slot slot);

        @Replace
        public Component convert(final Slot slot) {
            if (!SkriptPatches.ITEMS_READ.on()) {
                return this.weft$convert(slot);
            }
            final ItemStack stack = slot.getItem();
            return stack == null ? null : ItemText.title(stack);
        }
    }
}
