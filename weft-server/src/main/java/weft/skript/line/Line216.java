package weft.skript.line;

import java.util.List;
import java.util.Set;
import weft.Switch;
import weft.skript.SkriptPatches;

/**
 * 2.16.2, and what all of 2.16 has in common: a loop keeps the value that was asked for in advance for each event. The server thread itself loads the aliases, so nothing is to be done about
 * their start here. The replacements are in {@code weft.skript.code2161}, and in {@code weft.skript.code216} what 2.16.0 has as well.
 */
class Line216 extends Line215 {

    private static final Set<String> USES_LOCALS = with(new Line215().usesLocals(), "org.skriptlang.skript.bukkit.entity.elements.effects.EffTeleport");

    Line216() {
        this("2.16", "2.16.2");
    }

    Line216(final String name, final String... releases) {
        super(name, releases);
    }

    @Override
    public List<String> folders() {
        return List.of("weft/skript/code2161/", "weft/skript/code216/", "weft/skript/code2153/", OWN, COMMON);
    }

    @Override
    public Set<String> leavesOut() {
        return with(super.leavesOut(), "ch/njol/skript/aliases/Aliases", "ch/njol/skript/entity/EntityData$EntityDataInfo", "ch/njol/skript/localization/Noun");
    }

    @Override
    public Set<Switch> idle() {
        return Set.of(SkriptPatches.START);
    }

    @Override
    public Set<String> forStart() {
        return Set.of();
    }

    /** The teleport has moved. */
    @Override
    public Set<String> usesLocals() {
        return USES_LOCALS;
    }
}
