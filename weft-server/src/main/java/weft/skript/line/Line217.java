package weft.skript.line;

import java.util.List;
import java.util.Set;
import weft.Switch;
import weft.skript.SkriptPatches;

/**
 * 2.17.2, and what all of 2.17 has in common: the types of entities have moved, and commands are written anew on top of those of Minecraft. The replacements are in {@code weft.skript.code2172},
 * and in {@code weft.skript.code217} what 2.17.0 has as well. 2.17.2 itself keeps what it knows of a loop in one place for each event, and remembers the closest type of an entity.
 *
 * <p>Which types of entities there are depends on the version of Minecraft (Skript adds some from 1.21.9, 1.21.11, 26.2 and 26.3 on). Nothing here or in the replacements counts them or names
 * one besides {@code Player}, so the same line holds for each version of Minecraft that these releases run on.</p>
 */
class Line217 extends Line216 {

    private static final String OLD_SIMPLE = "ch.njol.skript.entity.SimpleEntityData";
    static final String SIMPLE = "org.skriptlang.skript.bukkit.entity.data.SimpleEntityData";
    private static final Set<String> BEHIND_ALL = with(without(BEHIND, OLD_SIMPLE), SIMPLE, "org.skriptlang.skript.bukkit.entity.EntityData");
    private static final String COMMANDS = "org.skriptlang.skript.bukkit.command.elements.";
    /** Both ask for the name of the variable that keeps the cooldown, which may have a local variable in it. */
    private static final Set<String> USES_LOCALS = with(new Line216().usesLocals(), COMMANDS + "expressions.ExprCmdCooldownInfo", COMMANDS + "effects.EffCancelCooldown");

    Line217() {
        this("2.17", "2.17.2");
    }

    Line217(final String name, final String... releases) {
        super(name, releases);
    }

    @Override
    public List<String> folders() {
        return List.of("weft/skript/code2172/", "weft/skript/code217/", "weft/skript/code2161/", "weft/skript/code216/", "weft/skript/code2153/", OWN, COMMON);
    }

    @Override
    public Set<String> leavesOut() {
        return with(super.leavesOut(), "ch/njol/skript/entity/SimpleEntityData");
    }

    /** Skript remembers the closest type of an entity by itself. */
    @Override
    public Set<Switch> idle() {
        return Set.of(SkriptPatches.START, SkriptPatches.MATCH);
    }

    @Override
    public Set<String> behind() {
        return BEHIND_ALL;
    }

    @Override
    public String sameAs(final String name) {
        return name.equals(SIMPLE) ? OLD_SIMPLE : super.sameAs(name);
    }

    @Override
    public Set<String> usesLocals() {
        return USES_LOCALS;
    }
}
