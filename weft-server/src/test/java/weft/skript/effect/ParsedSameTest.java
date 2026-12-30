package weft.skript.effect;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.junit.jupiter.api.Test;

/** What the check of a remembered text takes for the same. */
class ParsedSameTest {

    /** With a reader of its own, like Skript. The one that Paper gives to everybody does not remember tags. */
    private static final MiniMessage READER = MiniMessage.builder().build();

    private static Component read(final String text) {
        return READER.deserialize(text);
    }

    @Test
    void sameTextReadTwice() {
        for (final String text : new String[] {"plain", "<red>hello <b>you", "<click:run_command:'/x'><hover:show_text:'<red>e'>hello", "<lang:block.minecraft.stone> <key:key.jump>", "<gradient:red:blue>hello", "<gradient:red:blue>hello</gradient> x",
            "<rainbow>hello</rainbow> x", "<transition:red:blue:0.3>hello</transition> x", "<hover:show_text:'<gradient:red:blue>hello</gradient> y'>x"}) {
            assertTrue(Parsed.same(read(text), read(text)), text);
        }
    }

    /** If this fails, {@link Parsed#same} can go back to equals. */
    @Test
    void twoGradientsAreNotEqual() {
        assertNotEquals(read("<gradient:red:blue>hello</gradient> x"), read("<gradient:red:blue>hello</gradient> x"));
    }

    @Test
    void othersAreNot() {
        assertFalse(Parsed.same(read("<red>hello"), read("<blue>hello")));
        final String gradient = "<gradient:red:blue>hello</gradient> x";
        for (final String other : new String[] {gradient.replace("blue", "green"), gradient.replace("hello", "hellp"), gradient.replace("gradient", "transition"), gradient.replace(" x", " y"),
            "<red>h<#df5575>e<#aa55aa>l<#7555df>l<blue>o</blue> x"}) {
            assertFalse(Parsed.same(read(gradient), read(other)), other);
            assertFalse(Parsed.same(read("<hover:show_text:'" + gradient + "'>x"), read("<hover:show_text:'" + other + "'>x")), other);
        }
    }
}
