package weft.text;

import io.papermc.paper.adventure.PaperAdventure;
import java.lang.ref.WeakReference;
import java.util.List;
import org.jspecify.annotations.Nullable;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.component.PatchedDataComponentMap;
import net.minecraft.core.component.Removed;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.component.ItemLore;
import org.bukkit.craftbukkit.inventory.CraftItemStack;
import org.bukkit.craftbukkit.util.CraftChatMessage;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import weft.Verify;
import weft.Weft;

/**
 * The name and the lines below it as {@link ItemMeta} gives them, without an {@link ItemMeta}: that is a copy of everything the item has.
 * The texts of an item cannot be changed, only replaced, and copies of an item share them, so what was once written with section signs is kept with the text.
 */
public final class ItemText {

    private static final int SIZE = 4096; // a power of two
    private static final int MAX_LINES = 256; // the meta takes no more
    private static final String[] NONE = {};

    private record Name(WeakReference<Component> text, String written) {
    }

    private record Lines(WeakReference<ItemLore> lore, String[] written) {
    }

    private record Title(WeakReference<Component> text, net.kyori.adventure.text.Component translated) {
    }

    private record Texts(WeakReference<ItemLore> lore, net.kyori.adventure.text.Component[] translated) {
    }

    // Two threads that write to one place do no harm, everybody gets a whole object.
    private static final Name[] NAMES = new Name[SIZE];
    private static final Lines[] LINES = new Lines[SIZE];
    private static final Title[] TITLES = new Title[SIZE];
    private static final Texts[] TEXTS = new Texts[SIZE];
    private static final net.kyori.adventure.text.Component[] NOTHING = {};

    private ItemText() {
    }

    /** What the item itself has, not its kind. */
    @Nullable
    @SuppressWarnings("unchecked")
    private static <T> T own(final net.minecraft.world.item.ItemStack stack, final DataComponentType<T> type) {
        if (stack.isEmpty() || !(stack.getComponents() instanceof final PatchedDataComponentMap components)) {
            return null;
        }
        final Object value = components.weft$patch().get(type);
        return value == null ? null : (T) Removed.removedToNull(value);
    }

    /** {@code getDisplayName} of the item's meta, null if it has none. */
    @Nullable
    public static String name(final ItemStack stack) {
        final Component text = own(CraftItemStack.unwrap(stack), DataComponents.CUSTOM_NAME);
        String name = null;
        if (text != null) {
            final int place = System.identityHashCode(text) & SIZE - 1;
            final Name kept = NAMES[place];
            if (kept != null && kept.text.refersTo(text)) {
                name = kept.written;
            } else {
                name = CraftChatMessage.fromComponent(text);
                NAMES[place] = new Name(new WeakReference<>(text), name);
            }
        }
        if (Weft.VERIFY) {
            final ItemMeta meta = stack.getItemMeta();
            final String expected = meta != null && meta.hasDisplayName() ? meta.getDisplayName() : null;
            final String found = name;
            Verify.check("skript.items.name", java.util.Objects.equals(expected, found), () -> expected + " but " + found);
        }
        return name;
    }

    /** {@code getLore} of the item's meta in an array of its own, an empty one if it has none. */
    public static String[] lore(final ItemStack stack) {
        final ItemLore lore = own(CraftItemStack.unwrap(stack), DataComponents.LORE);
        String[] lines = NONE;
        if (lore != null && !lore.lines().isEmpty()) {
            final int place = System.identityHashCode(lore) & SIZE - 1;
            final Lines kept = LINES[place];
            if (kept != null && kept.lore.refersTo(lore)) {
                lines = kept.written;
            } else {
                final List<Component> texts = lore.lines();
                lines = new String[Math.min(texts.size(), MAX_LINES)];
                for (int i = 0; i < lines.length; ++i) {
                    lines[i] = CraftChatMessage.fromComponent(texts.get(i));
                }
                LINES[place] = new Lines(new WeakReference<>(lore), lines);
            }
        }
        if (Weft.VERIFY) {
            final ItemMeta meta = stack.getItemMeta();
            final List<String> expected = meta != null && meta.hasLore() ? meta.getLore() : List.of();
            final List<String> found = List.of(lines);
            Verify.check("skript.items.lore", expected.equals(found), () -> expected + " but " + found);
        }
        return lines.length == 0 ? lines : lines.clone();
    }

    // --- the same as text of Adventure, for a Skript that works with that

    /** {@code displayName} of the item's meta, null if it has none. */
    public static net.kyori.adventure.text.@Nullable Component title(final ItemStack stack) {
        final Component text = own(CraftItemStack.unwrap(stack), DataComponents.CUSTOM_NAME);
        net.kyori.adventure.text.Component title = null;
        if (text != null) {
            final int place = System.identityHashCode(text) & SIZE - 1;
            final Title kept = TITLES[place];
            if (kept != null && kept.text.refersTo(text)) {
                title = kept.translated;
            } else {
                title = PaperAdventure.asAdventure(text);
                TITLES[place] = new Title(new WeakReference<>(text), title);
            }
        }
        if (Weft.VERIFY) {
            final ItemMeta meta = stack.getItemMeta();
            final net.kyori.adventure.text.Component expected = meta != null && meta.hasDisplayName() ? meta.displayName() : null;
            final net.kyori.adventure.text.Component found = title;
            Verify.check("skript.items.title", java.util.Objects.equals(expected, found), () -> expected + " but " + found);
        }
        return title;
    }

    /** {@code lore} of the item's meta in an array of its own, an empty one if it has none. */
    public static net.kyori.adventure.text.Component[] texts(final ItemStack stack) {
        final ItemLore lore = own(CraftItemStack.unwrap(stack), DataComponents.LORE);
        net.kyori.adventure.text.Component[] lines = NOTHING;
        if (lore != null && !lore.lines().isEmpty()) {
            final int place = System.identityHashCode(lore) & SIZE - 1;
            final Texts kept = TEXTS[place];
            if (kept != null && kept.lore.refersTo(lore)) {
                lines = kept.translated;
            } else {
                final List<Component> texts = lore.lines();
                lines = new net.kyori.adventure.text.Component[Math.min(texts.size(), MAX_LINES)];
                for (int i = 0; i < lines.length; ++i) {
                    lines[i] = PaperAdventure.asAdventure(texts.get(i));
                }
                TEXTS[place] = new Texts(new WeakReference<>(lore), lines);
            }
        }
        if (Weft.VERIFY) {
            final ItemMeta meta = stack.getItemMeta();
            final List<net.kyori.adventure.text.Component> expected = meta != null && meta.hasLore() ? meta.lore() : List.of();
            final List<net.kyori.adventure.text.Component> found = List.of(lines);
            Verify.check("skript.items.texts", expected.equals(found), () -> expected + " but " + found);
        }
        return lines.length == 0 ? lines : lines.clone();
    }
}
