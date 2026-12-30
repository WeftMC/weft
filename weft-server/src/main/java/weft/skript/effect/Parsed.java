package weft.skript.effect;

import java.lang.ref.WeakReference;
import java.util.function.Supplier;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer;
import weft.Verify;
import weft.Weft;
import weft.net.TextBytes;

/**
 * The texts that scripts have used last, as components of Adventure, and the components as texts. Since 2.15 Skript lets MiniMessage read a text each time it is shown or compared, and write it
 * again to compare it. A component can not be changed, so everybody may have the same one.
 */
public final class Parsed {

    private static final int SIZE = 1024; // a power of two
    private static final int MAX_LENGTH = 512;

    /** @param state how Skript reads texts: what it was told since the start, and which tags it takes */
    private record Entry(String text, int state, Object result) {
    }

    /** The text is not kept alive. */
    private record Written(WeakReference<Component> text, int state, String result) {
    }

    // Two threads that write to one place do no harm, everybody gets a whole object.
    private static final Entry[] COMPONENTS = new Entry[SIZE];
    private static final Entry[] STRIPPED = new Entry[SIZE];
    private static final Written[] TAGS = new Written[SIZE];
    private static final Written[] SIGNS = new Written[SIZE];

    private Parsed() {
    }

    /** @param reader Skript's way */
    public static Component component(final String text, final int state, final Supplier<Component> reader) {
        final Component known = (Component) get(COMPONENTS, text, state);
        if (known == null) {
            final Component made = reader.get();
            if (!isAsWritten(made, text)) {
                put(COMPONENTS, text, state, made);
            }
            return made;
        }
        if (Weft.VERIFY) {
            final Component expected = reader.get();
            Verify.check("skript.text.component", same(known, expected), () -> text + " is " + expected + " but " + known);
        }
        return known;
    }

    /**
     * For the check. The Adventure of 1.21.11 never finds two gradients equal: {@code equals} also compares the object that remembers how the tag was written, and each reading makes its own. So
     * those have to look the same to players and give the same tags.
     */
    static boolean same(final Component one, final Component other) {
        return one.equals(other) || GsonComponentSerializer.gson().serialize(one).equals(GsonComponentSerializer.gson().serialize(other))
            && MiniMessage.miniMessage().serialize(one).equals(MiniMessage.miniMessage().serialize(other));
    }

    /** What Skript makes of a text that MiniMessage refuses. It says so each time, so it has to be asked each time. */
    private static boolean isAsWritten(final Component made, final String text) {
        return (text.indexOf('\u00a7') >= 0 || text.indexOf('<') >= 0) && made instanceof final TextComponent plain && plain.content().equals(text);
    }

    /** The text without what is not shown of it. */
    public static String stripped(final String text, final int state, final Supplier<String> reader) {
        final String known = (String) get(STRIPPED, text, state);
        if (known == null) {
            final String made = reader.get();
            put(STRIPPED, text, state, made);
            return made;
        }
        if (Weft.VERIFY) {
            final String expected = reader.get();
            Verify.check("skript.text.strip", known.equals(expected), () -> text + " is " + expected + " but " + known);
        }
        return known;
    }

    private static Object get(final Entry[] all, final String text, final int state) {
        if (text.length() > MAX_LENGTH) {
            return null;
        }
        final Entry known = all[place(text, state)];
        return known != null && known.state == state && known.text.equals(text) ? known.result : null;
    }

    private static void put(final Entry[] all, final String text, final int state, final Object result) {
        if (text.length() <= MAX_LENGTH) {
            all[place(text, state)] = new Entry(text, state, result);
        }
    }

    private static int place(final String text, final int state) {
        final int hash = text.hashCode() * 31 + state;
        return (hash ^ hash >>> 10 ^ hash >>> 20) & SIZE - 1;
    }

    /**
     * A component as a text.
     *
     * @param tags whether with tags, else with section signs
     */
    public static String written(final Component text, final int state, final boolean tags, final Supplier<String> writer) {
        final Written[] all = tags ? TAGS : SIGNS;
        final int place = System.identityHashCode(text) & SIZE - 1;
        final Written known = all[place];
        if (known == null || known.state != state || !known.text.refersTo(text)) {
            final String made = writer.get();
            if (TextBytes.isFixed(text)) {
                all[place] = new Written(new WeakReference<>(text), state, made);
            }
            return made;
        }
        if (Weft.VERIFY) {
            final String expected = writer.get();
            Verify.check("skript.text.written", known.result.equals(expected), () -> text + " is " + expected + " but " + known.result);
        }
        return known.result;
    }
}
