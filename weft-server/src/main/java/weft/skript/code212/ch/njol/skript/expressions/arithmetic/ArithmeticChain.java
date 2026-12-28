package weft.skript.code212.ch.njol.skript.expressions.arithmetic;

import java.util.function.Function;
import weft.compat.ClassTemplate.Add;
import weft.skript.code.ch.njol.skript.expressions.arithmetic.ArithmeticGettable;
import weft.skript.code.org.skriptlang.skript.lang.arithmetic.Operation;
import weft.skript.code.org.skriptlang.skript.lang.arithmetic.Operator;
import weft.skript.code212.org.skriptlang.skript.lang.arithmetic.Arithmetics;
import weft.skript.code212.org.skriptlang.skript.lang.arithmetic.OperationInfo;
import weft.skript.compile.LastOperation;

/** An operation is no record yet: its members have other names. */
public class ArithmeticChain<L, R, T> implements ArithmeticGettable<T> {

    private ArithmeticGettable<L> left;
    private ArithmeticGettable<R> right;
    private Operator operator;
    private Class<? extends T> returnType;
    private OperationInfo<? extends L, ? extends R, ? extends T> operationInfo;

    private LastOperation weft$last;

    @Override
    public native Class<? extends T> getReturnType();

    private native OperationInfo<L, R, T> lookupOperationInfo(Class<?> anchor, Function<OperationInfo<?, ?, ?>, Class<?>> anchorFunction);

    /** {@link #get} with the values of both sides. */
    @Add
    @SuppressWarnings("unchecked")
    public Object weft$of(final Object first, final Object second) {
        if (first == null && this.left instanceof ArithmeticChain || second == null && this.right instanceof ArithmeticChain) {
            return null;
        }
        final Class<?> leftClass = first != null ? first.getClass() : this.left.getReturnType();
        final Class<?> rightClass = second != null ? second.getClass() : this.right.getReturnType();
        if (leftClass == Object.class && rightClass == Object.class) {
            return null;
        }
        OperationInfo<?, ?, ?> info = this.operationInfo;
        if (first == null && leftClass == Object.class) {
            info = this.lookupOperationInfo(rightClass, OperationInfo::getRight);
        } else if (second == null && rightClass == Object.class) {
            info = this.lookupOperationInfo(leftClass, OperationInfo::getLeft);
        } else if (info == null) {
            final LastOperation last = this.weft$last;
            if (last != null && last.left() == leftClass && last.right() == rightClass) {
                info = (OperationInfo<?, ?, ?>) last.found();
            } else {
                info = Arithmetics.lookupOperationInfo(this.operator, leftClass, rightClass, this.returnType);
                this.weft$last = new LastOperation(leftClass, rightClass, info);
            }
        }
        if (info == null) {
            return null;
        }
        final Object one = first != null ? first : Arithmetics.getDefaultValue(info.getLeft());
        final Object other = one == null ? null : second != null ? second : Arithmetics.getDefaultValue(info.getRight());
        return other == null ? null : ((Operation<Object, Object, Object>) info.getOperation()).calculate(one, other);
    }
}
