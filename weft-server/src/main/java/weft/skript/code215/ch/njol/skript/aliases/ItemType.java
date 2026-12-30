package weft.skript.code215.ch.njol.skript.aliases;

import net.kyori.adventure.text.Component;
import org.bukkit.inventory.ItemStack;
import weft.compat.ClassTemplate.Add;
import weft.compat.ClassTemplate.Replace;
import weft.skript.SkriptPatches;
import weft.text.ItemText;

public class ItemType {

    private native Component weft$nameComponent();

    /** That of the common one, only named here. */
    private native ItemStack weft$stack();

    @Replace
    public Component nameComponent() {
        final ItemStack stack = SkriptPatches.ITEMS_READ.on() ? this.weft$stack() : null;
        return stack == null ? this.weft$nameComponent() : ItemText.title(stack);
    }
}
