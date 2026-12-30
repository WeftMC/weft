package weft.skript.code2172.org.skriptlang.skript.bukkit.text;

import java.util.Set;
import java.util.function.BiFunction;
import net.kyori.adventure.text.minimessage.Context;
import net.kyori.adventure.text.minimessage.tag.Tag;
import net.kyori.adventure.text.minimessage.tag.resolver.ArgumentQueue;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import weft.compat.ClassTemplate.Replace;

/** Tags can also come with their names. */
public final class TextComponentParser {

    private static TextComponentParser INSTANCE;

    /** Those of the common one, only named here. */
    private static volatile int weft$changes;
    private static volatile boolean weft$foreign;

    private native TagResolver weft$registerResolver(Set<String> names, BiFunction<ArgumentQueue, Context, Tag> handler, String parent);

    /** The method without a parent calls this one. */
    @Replace
    public TagResolver registerResolver(final Set<String> names, final BiFunction<ArgumentQueue, Context, Tag> handler, final String parent) {
        weft$foreign |= INSTANCE != null;
        final TagResolver resolver = this.weft$registerResolver(names, handler, parent);
        ++weft$changes;
        return resolver;
    }
}
