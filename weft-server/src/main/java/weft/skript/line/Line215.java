package weft.skript.line;

import java.util.List;
import java.util.Map;
import java.util.Set;
import weft.skript.compile.Known;

/**
 * 2.15.3 and 2.15.4, and what all of 2.15 and 2.16 have in common. Texts that are shown are components of Adventure now: a text of a script stays as it is written, and MiniMessage reads it
 * when it is sent, compared or put on an item. The effects that send something, the lore of items and the names of items have classes of their own for that, some classes only moved.
 * The values of an event come from a registry, and a function gets copies of what it is given. The replacements are in {@code weft.skript.code215}, those of the calls of functions, which changed
 * twice, in {@code weft.skript.code2151} and {@code weft.skript.code2153}.
 *
 * <p>Each older one below extends the next newer one and adds what is different in it.</p>
 */
class Line215 extends Line {

    static final String OWN = "weft/skript/code215/";
    private static final String PROPERTIES = "org.skriptlang.skript.common.properties.";
    private static final String LORE = "org.skriptlang.skript.bukkit.item.elements.ExprLore";
    /** Classes that do what they did, in another place: the name here to the one in 2.14.3. */
    private static final Map<String, String> MOVED = Map.of(
        PROPERTIES + "elements.conditions.PropCondContains", PROPERTIES + "conditions.PropCondContains",
        PROPERTIES + "elements.expressions.PropExprName", PROPERTIES + "expressions.PropExprName",
        PROPERTIES + "elements.expressions.PropExprWXYZ", PROPERTIES + "expressions.PropExprWXYZ",
        LORE, "ch.njol.skript.expressions.ExprLore");

    static final Set<String> KNOWN = with(without(Known.CLASSES, PROPERTIES + "expressions.PropExprName", PROPERTIES + "expressions.PropExprWXYZ"),
        PROPERTIES + "elements.expressions.PropExprName", PROPERTIES + "elements.expressions.PropExprWXYZ");
    /** Besides those that moved, what gives the value of an event and what the reading of texts is made of. */
    static final Set<String> BEHIND = with(without(Known.BEHIND, PROPERTIES + "conditions.PropCondContains", "ch.njol.skript.expressions.ExprLore"),
        PROPERTIES + "elements.conditions.PropCondContains", LORE,
        "org.skriptlang.skript.bukkit.lang.eventvalue.EventValueRegistryImpl", "org.skriptlang.skript.bukkit.lang.eventvalue.EventValueRegistry$Resolution",
        "org.skriptlang.skript.bukkit.lang.eventvalue.EventValueImpl", "org.skriptlang.skript.bukkit.lang.eventvalue.ConvertedEventValue",
        "org.skriptlang.skript.bukkit.text.TextComponentParser", "org.skriptlang.skript.bukkit.text.TextComponentParser$1", "org.skriptlang.skript.bukkit.text.TextComponentParser$2",
        "org.skriptlang.skript.bukkit.text.TextComponentParser$LinkParseMode", "org.skriptlang.skript.bukkit.text.TextComponentUtils");

    Line215() {
        this("2.15", "2.15.3", "2.15.4");
    }

    Line215(final String name, final String... releases) {
        super(name, releases);
    }

    @Override
    public List<String> folders() {
        return List.of("weft/skript/code2153/", OWN, COMMON);
    }

    /** They are not there any more, others in {@link #OWN} do their work. A text for a display in the world needs none: it is a component already. */
    @Override
    public Set<String> leavesOut() {
        return Set.of("ch/njol/skript/effects/EffActionBar", "ch/njol/skript/effects/EffBroadcast", "ch/njol/skript/effects/EffMessage", "ch/njol/skript/effects/EffSendTitle",
            "ch/njol/skript/expressions/ExprLore", "org/skriptlang/skript/bukkit/base/types/SlotClassInfo$SlotNameHandler", "org/skriptlang/skript/bukkit/misc/expressions/ExprTextOf",
            "org/skriptlang/skript/common/properties/conditions/PropCondContains");
    }

    @Override
    public Map<String, String> renamed(final String release, final String name) {
        return name.equals("ch/njol/skript/variables/Variables") ? Map.of("lambda$static$5", "lambda$static$0") : Map.of();
    }

    @Override
    public Set<String> known() {
        return KNOWN;
    }

    @Override
    public Set<String> behind() {
        return BEHIND;
    }

    @Override
    public String sameAs(final String name) {
        return MOVED.getOrDefault(name, name);
    }

    @Override
    public Map<String, String> others() {
        return Map.of("ExprLore.lineNumber", "line");
    }

    @Override
    public boolean keepsEmptyEnd() {
        return true;
    }

    @Override
    public boolean clonesArguments() {
        return true;
    }

    @Override
    public boolean knowsAttempts() {
        return true;
    }
}
