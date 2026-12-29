package weft.skript.code212.org.skriptlang.skript.lang.arithmetic;

import weft.skript.code.org.skriptlang.skript.lang.arithmetic.Operation;

public class OperationInfo<L, R, T> {

    public native Class<L> getLeft();

    public native Class<R> getRight();

    public native Operation<L, R, T> getOperation();
}
