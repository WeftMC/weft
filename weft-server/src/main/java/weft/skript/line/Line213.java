package weft.skript.line;

import java.util.List;
import java.util.Map;
import java.util.Set;
import weft.skript.compile.Known;

/**
 * 2.13.2, and what all of 2.13 has in common: functions are found and called as in 2.12, a loop over a list variable asks for each value when its turn comes, coordinates and components are two
 * classes of their own, and the kinds of handlers of a property are inside of one class. Names and "contains" are the old classes as long as nobody turns on "use type properties", so both are
 * known here. The replacements are in {@code weft.skript.code213}.
 */
class Line213 extends Line214 {

    static final Set<String> KNOWN = with(without(Known.CLASSES, "org.skriptlang.skript.common.properties.expressions.PropExprWXYZ"),
        "ch.njol.skript.expressions.ExprCoordinate", "ch.njol.skript.expressions.ExprName", "ch.njol.skript.expressions.ExprXYZComponent");
    static final Set<String> BEHIND = with(without(Known.BEHIND, "org.skriptlang.skript.common.function.FunctionReference", "org.skriptlang.skript.common.function.ScriptParameter"),
        "ch.njol.skript.conditions.CondContains", "ch.njol.skript.lang.function.FunctionReference", "ch.njol.skript.lang.function.Signature");

    Line213() {
        this("2.13", "2.13.2");
    }

    Line213(final String name, final String... releases) {
        super(name, releases);
    }

    @Override
    public List<String> folders() {
        return List.of("weft/skript/code213/", COMMON);
    }

    /** Not there. In its place is the one that {@link #reference} names. */
    @Override
    public Set<String> leavesOut() {
        return Set.of("org/skriptlang/skript/common/function/FunctionReference");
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
    public Map<String, String> others() {
        return Map.of("FunctionReference.cachedFunction", "function", "FunctionReference.cachedArguments", "parameters", "ExprFunctionCall.reference", "function", "EffFunctionCall.reference", "function");
    }

    @Override
    public Set<String> notAsked() {
        return Set.of("conditions", "breakLevels");
    }

    @Override
    public String reference() {
        return "ch/njol/skript/lang/function/FunctionReference";
    }

    @Override
    public boolean argumentsByPlace() {
        return true;
    }
}
