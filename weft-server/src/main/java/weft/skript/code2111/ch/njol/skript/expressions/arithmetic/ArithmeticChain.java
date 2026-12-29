package weft.skript.code2111.ch.njol.skript.expressions.arithmetic;

import java.util.function.Function;
import org.bukkit.event.Event;
import weft.compat.ClassTemplate.Add;
import weft.compat.ClassTemplate.Leave;
import weft.compat.ClassTemplate.Replace;
import weft.skript.code.org.skriptlang.skript.lang.arithmetic.Operation;
import weft.skript.code.org.skriptlang.skript.lang.arithmetic.Operator;
import weft.skript.code212.org.skriptlang.skript.lang.arithmetic.Arithmetics;
import weft.skript.code212.org.skriptlang.skript.lang.arithmetic.OperationInfo;
import weft.skript.compile.Kept;
import weft.skript.compile.LastOperation;

/** The operation that it found first stays, and values of other types that come later go to it as well. */
public class ArithmeticChain<L, R, T> implements ArithmeticGettable<T> {

    private ArithmeticGettable<L> left;
    private ArithmeticGettable<R> right;
    private Operator operator;
    private Class<? extends T> returnType;
    private OperationInfo<? extends L, ? extends R, ? extends T> operationInfo;

    @Leave
    private LastOperation weft$last;

    @Add
    private Kept weft$kept;

    @Override
    public native Class<? extends T> getReturnType();

    private native OperationInfo<L, R, T> lookupOperationInfo(Class<?> anchor, Function<OperationInfo<?, ?, ?>, Class<?>> anchorFunction);

    @Add
    public Kept weft$kept() {
        Kept kept = this.weft$kept;
        if (kept == null) {
            this.weft$kept = kept = new Kept();
        }
        return kept;
    }

    /** Nothing else than Skript's own, but {@link Kept} hears of it. */
    @Replace
    @SuppressWarnings("unchecked")
    public T get(final Event event) {
        final Object first = this.left.get(event);
        return first == null && this.left instanceof ArithmeticChain ? null : (T) this.weft$of(first, this.right.get(event));
    }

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
        if (first == null && leftClass == Object.class) {
            this.operationInfo = this.lookupOperationInfo(rightClass, OperationInfo::getRight);
        } else if (second == null && rightClass == Object.class) {
            this.operationInfo = this.lookupOperationInfo(leftClass, OperationInfo::getLeft);
        } else if (this.operationInfo == null) {
            this.operationInfo = (OperationInfo<? extends L, ? extends R, ? extends T>) Arithmetics.lookupOperationInfo(this.operator, leftClass, rightClass, this.returnType);
        }
        final OperationInfo<?, ?, ?> info = this.operationInfo;
        final Kept kept = this.weft$kept();
        kept.operation = info == null ? null : info.getOperation();
        if (!(first instanceof Number && second instanceof Number)) {
            kept.others = true;
        }
        if (info == null) {
            return null;
        }
        final Object one = first != null ? first : Arithmetics.getDefaultValue(info.getLeft());
        final Object other = one == null ? null : second != null ? second : Arithmetics.getDefaultValue(info.getRight());
        return other == null ? null : ((Operation<Object, Object, Object>) info.getOperation()).calculate(one, other);
    }
}
