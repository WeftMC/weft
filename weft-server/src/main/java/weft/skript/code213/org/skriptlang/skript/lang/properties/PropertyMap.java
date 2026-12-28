package weft.skript.code213.org.skriptlang.skript.lang.properties;

public class PropertyMap<H extends PropertyHandler<?>> {

    public native H getHandler(Class<?> type);
}
