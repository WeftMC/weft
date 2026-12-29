package weft.skript.code217.ch.njol.skript.expressions;

import java.util.Iterator;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.event.Event;
import weft.compat.ClassTemplate.Replace;
import weft.skript.Near;
import weft.skript.SkriptPatches;
import weft.skript.code.ch.njol.skript.Skript;
import weft.skript.code.ch.njol.skript.lang.Expression;
import weft.skript.code.ch.njol.skript.lang.Literal;
import weft.skript.code217.org.skriptlang.skript.bukkit.entity.data.SimpleEntityData;

/** The types of entities have moved, else it is the common one. */
public class ExprEntities {

    Expression<?> types;
    private Expression<Number> radius;
    private Expression<Location> center;
    private boolean isUsingRadius;

    private native Iterator<? extends Entity> weft$iterator(Event event);

    @Replace
    public Iterator<? extends Entity> iterator(final Event event) {
        if (!this.isUsingRadius || !SkriptPatches.NEAR.on() || !(this.types instanceof Literal<?>)) {
            return this.weft$iterator(event);
        }
        final Object[] types = this.types.getAll(event);
        if (types.length == 0) {
            return this.weft$iterator(event);
        }
        for (final Object type : types) {
            if (type == null || type.getClass() != SimpleEntityData.class || !((SimpleEntityData) type).weft$isPlayer()) {
                return this.weft$iterator(event);
            }
        }
        final Location location = this.center.getSingle(event);
        if (location == null) {
            return null;
        }
        final Number number = this.radius.getSingle(event);
        if (number == null) {
            return null;
        }
        final double radius = number.doubleValue();
        if (location.getWorld() == null) {
            return null;
        }
        final Iterator<Entity> players = Near.players(location, radius, radius * radius * Skript.EPSILON_MULT);
        return players == null ? this.weft$iterator(event) : players;
    }
}
