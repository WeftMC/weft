package weft.skript.line;

import java.util.List;
import java.util.Map;
import java.util.Set;
import weft.skript.compile.Known;

/**
 * 2.12, and what it has in common with all older ones: functions are found and called in another way, names, containers and coordinates have classes of their own instead of properties with
 * handlers, a loop over a list variable asks for each value when its turn comes, and an operation is no record yet. The replacements are in {@code weft.skript.code212},
 * and what 2.13 has the same way in {@code weft.skript.code2131} and {@code weft.skript.code213}.
 */
class Line212 extends Line {

    static final Set<String> KNOWN = with(without(Known.CLASSES, "org.skriptlang.skript.common.properties.expressions.PropExprName",
        "org.skriptlang.skript.common.properties.expressions.PropExprWXYZ"),
        "ch.njol.skript.expressions.ExprCoordinate", "ch.njol.skript.expressions.ExprName", "ch.njol.skript.expressions.ExprXYZComponent");
    static final Set<String> BEHIND = with(without(Known.BEHIND, "org.skriptlang.skript.lang.properties.PropertyBaseExpression", "ch.njol.skript.literals.LitAt", "org.skriptlang.skript.common.function.DefaultFunctionImpl",
        "org.skriptlang.skript.common.function.FunctionReference", "org.skriptlang.skript.common.function.Parameter", "org.skriptlang.skript.common.function.ScriptParameter",
        "org.skriptlang.skript.common.properties.conditions.PropCondContains"),
        "ch.njol.skript.classes.data.DefaultFunctions$1", "ch.njol.skript.classes.data.DefaultFunctions$6", "ch.njol.skript.conditions.CondContains", "ch.njol.skript.expressions.LitAt",
        "ch.njol.skript.lang.function.FunctionReference", "ch.njol.skript.lang.function.Signature");

    private static final Map<String, String> OTHERS = Map.ofEntries(Map.entry("FunctionReference.cachedFunction", "function"), Map.entry("FunctionReference.cachedArguments", "parameters"),
        Map.entry("ExprFunctionCall.reference", "function"), Map.entry("EffFunctionCall.reference", "function"), Map.entry("Parameter.name", "getName"),
        Map.entry("OperationInfo.operation", "getOperation"), Map.entry("DifferenceInfo.operation", "getOperation"));

    Line212() {
        super("2.12", "2.12.0", "2.12.1", "2.12.2");
    }

    Line212(final String name, final String... releases) {
        super(name, releases);
    }

    @Override
    public List<String> folders() {
        return List.of("weft/skript/code212/", "weft/skript/code2131/", "weft/skript/code213/", COMMON);
    }

    /** They are not there, also not those of {@code weft.skript.code213}. In their place are conditions/CondContains, lang/function/FunctionReference, util/slot/Slot; a property is a converter. */
    @Override
    public Set<String> leavesOut() {
        return Set.of("org/skriptlang/skript/common/function/FunctionReference", "org/skriptlang/skript/common/properties/conditions/PropCondContains",
            "org/skriptlang/skript/lang/properties/PropertyBaseExpression", "org/skriptlang/skript/bukkit/base/types/SlotClassInfo$SlotNameHandler");
    }

    /** What {@code EntityData$EntityDataInfo} knows is written over with the same here and never emptied. */
    @Override
    public Set<String> forStart() {
        return Set.of("ch/njol/skript/aliases/Aliases", "ch/njol/skript/localization/Noun");
    }

    @Override
    public Set<String> known() {
        return KNOWN;
    }

    @Override
    public Set<String> behind() {
        return BEHIND;
    }

    /** Members that have another name than in 2.14.3. An older line adds its own to these with {@link #and}. */
    @Override
    public Map<String, String> others() {
        return OTHERS;
    }

    @Override
    public Set<String> notAsked() {
        return Set.of("conditions", "breakLevels", "needles", "haystack", "modifiers");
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
