package weft.text;

import io.papermc.paper.adventure.AdventureComponent;
import io.papermc.paper.adventure.PaperAdventure;
import it.unimi.dsi.fastutil.objects.ReferenceOpenHashSet;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TranslationArgument;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.Style;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.contents.PlainTextContents;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.util.StringUtil;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.component.ItemLore;
import weft.Switch;
import weft.Verify;

/**
 * Text of the server as text for plugins: the message of a death, of somebody who joins, the name of something. Paper lets one codec take it apart into maps
 * and another one put it together again. Here it is translated directly, if it consists of the usual things.
 */
public final class ServerText {

    public static final Switch SWITCH = Switch.of("servertext", true);

    private static final int MAX_DEPTH = 16;
    private static final int MAX_COUNT = 99; // the codec refuses more
    /** What the usual items of players have. None of it can be changed. */
    private static final Set<DataComponentType<?>> COMPONENTS = new ReferenceOpenHashSet<>(List.of(
        DataComponents.CUSTOM_NAME, DataComponents.LORE, DataComponents.ENCHANTMENTS, DataComponents.DAMAGE, DataComponents.MAX_DAMAGE, DataComponents.UNBREAKABLE,
        DataComponents.CUSTOM_MODEL_DATA, DataComponents.REPAIR_COST, DataComponents.ATTRIBUTE_MODIFIERS, DataComponents.DYED_COLOR, DataComponents.TOOLTIP_DISPLAY
    ));

    private ServerText() {
    }

    /** What Paper's serializer returns, or null if that has to be asked. */
    @Nullable
    public static Component toAdventure(final net.minecraft.network.chat.Component text) {
        return SWITCH.on() ? translate(text, 0) : null;
    }

    /** Verify mode. */
    public static void verify(final Component paper, final Component text) {
        Verify.check("servertext", SameText.same(paper, text), () -> paper + " but " + text);
    }

    @Nullable
    private static Component translate(final net.minecraft.network.chat.Component text, final int depth) {
        if (depth > MAX_DEPTH) {
            return null;
        }
        if (text instanceof final AdventureComponent wrapper) {
            return WrappedText.isPlain(wrapper.adventure$component()) ? wrapper.adventure$component() : null;
        }
        if (text.getClass() != MutableComponent.class) {
            return null;
        }
        Component result;
        if (text.getContents() instanceof final PlainTextContents plain) {
            result = Component.text(plain.text());
        } else if (text.getContents() instanceof final TranslatableContents contents) {
            result = translate(contents, depth);
            if (result == null) {
                return null;
            }
        } else {
            return null;
        }
        if (!text.getStyle().isEmpty()) {
            final Style style = translate(text.getStyle(), depth);
            if (style == null) {
                return null;
            }
            result = result.style(style);
        }
        final List<net.minecraft.network.chat.Component> siblings = text.getSiblings();
        if (siblings.isEmpty()) {
            return result;
        }
        final List<Component> children = new ArrayList<>(siblings.size());
        for (int i = 0, size = siblings.size(); i < size; ++i) {
            final Component child = translate(siblings.get(i), depth + 1);
            if (child == null) {
                return null;
            }
            children.add(child);
        }
        return result.children(children);
    }

    private static Component translate(final TranslatableContents contents, final int depth) {
        final Object[] args = contents.getArgs();
        final List<TranslationArgument> arguments = args.length == 0 ? Collections.emptyList() : new ArrayList<>(args.length);
        for (final Object arg : args) {
            if (arg instanceof final String string) {
                arguments.add(TranslationArgument.component(Component.text(string)));
            } else if (arg instanceof final Integer number) {
                arguments.add(TranslationArgument.numeric(number));
            } else {
                final Component component = arg instanceof final net.minecraft.network.chat.Component text ? translate(text, depth + 1) : null;
                if (component == null) {
                    return null;
                }
                arguments.add(TranslationArgument.component(component));
            }
        }
        return Component.translatable(contents.getKey(), arguments).fallback(contents.getFallback());
    }

    private static Style translate(final net.minecraft.network.chat.Style style, final int depth) {
        if (style.getShadowColor() != null) {
            return null;
        }
        final Style.Builder result = Style.style();
        final net.minecraft.network.chat.TextColor colour = style.getColor();
        if (colour != null) {
            final TextColor translated = translate(colour);
            if (translated == null) {
                return null;
            }
            result.color(translated);
        }
        decorate(result, TextDecoration.BOLD, style.bold);
        decorate(result, TextDecoration.ITALIC, style.italic);
        decorate(result, TextDecoration.UNDERLINED, style.underlined);
        decorate(result, TextDecoration.STRIKETHROUGH, style.strikethrough);
        decorate(result, TextDecoration.OBFUSCATED, style.obfuscated);
        final net.minecraft.network.chat.ClickEvent click = style.getClickEvent();
        if (click != null) {
            final ClickEvent translated = isGood(click) ? translate(click) : null;
            if (translated == null) {
                return null;
            }
            result.clickEvent(translated);
        }
        if (style.getHoverEvent() != null) {
            final HoverEvent<?> hover = translate(style.getHoverEvent(), depth);
            if (hover == null) {
                return null;
            }
            result.hoverEvent(hover);
        }
        if (style.getInsertion() != null) {
            result.insertion(style.getInsertion());
        }
        if (style.font != null) {
            if (!(style.font instanceof final FontDescription.Resource font)) {
                return null;
            }
            result.font(PaperAdventure.asAdventure(font.id()));
        }
        return result.build();
    }

