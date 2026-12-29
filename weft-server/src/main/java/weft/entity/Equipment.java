package weft.entity;

import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import weft.Switch;
import weft.Verify;
import weft.Weft;

/**
 * What an entity holds and wears. In every tick a mob looks for enchantments in its eight slots, lets the items in them tick, and
 * compares them with the eight stacks that it had in the tick before. Most mobs carry nothing. The slots are in an
 * {@link net.minecraft.world.entity.EntityEquipment} that nobody writes past, and it tells the entity when that happens, so that the
 * entity has to look at them only once.
 */
public final class Equipment {

    public static final Switch SWITCH = Switch.of("equipment", true);

    // the values of LivingEntity.weft$equipment
    public static final byte UNKNOWN = 0;
    /** All slots, and all stacks of the tick before, are {@link ItemStack#EMPTY}. That one stays empty. */
    public static final byte NOTHING = 1;
    public static final byte SOMETHING = 2;

    private Equipment() {
    }

    /** Whether the entity certainly carries nothing, now and in the tick before. */
    public static boolean isNothing(final LivingEntity entity) {
        if (entity.weft$equipment != NOTHING || !SWITCH.on()) {
            return false;
        }
        if (Weft.VERIFY) {
            Verify.check("equipment", EquipmentSlot.VALUES.stream().allMatch(slot -> entity.getItemBySlot(slot).isEmpty()), entity::toString);
        }
        return true;
    }

    /** Whether all slots hold the empty stack itself, not one that became empty. */
    public static boolean isNothing(final Iterable<ItemStack> stacks) {
        for (final ItemStack stack : stacks) {
            if (stack != ItemStack.EMPTY) {
                return false;
            }
        }
        return true;
    }
}
