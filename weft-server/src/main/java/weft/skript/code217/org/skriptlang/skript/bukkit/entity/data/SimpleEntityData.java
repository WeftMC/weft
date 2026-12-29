package weft.skript.code217.org.skriptlang.skript.bukkit.entity.data;

import org.bukkit.entity.Entity;
import weft.compat.ClassTemplate.Add;

/** Until 2.16.2 it was in {@code ch.njol.skript.entity}. */
public class SimpleEntityData {

    private transient SimpleEntityDataInfo simpleInfo;

    /** Whether it means all players and nothing else. */
    @Add
    public boolean weft$isPlayer() {
        return this.simpleInfo.entityClass() == org.bukkit.entity.Player.class;
    }

    public static final class SimpleEntityDataInfo {

        public native Class<? extends Entity> entityClass();

        public native boolean isSuperType();
    }
}
