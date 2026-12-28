package weft.skript.code213.ch.njol.skript.lang;

import java.util.Iterator;
import org.bukkit.event.Event;
import weft.skript.code.ch.njol.skript.lang.KeyedValue;

public interface KeyProviderExpression<T> extends Expression<T> {

    Iterator<KeyedValue<T>> keyedIterator(Event event);
}
