package weft.skript.code213.org.skriptlang.skript.lang.converter;

public final class Converters {

    public static native boolean converterExists(Class<?> from, Class<?> to);

    public static native <F, T> T convert(F from, Class<T> type);
}
