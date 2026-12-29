package weft.skript.code2171.org.skriptlang.skript.bukkit.entity.data;

import java.util.List;
import org.bukkit.entity.Entity;
import weft.Verify;
import weft.Weft;
import weft.compat.ClassTemplate.Add;
import weft.compat.ClassTemplate.Replace;
import weft.skript.ClosestType;
import weft.skript.PerClass;
import weft.skript.SkriptPatches;
import weft.skript.code217.org.skriptlang.skript.bukkit.entity.data.SimpleEntityData.SimpleEntityDataInfo;
import weft.skript.code2171.org.skriptlang.skript.bukkit.entity.EntityData;

/** The same as for older ones, but the types are in groups now, with their patterns. */
public class SimpleEntityData {

    private static List<EntityData.PatternGroup<SimpleEntityDataInfo>> PATTERN_GROUPS;
    private transient SimpleEntityDataInfo simpleInfo;

    @Add
    private static final PerClass weft$closest = new PerClass();

    private native boolean weft$match(Entity entity);

    @Replace
    public boolean match(final Entity entity) {
        if (!SkriptPatches.MATCH.on() || entity == null) {
            return this.weft$match(entity);
        }
        final SimpleEntityDataInfo info = this.simpleInfo;
        final boolean result;
        if (info.isSuperType()) {
            result = info.entityClass().isInstance(entity);
        } else {
            final Class<?> type = entity.getClass();
            ClosestType closest = (ClosestType) weft$closest.get(type).value;
            if (closest == null || closest.entries() != PATTERN_GROUPS.size()) {
                closest = weft$find(type);
            }
            result = info.entityClass() == closest.type();
        }
        if (Weft.VERIFY) {
            Verify.check("skript.match", result == this.weft$match(entity), () -> entity + " and " + info.entityClass());
        }
        return result;
    }

    /** The loop of Skript's own method. */
    @Add
    private static ClosestType weft$find(final Class<?> type) {
        final int entries = PATTERN_GROUPS.size();
        Class<?> closest = null;
        for (final EntityData.PatternGroup<SimpleEntityDataInfo> group : PATTERN_GROUPS) {
            final Class<?> one = group.data().entityClass();
            if (one.isAssignableFrom(type) && (closest == null || closest.isAssignableFrom(one))) {
                closest = one;
            }
        }
        final ClosestType found = new ClosestType(closest, entries);
        weft$closest.get(type).value = found;
        return found;
    }
}
