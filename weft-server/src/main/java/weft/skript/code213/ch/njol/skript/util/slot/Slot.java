package weft.skript.code213.ch.njol.skript.util.slot;

import org.bukkit.inventory.ItemStack;
import weft.compat.ClassTemplate.Replace;
import weft.skript.SkriptPatches;
import weft.text.ItemText;

public abstract class Slot {

    public abstract ItemStack getItem();

    private native String weft$name();

    @Replace
    public String name() {
        if (!SkriptPatches.ITEMS_READ.on()) {
            return this.weft$name();
        }
        final ItemStack stack = this.getItem();
        return stack == null ? null : ItemText.name(stack);
    }
}
