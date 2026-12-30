package weft.skript.effect;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.concurrent.atomic.AtomicInteger;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledIfSystemProperty;

/** What is remembered of the texts of a Skript that works with components, and what is asked for each time. */
@DisabledIfSystemProperty(named = "weft.verify", matches = "true") // then everything is asked for each time
class ParsedTest {

    private final AtomicInteger asked = new AtomicInteger();

    private Component read(final String text, final int state, final Component result) {
        return Parsed.component(text, state, () -> {
            this.asked.incrementAndGet();
            return result;
        });
    }

    @Test
    void onceForEachStateOfTheReader() {
        final Component red = Component.text("hello", NamedTextColor.RED);
        assertSame(red, this.read("<red>hello", 2, red));
        assertSame(red, this.read(new String("<red>hello"), 2, Component.text("another")));
        assertEquals(1, this.asked.get());
        final Component plain = Component.text("hello");
        assertSame(plain, this.read("<red>hello", 3, plain));
        assertEquals(2, this.asked.get());
    }

    /** Skript writes a warning each time when a text can not be read, and shows it as it is. */
    @Test
    void whatCouldNotBeReadIsAskedForAgain() {
        final String text = "\u00a7cold and <red>";
        this.read(text, 0, Component.text(text));
        this.read(text, 0, Component.text(text));
        assertEquals(2, this.asked.get());
        this.read("only words", 0, Component.text("only words"));
        this.read("only words", 0, Component.text("only words"));
        assertEquals(3, this.asked.get());
    }

    @Test
    void longTextsAreNotKept() {
        final String text = "a".repeat(600);
        this.read(text, 0, Component.text(text));
        this.read(text, 0, Component.text(text));
        assertEquals(2, this.asked.get());
    }

    @Test
    void errorsGoThroughAndNothingIsKept() {
        for (int i = 0; i < 2; ++i) {
            assertThrows(IllegalStateException.class, () -> Parsed.stripped("<broken", 0, () -> {
                this.asked.incrementAndGet();
                throw new IllegalStateException();
            }));
        }
        assertEquals(2, this.asked.get());
        assertEquals("a", Parsed.stripped("<b>a", 0, () -> "a"));
        assertEquals("a", Parsed.stripped("<b>a", 0, () -> "b"));
        assertEquals("b", Parsed.stripped("<b>a", 1, () -> "b"));
    }

    @Test
    void writtenOnceForEachObjectAndWay() {
        final Component text = Component.text("a", NamedTextColor.RED);
        final Component equal = Component.text("a", NamedTextColor.RED);
        assertNotSame(text, equal);
        assertEquals("tags", Parsed.written(text, 0, true, () -> "tags"));
        assertEquals("tags", Parsed.written(text, 0, true, () -> "no"));
        assertEquals("signs", Parsed.written(text, 0, false, () -> "signs"));
        assertEquals("changed", Parsed.written(text, 1, true, () -> "changed"));
        assertEquals("new", Parsed.written(equal, 1, true, () -> "new"));
        // in another language it may be another text
        final Component translated = Component.translatable("block.minecraft.stone");
        assertEquals("one", Parsed.written(translated, 0, true, () -> "one"));
        assertEquals("two", Parsed.written(translated, 0, true, () -> "two"));
    }
}
