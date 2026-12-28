package weft.skript.line;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 2.11.2, and what all of 2.11 and 2.10 have in common: a loop over a list goes through names and raw values, there are no values with keys besides, "otherwise" and "if ... else" convert what they
 * chose, and variables whose name begins with "-" are saved. The replacements are in {@code weft.skript.code211}.
 *
 * <p>Each older one below extends the next newer one and adds what is different in it. Its folder has the last release in its name for which that holds.</p>
 */
class Line211 extends Line212 {

    static final Set<String> KNOWN = without(Line212.KNOWN, "ch.njol.skript.lang.simplification.SimplifiedLiteral", "ch.njol.skript.lang.util.ConvertedKeyProviderExpression");
    /** What an expression around another one makes of it if it has to be of another type: a converted expression that is shown in another way. */
    private static final String WRAPPED = "ch.njol.skript.expressions.base.WrapperExpression$1";
    static final Set<String> BEHIND = with(Line212.BEHIND, WRAPPED);

    private static final Map<String, String> OTHERS = and(new Line212().others(), Map.of("ExprLoopValue.isKeyedLoop", "isVariableLoop", "ExprDefaultValue.values", "first",
        "ExprDefaultValue.defaultValues", "second", "ExprArmorSlot.slots", "slot"));

    Line211() {
        this("2.11", "2.11.2");
    }

    Line211(final String name, final String... releases) {
        super(name, releases);
    }

    @Override
    public List<String> folders() {
        return List.of("weft/skript/code211/", "weft/skript/code212/", "weft/skript/code2131/", "weft/skript/code213/", COMMON);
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
        return name.equals(WRAPPED) ? "ch.njol.skript.lang.util.ConvertedExpression" : name;
    }

    /** Only a loop over a variable has names, and they are always there. A function gets no names with its values. */
    @Override
    public Map<String, Object> lacks() {
        return Map.of("SecLoop.keyed", false, "Parameter.keyed", false);
    }

    /** {@code slot} of a piece of armour is the piece itself, not an expression that gives several. */
    @Override
    public Map<String, String> others() {
        return OTHERS;
    }

    @Override
    public String ofChosen() {
        return "weft$chosen";
    }
}
