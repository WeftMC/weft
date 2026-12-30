package weft.skript.code215.ch.njol.skript.lang;

import weft.compat.ClassTemplate.Add;
import weft.skript.code.ch.njol.skript.SkriptConfig;
import weft.skript.code.ch.njol.skript.variables.Variables;
import weft.skript.code215.org.skriptlang.skript.bukkit.text.TextComponentParser;

public class Trigger extends weft.skript.code.ch.njol.skript.lang.TriggerSection {

    /** How texts are read is one of them now. */
    @Add
    static int weft$settings() {
        return TextComponentParser.weft$state() << 18 | (SkriptConfig.numberAccuracy.value() & 0xFFFF) << 2 | (SkriptConfig.caseSensitive.value() ? 2 : 0) | (Variables.caseInsensitiveVariables ? 1 : 0);
    }
}
