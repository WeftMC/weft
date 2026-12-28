package weft.text;

import io.papermc.paper.adventure.WrapperAwareSerializer;
import java.lang.reflect.Method;
import java.net.URI;
import java.util.Optional;
import java.util.SplittableRandom;
import java.util.UUID;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.Test;
import weft.net.RandomItems;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Text of the server for plugins, against the codecs of Paper: whatever can be clicked, shown or written in another font. */
class ServerTextTest {

    static ClickEvent click(final SplittableRandom random) {
        return switch (random.nextInt(8)) {
            case 0 -> new ClickEvent.OpenUrl(URI.create(random.nextBoolean() ? "https://example.com/a?b=c%20d#e" : "http://example.com"));
            case 1 -> new ClickEvent.OpenUrl(URI.create("ftp://example.com"));
            case 2 -> new ClickEvent.RunCommand(random.nextInt(8) == 0 ? "/not\nallowed" : "/say 검");
            case 3 -> new ClickEvent.SuggestCommand(random.nextInt(8) == 0 ? "§c" : "/msg ");
            case 4 -> new ClickEvent.CopyToClipboard(RandomItems.word(random));
            case 5 -> new ClickEvent.ChangePage(random.nextInt(4));
            case 6 -> new ClickEvent.Custom(Identifier.withDefaultNamespace("of_a_plugin"), random.nextBoolean() ? Optional.empty() : Optional.of(StringTag.valueOf("x")));
            default -> new ClickEvent.OpenFile("/a/file");
        };
    }

    private static HoverEvent hover(final SplittableRandom random) {
        return switch (random.nextInt(4)) {
            case 0 -> new HoverEvent.ShowText(text(random, 1));
            case 1 -> new HoverEvent.ShowEntity(new HoverEvent.EntityTooltipInfo(random.nextBoolean() ? EntityTypes.PIG : EntityTypes.PLAYER, new UUID(random.nextLong(), random.nextLong()),
                random.nextBoolean() ? Optional.empty() : Optional.of(text(random, 1))));
            case 2 -> new HoverEvent.ShowItem(new ItemStackTemplate(Items.DIAMOND_SWORD, 1 + random.nextInt(99)));
            default -> {
                final ItemStack item = RandomItems.item(random, random.nextInt(1000), 1);
                yield new HoverEvent.ShowItem(item.isEmpty() ? new ItemStackTemplate(Items.STICK) : ItemStackTemplate.fromNonEmptyStack(item));
            }
        };
    }

    static MutableComponent text(final SplittableRandom random, final int depth) {
        final MutableComponent out = switch (random.nextInt(8)) {
            case 0 -> Component.empty();
            case 1 -> Component.translatable("death.attack.player", RandomItems.word(random), random.nextInt(), depth == 0 ? "" : text(random, depth - 1));
            case 2 -> Component.translatableWithFallback("no.such.key", random.nextBoolean() ? null : RandomItems.word(random));
            default -> Component.literal(RandomItems.word(random));
        };
        if (random.nextBoolean()) {
            Style style = RandomItems.style(random);
            style = random.nextInt(4) == 0 ? style.withClickEvent(click(random)) : style;
            style = depth > 0 && random.nextInt(4) == 0 ? style.withHoverEvent(hover(random)) : style;
            style = random.nextInt(8) == 0 ? style.withFont(new FontDescription.Resource(Identifier.withDefaultNamespace("uniform"))) : style;
            style = random.nextInt(8) == 0 ? style.withInsertion(RandomItems.word(random)) : style;
            style = random.nextInt(20) == 0 ? style.withShadowColor(random.nextInt()) : style;
            style = random.nextInt(8) == 0 ? style.withUnderlined(random.nextBoolean()).withStrikethrough(random.nextBoolean()) : style;
            out.setStyle(style);
        }
        for (int i = depth == 0 ? 0 : random.nextInt(4); i > 0; --i) {
            out.append(text(random, depth - 1));
        }
        return out;
    }

    @Test
    void asPapersCodecs() throws Exception {
        assumeTrue(ServerText.SWITCH.on());
        final var registries = RandomItems.registries();
        final WrapperAwareSerializer paper = new WrapperAwareSerializer(() -> registries.createSerializationContext(com.mojang.serialization.JavaOps.INSTANCE));
        final Method slow = WrapperAwareSerializer.class.getDeclaredMethod("weft$deserialize", Component.class);
        slow.setAccessible(true);
        final SplittableRandom random = new SplittableRandom(5L);
        int direct = 0;
        for (int i = 0; i < 40_000; ++i) {
            final Component text = text(random, i % 3);
            final net.kyori.adventure.text.Component mine = ServerText.toAdventure(text);
            if (mine == null) {
                continue;
            }
            ++direct;
            final net.kyori.adventure.text.Component theirs = (net.kyori.adventure.text.Component) slow.invoke(paper, text);
            assertTrue(SameText.same(theirs, mine), () -> theirs + "\nbut\n" + mine);
        }
        final int count = direct;
        assertTrue(count > 20_000, () -> "only " + count);
    }

    /** What the codecs refuse, or what is made of texts and tags of its own. */
    @Test
    void theRestIsLeftToTheCodecs() throws Exception {
        RandomItems.registries();
        for (final ClickEvent click : new ClickEvent[] {new ClickEvent.Custom(Identifier.withDefaultNamespace("a"), Optional.empty()), new ClickEvent.OpenFile("a"), new ClickEvent.OpenUrl(URI.create("ftp://a")),
            new ClickEvent.ChangePage(0), new ClickEvent.RunCommand("a\nb")}) {
            assertNull(ServerText.toAdventure(Component.literal("a").withStyle(style -> style.withClickEvent(click))), click::toString);
        }
        assertNull(ServerText.toAdventure(Component.literal("a").withStyle(style -> style.withFont(new FontDescription.AtlasSprite(Identifier.withDefaultNamespace("blocks"), Identifier.withDefaultNamespace("block/stone"))))));
        assertNull(ServerText.toAdventure(Component.keybind("key.jump")));
    }

    /** A text that was written and read again, which is what a block says of its name: the shortcut gives the same object or an equal one. */
    @Test
    void readAgain() throws Exception {
        final var registries = RandomItems.registries();
        final RegistryOps<net.minecraft.nbt.Tag> ops = registries.createSerializationContext(NbtOps.INSTANCE);
        final SplittableRandom random = new SplittableRandom(6L);
        int known = 0;
        for (int i = 0; i < 20_000; ++i) {
            final Component text = text(random, i % 3);
            final var tag = net.minecraft.network.chat.ComponentSerialization.CODEC.encodeStart(ops, text);
            final Component copy;
            try {
                copy = ParsedText.of(text, registries);
            } catch (final RuntimeException ex) {
                assertTrue(tag.isError(), () -> text + ": " + ex);
                continue;
            }
            if (copy == null) {
                continue;
            }
            ++known;
            final Component expected = net.minecraft.network.chat.ComponentSerialization.CODEC.parse(ops, tag.getOrThrow()).getOrThrow();
            assertTrue(SameText.sameParsed(copy, expected), () -> expected + "\nbut\n" + copy);
        }
        final int count = known;
        assertTrue(count > 5_000, () -> "only " + count);
    }
}
