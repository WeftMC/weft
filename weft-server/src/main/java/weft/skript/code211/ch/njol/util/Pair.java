package weft.skript.code211.ch.njol.util;

import java.util.Map;

public class Pair<A, B> implements Map.Entry<A, B> {

    public Pair(final A first, final B second) {
    }

    @Override
    public native A getKey();

    @Override
    public native B getValue();

    @Override
    public native B setValue(B value);
}