    /** Whether the codecs take it, and it is one of the usual ones. Dialogs and what plugins have thought of have texts and tags of their own. */
    static boolean isGood(final net.minecraft.network.chat.ClickEvent click) {
        return switch (click) {
            case final net.minecraft.network.chat.ClickEvent.OpenUrl url -> "https".equals(url.uri().getScheme()) || "http".equals(url.uri().getScheme());
            case final net.minecraft.network.chat.ClickEvent.RunCommand command -> isChat(command.command());
            case final net.minecraft.network.chat.ClickEvent.SuggestCommand command -> isChat(command.command());
            case final net.minecraft.network.chat.ClickEvent.CopyToClipboard ignored -> true;
            case final net.minecraft.network.chat.ClickEvent.ChangePage page -> page.page() > 0;
            default -> false;
        };
    }

    private static boolean isChat(final String text) {
        for (int i = 0, length = text.length(); i < length; ++i) {
            if (!StringUtil.isAllowedChatCharacter(text.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    @Nullable
    private static ClickEvent translate(final net.minecraft.network.chat.ClickEvent click) {
        return switch (click) {
            case final net.minecraft.network.chat.ClickEvent.OpenUrl url -> ClickEvent.openUrl(url.uri().toString());
            case final net.minecraft.network.chat.ClickEvent.RunCommand command -> ClickEvent.runCommand(command.command());
            case final net.minecraft.network.chat.ClickEvent.SuggestCommand command -> ClickEvent.suggestCommand(command.command());
            case final net.minecraft.network.chat.ClickEvent.CopyToClipboard copy -> ClickEvent.copyToClipboard(copy.value());
            case final net.minecraft.network.chat.ClickEvent.ChangePage page -> ClickEvent.changePage(page.page());
            default -> null;
        };
    }

    private static void decorate(final Style.Builder style, final TextDecoration decoration, @Nullable final Boolean state) {
        if (state != null) {
            style.decoration(decoration, state.booleanValue());
        }
    }

    @Nullable
    private static TextColor translate(final net.minecraft.network.chat.TextColor colour) {
        if (colour.name != null) {
            return NamedTextColor.NAMES.value(colour.name);
        }
        return colour.getValue() >>> 24 == 0 ? TextColor.color(colour.getValue()) : null;
    }

    private static HoverEvent<?> translate(final net.minecraft.network.chat.HoverEvent hover, final int depth) {
        if (hover instanceof final net.minecraft.network.chat.HoverEvent.ShowText text) {
            final Component shown = translate(text.value(), depth + 1);
            return shown == null ? null : HoverEvent.showText(shown);
        }
        if (hover instanceof final net.minecraft.network.chat.HoverEvent.ShowEntity shown) {
            final net.minecraft.network.chat.HoverEvent.EntityTooltipInfo entity = shown.entity();
            final Component name = entity.name.isEmpty() ? null : translate(entity.name.get(), depth + 1);
            return name == null && entity.name.isPresent() ? null
                : HoverEvent.showEntity(HoverEvent.ShowEntity.showEntity(PaperAdventure.asAdventure(BuiltInRegistries.ENTITY_TYPE.getKey(entity.type)), entity.uuid, name));
        }
        if (!(hover instanceof final net.minecraft.network.chat.HoverEvent.ShowItem item)) {
            return null;
        }
        final ItemStackTemplate stack = item.item();
        final DataComponentPatch components = stack.components();
        return stack.count() < 1 || stack.count() > MAX_COUNT || !isUsual(components) ? null
            : HoverEvent.showItem(HoverEvent.ShowItem.showItem(PaperAdventure.asAdventure(BuiltInRegistries.ITEM.getKey(stack.item().value())), stack.count(), PaperAdventure.asAdventure(components)));
    }

    /** Whether everything that the item has can be handed on as it is. The codec makes a copy, which only matters for what can be changed. */
    private static boolean isUsual(final DataComponentPatch components) {
        for (final Map.Entry<DataComponentType<?>, Optional<?>> component : components.entrySet()) {
            if (!COMPONENTS.contains(component.getKey())) {
                return false;
            }
            final Object value = component.getValue().orElse(null);
            if (value instanceof AdventureComponent || value instanceof final ItemLore lore && !isOfServer(lore.lines())) {
                return false;
            }
        }
        return true;
    }

    private static boolean isOfServer(final List<net.minecraft.network.chat.Component> texts) {
        for (int i = 0, size = texts.size(); i < size; ++i) {
            if (texts.get(i) instanceof AdventureComponent) {
                return false;
            }
        }
        return true;
    }
}
