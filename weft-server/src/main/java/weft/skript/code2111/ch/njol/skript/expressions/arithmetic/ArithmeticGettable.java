package weft.skript.code2111.ch.njol.skript.expressions.arithmetic;

import org.bukkit.event.Event;

public interface ArithmeticGettable<T> {

    T get(Event event);

    Class<? extends T> getReturnType();
}
