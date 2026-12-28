package weft.skript.code213.ch.njol.skript.lang;

import weft.Verify;
import weft.Weft;
import weft.compat.ClassTemplate.Add;
import weft.skript.SkriptPatches;
import weft.skript.code.ch.njol.skript.SkriptConfig;
import weft.skript.code.ch.njol.skript.lang.TriggerSection;
import weft.skript.code.ch.njol.skript.lang.function.FunctionEvent;
import weft.skript.code.ch.njol.skript.lang.function.Function;
import weft.skript.code213.ch.njol.skript.lang.function.FunctionReference;
import weft.skript.compile.Answers;
import weft.skript.compile.Code;

/** A call of a function is of another class. */
public class Trigger extends TriggerSection {

    /** Calls the code of a function of a script, the way ScriptFunction and FunctionReference do. */
    @Add
    static Object weft$call(final Code code, final Function<?> function, final Object first, final Object second, final Object third, final Object fourth) {
        final Answers answers = code.answers;
        if (answers == null || !SkriptPatches.ANSWERS.on()) {
            return code.call(new FunctionEvent<>(function), first, second, third, fourth);
        }
        for (int i = 0; i < answers.references.length; ++i) {
            if (!((FunctionReference<?>) answers.references[i]).weft$is(answers.functions[i])) {
                return code.call(new FunctionEvent<>(function), first, second, third, fourth);
            }
        }
        final Object known = answers.get(first, second, third, fourth, SkriptConfig.numberAccuracy.value(), SkriptConfig.caseSensitive.value());
        if (known != null && !Weft.VERIFY) {
            return known;
        }
        final int at = answers.at();
        final Object answer = code.call(new FunctionEvent<>(function), first, second, third, fourth);
        if (known == null) {
            answers.keep(at, first, second, third, fourth, answer);
        } else {
            Verify.check("skript.answers", known.equals(answer), () -> function + ": " + known + ", now " + answer);
        }
        return answer;
    }
}
