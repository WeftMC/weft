package weft.skript.code212.ch.njol.skript.lang;

import weft.compat.ClassTemplate.Add;
import weft.skript.code.ch.njol.skript.lang.TriggerSection;
import weft.skript.code.org.skriptlang.skript.lang.arithmetic.Operation;
import weft.skript.code.org.skriptlang.skript.lang.arithmetic.Operator;
import weft.skript.code212.org.skriptlang.skript.lang.arithmetic.Arithmetics;
import weft.skript.code212.org.skriptlang.skript.lang.arithmetic.OperationInfo;
import weft.skript.compile.Code;

/** Operations are of other classes. */
public class Trigger extends TriggerSection {

    /** {@link Code#SAME} if nothing is to be set, {@link Code#OTHER} if the value is of a type that changes itself. */
    @Add
    @SuppressWarnings("unchecked")
    static Object weft$sum(final Object before, final Object change, final Operator operator) {
        final Class<?> type = before == null ? change.getClass() : before.getClass();
        final OperationInfo<?, ?, ?> info = Arithmetics.getOperationInfo(operator, type, change.getClass());
        if (info == null) {
            return before == null || !Arithmetics.getOperations(operator, type).isEmpty() ? Code.SAME : Code.OTHER;
        }
        final Object value = before == null ? Arithmetics.getDefaultValue(info.getLeft()) : before;
        return value == null ? Code.SAME : ((Operation<Object, Object, Object>) info.getOperation()).calculate(value, change);
    }
}
