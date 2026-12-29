package weft.skript.code2101.ch.njol.skript.entity;

import java.util.List;
import org.bukkit.entity.Entity;
import weft.compat.ClassTemplate.Add;
import weft.skript.ClosestType;
import weft.skript.PerClass;

public class SimpleEntityData {

    public static final class SimpleEntityDataInfo {
        Class<? extends Entity> c;
    }

    private static List<SimpleEntityDataInfo> types;

    private static PerClass weft$closest;

    /** The loop of Skript's own method, which takes the first one that fits. */
    @Add
    private static ClosestType weft$find(final Class<?> type) {
        final int entries = types.size();
        Class<?> first = null;
        for (final SimpleEntityDataInfo info : types) {
            if (info.c.isAssignableFrom(type)) {
                first = info.c;
                break;
            }
        }
        final ClosestType found = new ClosestType(first, entries);
        weft$closest.get(type).value = found;
        return found;
    }
}
