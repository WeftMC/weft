package weft.skript.compile;

import org.bukkit.FireworkEffect;

/**
 * The expressions of Skript that say that they give one value and give more. Found by looking at every class that has isSingle or
 * inherits it, in 2.9.1, 2.9.5, 2.10.2, 2.11.2 and 2.12.2: "potion tier of speed and haste of player" (all), "helmet of all players"
 * (2.12, for the body armour also 2.10 and 2.11) and the colours of a firework effect (all). Later ones: "the lines of block" (2.17).
 */
final class Singles {

    private Singles() {
    }

    /** @param expression a class of Skript itself that says that it gives one value */
    static boolean isTrue(final Writer writer, final Object expression) {
        final Class<?> type = expression.getClass();
        if (type.getName().equals("ch.njol.skript.expressions.ExprPotionEffectTier")) {
            return false;
        }
        if (type.getSimpleName().equals("ExprSignText")) {
            // without a number it gives all four since 2.17, before there was always one
            return Tree.get(expression, "line") != null;
        }
        if (Tree.extendsClass(type, "ch.njol.skript.expressions.base.PropertyExpression")) {
            // one for each of what it is asked of
            final Object of = Tree.call(expression, "getExpr");
            return writer.isOne(of) && !(type.getSimpleName().equals("ExprColorOf") && FireworkEffect.class.isAssignableFrom((Class<?>) Tree.call(of, "getReturnType")));
        }
        return true;
    }
}
