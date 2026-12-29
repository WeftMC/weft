package weft.skript.code211.ch.njol.skript.expressions;

import org.bukkit.Chunk;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import weft.compat.ClassTemplate.Replace;
import weft.skript.Everybody;
import weft.skript.SkriptPatches;
import weft.skript.code.ch.njol.skript.lang.Literal;
import weft.skript.code213.ch.njol.skript.lang.Expression;

/** Has worlds and chunks one by one. */
public class ExprEntities {

    Expression<?> types;
    private Expression<World> worlds;
    private Expression<Chunk> chunks;
    private boolean isUsingRadius;
    private boolean isUsingCuboid;
    private Class<? extends Entity> returnType;

    private native Entity[] weft$get(Event event);

    /** Whoever asks for this gets a copy from the methods of the class above. */
    @Replace
    protected Entity[] get(final Event event) {
        if (this.returnType == Player.class && this.worlds == null && this.chunks == null && !this.isUsingRadius && !this.isUsingCuboid && this.types instanceof Literal<?> && SkriptPatches.NEAR.on()) {
            final Entity[] all = Everybody.get();
            if (all != null) {
                return all;
            }
        }
        return this.weft$get(event);
    }
}
