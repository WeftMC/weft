package weft.skript.code212.org.skriptlang.skript.lang.arithmetic;

import java.util.List;
import weft.compat.ClassTemplate.Replace;
import weft.skript.PerTypes;
import weft.skript.SkriptPatches;
import weft.skript.code.org.skriptlang.skript.lang.arithmetic.Operator;

public final class Arithmetics {

    private static PerTypes weft$byBoth;

    private static native <L, R> OperationInfo<L, R, ?> weft$getOperationInfo(Operator operator, Class<L> left, Class<R> right);

    public static native <T> T getDefaultValue(Class<T> type);

    public static native <T> List<OperationInfo<T, ?, ?>> getOperations(Operator operator, Class<T> type);

    public static native <L, R, T> OperationInfo<L, R, T> lookupOperationInfo(Operator operator, Class<L> left, Class<R> right, Class<T> result);

    @Replace
    @SuppressWarnings("unchecked")
    public static <L, R> OperationInfo<L, R, ?> getOperationInfo(final Operator operator, final Class<L> left, final Class<R> right) {
        if (!SkriptPatches.CACHES.on() || left == null) {
            return weft$getOperationInfo(operator, left, right);
        }
        final Object known = weft$byBoth.get(left, operator, right);
        if (known == null) {
            final OperationInfo<L, R, ?> info = weft$getOperationInfo(operator, left, right);
            if (info != null) {
                // this version may have one later: a lookup keeps what it has converted in the same place
                weft$byBoth.put(left, operator, right, info);
            }
            return info;
        }
        return (OperationInfo<L, R, ?>) known;
    }
}
