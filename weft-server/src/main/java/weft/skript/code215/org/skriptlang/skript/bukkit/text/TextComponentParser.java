package weft.skript.code215.org.skriptlang.skript.bukkit.text;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.Tag;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import weft.compat.ClassTemplate.Add;
import weft.compat.ClassTemplate.Replace;
import weft.skript.SkriptPatches;
import weft.skript.effect.Parsed;

/** Reads the same text once. What it makes of one only depends on what it was told since the start, as long as all tags are Skript's own. */
public final class TextComponentParser {

    private static TextComponentParser INSTANCE;

    /** Counts up when a text could be read in another way than before. */
    @Add
    private static volatile int weft$changes;
    /** A plugin has brought tags of its own. Nobody knows what they do. */
    @Add
    private static volatile boolean weft$foreign;

    private native void weft$setSafeTags(String... tags);
    private native void weft$registerPlaceholder(String name, Tag result, String parent, boolean reset);
    private native void weft$unregisterPlaceholder(String name);
    private native void weft$registerResolver(TagResolver resolver, String parent);
    private native void weft$unregisterResolver(TagResolver resolver);
    private native void weft$linkParseMode(LinkParseMode mode);
    private native void weft$colorsCauseReset(boolean reset);
    private native Component weft$parse(Object message, boolean safe);
    private native String weft$stripFormatting(String text, boolean onlySafe);
    private native String weft$toString(Component text);
    private native String weft$toLegacyString(Component text);

    @Replace
    public void setSafeTags(final String... tags) {
        this.weft$setSafeTags(tags);
        ++weft$changes;
    }

    /** Skript's own come while the only object of this class is made. */
    @Replace
    private void registerPlaceholder(final String name, final Tag result, final String parent, final boolean reset) {
        weft$foreign |= INSTANCE != null;
        this.weft$registerPlaceholder(name, result, parent, reset);
        ++weft$changes;
    }

    @Replace
    public void unregisterPlaceholder(final String name) {
        this.weft$unregisterPlaceholder(name);
        ++weft$changes;
    }

    @Replace
    public void registerResolver(final TagResolver resolver, final String parent) {
        weft$foreign |= INSTANCE != null;
        this.weft$registerResolver(resolver, parent);
        ++weft$changes;
    }

    @Replace
    public void unregisterResolver(final TagResolver resolver) {
        this.weft$unregisterResolver(resolver);
        ++weft$changes;
    }

    @Replace
    public void linkParseMode(final LinkParseMode mode) {
        this.weft$linkParseMode(mode);
        ++weft$changes;
    }

    @Replace
    public void colorsCauseReset(final boolean reset) {
        this.weft$colorsCauseReset(reset);
        ++weft$changes;
    }

    /** Changes when Skript would read a text in another way than before. */
    @Add
    public static int weft$state() {
        return weft$changes;
    }

    /** Whether nobody but Skript has a say in what becomes of a text. */
    @Add
    private static boolean weft$isOwn() {
        return !weft$foreign && SkriptPatches.TEXT.on();
    }

    @Replace
    private Component parse(final Object message, final boolean safe) {
        if (!(message instanceof final String text) || text.isEmpty() || !weft$isOwn()) {
            return this.weft$parse(message, safe);
        }
        return Parsed.component(text, weft$changes << 1 | (safe ? 1 : 0), () -> this.weft$parse(text, safe));
    }

    @Replace
    private String stripFormatting(final String text, final boolean onlySafe) {
        return weft$isOwn() ? Parsed.stripped(text, weft$changes << 1 | (onlySafe ? 1 : 0), () -> this.weft$stripFormatting(text, onlySafe)) : this.weft$stripFormatting(text, onlySafe);
    }

    @Replace
    public String toString(final Component text) {
        return text != null && weft$isOwn() ? Parsed.written(text, weft$changes, true, () -> this.weft$toString(text)) : this.weft$toString(text);
    }

    @Replace
    public String toLegacyString(final Component text) {
        return text != null && SkriptPatches.TEXT.on() ? Parsed.written(text, 0, false, () -> this.weft$toLegacyString(text)) : this.weft$toLegacyString(text);
    }

    public enum LinkParseMode {
    }
}
