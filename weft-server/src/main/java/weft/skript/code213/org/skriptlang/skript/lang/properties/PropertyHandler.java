package weft.skript.code213.org.skriptlang.skript.lang.properties;

/** The kinds of handlers are inside of it. */
public interface PropertyHandler<T> {

    interface ContainsHandler<C, E> extends PropertyHandler<C> {

        boolean contains(C container, E element);

        boolean canContain(Class<?> type);
    }

    interface ExpressionPropertyHandler<T, R> extends PropertyHandler<T> {
    }
}
