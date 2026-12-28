package weft.skript.code213.ch.njol.skript.conditions;

import java.util.Objects;
import org.bukkit.event.Event;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import weft.Verify;
import weft.Weft;
import weft.compat.ClassTemplate.Add;
import weft.compat.ClassTemplate.Replace;
import weft.skript.SkriptPatches;
import weft.skript.code.ch.njol.skript.SkriptConfig;
import weft.skript.code.ch.njol.skript.lang.util.SimpleExpression;
import weft.skript.code.ch.njol.util.StringUtils;
import weft.skript.code.org.skriptlang.skript.lang.comparator.Comparators;
import weft.skript.code.org.skriptlang.skript.lang.comparator.Relation;
import weft.skript.code213.ch.njol.skript.aliases.ItemType;
import weft.skript.code213.ch.njol.skript.lang.Expression;
import weft.skript.code213.ch.njol.skript.lang.util.common.AnyContains;
import weft.skript.code213.org.skriptlang.skript.lang.converter.Converters;

/** Looks at the values once in place of up to four streams. */
public class CondContains {

    private enum CheckType {
        STRING, INVENTORY, OBJECTS, UNKNOWN, CONTAINER
    }

    private Expression<?> containers;
    private Expression<?> items;
    private boolean explicitSingle;
    private CheckType checkType;

    public native boolean isNegated();

    private native boolean weft$check(Event event);

    @Replace
    public boolean check(final Event event) {
        if (!SkriptPatches.TEXT.on()) {
            return this.weft$check(event);
        }
        final boolean found = this.weft$contains(event);
        if (Weft.VERIFY && found != this.weft$check(event)) {
            // a part that is random gives something else each time
            final boolean own = this.weft$check(event);
            Verify.check("skript.contains", this.weft$contains(event) == own || this.weft$check(event) != own, () -> this + " is " + found + ", not " + own);
        }
        return found;
    }

    @Add
    private boolean weft$contains(final Event event) {
        final Object[] containers = this.containers.getAll(event);
        final boolean negated = this.isNegated();
        if (containers.length == 0) {
            return negated;
        }
        final Expression<?> items = this.items;
        final CheckType type = this.checkType == CheckType.UNKNOWN ? weft$type(containers, this.explicitSingle) : this.checkType;
        if (type == CheckType.INVENTORY) {
            return SimpleExpression.check(containers, container -> {
                final Inventory inventory = (Inventory) container;
                return items.check(event, item -> item instanceof final ItemType wanted ? wanted.isContainedIn(inventory)
                    : item instanceof final ItemStack stack ? inventory.containsAtLeast(stack, stack.getAmount()) : item instanceof Inventory && Objects.equals(inventory, item));
            }, negated, this.containers.getAnd());
        }
        if (type == CheckType.STRING) {
            final boolean caseSensitive = SkriptConfig.caseSensitive.value();
            return SimpleExpression.check(containers, container -> items.check(event, item -> item instanceof final String text && StringUtils.contains((String) container, text, caseSensitive)),
                negated, this.containers.getAnd());
        }
        if (type == CheckType.CONTAINER) {
            return SimpleExpression.check(containers, container -> {
                final AnyContains<?> known = container instanceof final AnyContains<?> own ? own : Converters.convert(container, AnyContains.class);
                return known != null && items.check(event, known::checkSafely);
            }, negated, this.containers.getAnd());
        }
        return items.check(event, item -> {
            for (final Object container : containers) {
                if (Comparators.compare(item, container) == Relation.EQUAL) {
                    return true;
                }
            }
            return false;
        }, negated);
    }

    /** What it is asked of, by the values. */
    @Add
    private static CheckType weft$type(final Object[] containers, final boolean single) {
        boolean inventories = true;
        boolean with = single;
        boolean texts = single;
        for (final Object container : containers) {
            inventories = inventories && container instanceof Inventory;
            texts = texts && container instanceof String;
        }
        if (inventories) {
            return CheckType.INVENTORY;
        }
        for (int i = 0; with && i < containers.length; ++i) {
            with = containers[i] instanceof AnyContains<?> || Converters.converterExists(containers[i].getClass(), AnyContains.class);
        }
        return with ? CheckType.CONTAINER : texts ? CheckType.STRING : CheckType.OBJECTS;
    }
}
