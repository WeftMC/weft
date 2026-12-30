package weft.text;

import com.mojang.serialization.DynamicOps;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import it.unimi.dsi.fastutil.objects.Reference2IntOpenHashMap;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.component.Removed;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.NumericTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.LockCode;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.entity.BlastFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.DispenserBlockEntity;
import net.minecraft.world.level.block.entity.DropperBlockEntity;
import net.minecraft.world.level.block.entity.FurnaceBlockEntity;
import net.minecraft.world.level.block.entity.HangingSignBlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.entity.SignTextSlot;
import net.minecraft.world.level.block.entity.SmokerBlockEntity;
import net.minecraft.world.level.block.entity.TrappedChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import org.jspecify.annotations.Nullable;
import weft.Switch;
import weft.Verify;

/**
 * The copy of a block entity behind {@code block.getState()} for containers, furnaces and signs. Paper writes the block entity
 * into NBT and reads it back. Here the fields are copied, with the values that would come back. What is rare or would not come
 * back equal takes the way through NBT: a single item, the lock, the loot table, or the whole block (null).
 */
public final class BlockCopies {

    public static final Switch SWITCH = Switch.of("blockcopies", true);

    private static final Set<Class<?>> CONTAINERS = Set.of(ChestBlockEntity.class, TrappedChestBlockEntity.class, BarrelBlockEntity.class, HopperBlockEntity.class,
        DispenserBlockEntity.class, DropperBlockEntity.class, ShulkerBoxBlockEntity.class, FurnaceBlockEntity.class, SmokerBlockEntity.class, BlastFurnaceBlockEntity.class);
    private static final VarHandle LIT_TOTAL_TIME;
    private static final VarHandle SPEED_MULTIPLIER;
    private static final int MAX_COUNT = 99;
    private static final int MAX_DEPTH = 32;

    private static final int VALUE = 1, TEXT = 2, LORE = 3, ENCHANTMENTS = 4, DATA = 5, POSITIVE = 6, NOT_NEGATIVE = 7, STACK_SIZE = 8, ATTRIBUTES = 9, POTION = 10;
    private static final Reference2IntOpenHashMap<DataComponentType<?>> KINDS = new Reference2IntOpenHashMap<>();

    static {
        try {
            LIT_TOTAL_TIME = MethodHandles.privateLookupIn(AbstractFurnaceBlockEntity.class, MethodHandles.lookup()).findVarHandle(AbstractFurnaceBlockEntity.class, "litTotalTime", int.class);
            SPEED_MULTIPLIER = MethodHandles.privateLookupIn(AbstractFurnaceBlockEntity.class, MethodHandles.lookup()).findVarHandle(AbstractFurnaceBlockEntity.class, "speedMultiplier", float.class);
        } catch (final ReflectiveOperationException ex) {
            throw new ExceptionInInitializerError(ex);
        }
        for (final DataComponentType<?> type : List.of(DataComponents.UNBREAKABLE, DataComponents.RARITY, DataComponents.TOOLTIP_DISPLAY,
            DataComponents.ENCHANTMENT_GLINT_OVERRIDE, DataComponents.GLIDER, DataComponents.INTANGIBLE_PROJECTILE, DataComponents.DYED_COLOR, DataComponents.ITEM_MODEL,
            DataComponents.TOOLTIP_STYLE, DataComponents.NOTE_BLOCK_SOUND, DataComponents.BASE_COLOR, DataComponents.CUSTOM_MODEL_DATA)) {
            KINDS.put(type, VALUE);
        }
        KINDS.put(DataComponents.CUSTOM_NAME, TEXT);
        KINDS.put(DataComponents.ITEM_NAME, TEXT);
        KINDS.put(DataComponents.LORE, LORE);
        KINDS.put(DataComponents.ENCHANTMENTS, ENCHANTMENTS);
        KINDS.put(DataComponents.STORED_ENCHANTMENTS, ENCHANTMENTS);
        KINDS.put(DataComponents.CUSTOM_DATA, DATA);
        KINDS.put(DataComponents.MAX_DAMAGE, POSITIVE);
        KINDS.put(DataComponents.DAMAGE, NOT_NEGATIVE);
        KINDS.put(DataComponents.REPAIR_COST, NOT_NEGATIVE);
        KINDS.put(DataComponents.MAX_STACK_SIZE, STACK_SIZE);
        KINDS.put(DataComponents.ATTRIBUTE_MODIFIERS, ATTRIBUTES);
        KINDS.put(DataComponents.POTION_CONTENTS, POTION);
    }

    private BlockCopies() {
    }

    /** Null means Paper's way for the whole block, which also throws and logs what there is to throw and log. */
    public static @Nullable BlockEntity of(final BlockEntity block, final BlockPos pos, final BlockState state, final HolderLookup.Provider registries) {
        final boolean isContainer = CONTAINERS.contains(block.getClass());
        if (!isContainer && block.getClass() != SignBlockEntity.class && block.getClass() != HangingSignBlockEntity.class
            || block.components() != DataComponentMap.EMPTY || !block.getType().isValid(state)) {
            return null;
        }
        final BlockEntity copy;
        try {
            copy = block.getType().create(pos, state);
            if (copy == null || copy.getClass() != block.getClass()
                || !(isContainer ? copy((BaseContainerBlockEntity) block, (BaseContainerBlockEntity) copy, registries) : copy((SignBlockEntity) block, (SignBlockEntity) copy, registries))) {
                return null;
            }
            if (block.persistentDataContainer != null && !block.persistentDataContainer.isEmpty()) {
                // through the codec as Paper does: it builds every tag anew, which decides about the order of the keys
                final DynamicOps<Tag> ops = registries.createSerializationContext(NbtOps.INSTANCE);
                copy.persistentDataContainer.putAll(CompoundTag.CODEC.encodeStart(ops, block.persistentDataContainer.toTagCompound()).flatMap(tag -> CompoundTag.CODEC.parse(ops, tag)).getOrThrow());
            }
        } catch (final RuntimeException ex) {
            return null;
        }
        return copy;
    }

    private static boolean copy(final BaseContainerBlockEntity from, final BaseContainerBlockEntity to, final HolderLookup.Provider registries) {
        if (from.lockKey != LockCode.NO_LOCK) {
            final ProblemReporter.Collector problems = new ProblemReporter.Collector();
            final TagValueOutput tag = TagValueOutput.createWithContext(problems, registries);
            from.lockKey.addToTag(tag);
            to.lockKey = LockCode.fromTag(TagValueInput.create(problems, registries, tag.buildResult()));
            if (problems.hasAnyProblems()) {
                return false;
            }
        }
        if (from.name != null) {
            to.name = ParsedText.of(from.name, registries);
            if (to.name == null) {
                return false;
            }
        }
        if (from instanceof final RandomizableContainerBlockEntity container && container.getLootTable() != null) {
            final ProblemReporter.Collector problems = new ProblemReporter.Collector();
            final TagValueOutput tag = TagValueOutput.createWithContext(problems, registries);
            if (container.trySaveLootTable(tag) | ((RandomizableContainerBlockEntity) to).tryLoadLootTable(TagValueInput.create(problems, registries, tag.buildResult())) || problems.hasAnyProblems()) {
                return false; // then there are no items in the NBT, only a container without Paper's data does that
            }
        }
        final List<ItemStack> items = from.getContents();
        final List<ItemStack> copies = to.getContents();
        if (items.size() != copies.size()) {
            return false;
        }
        for (int i = 0, size = items.size(); i < size; ++i) {
            final ItemStack item = items.get(i);
            if (!item.isEmpty()) {
                copies.set(i, copy(item, registries));
            }
        }
        if (from instanceof final HopperBlockEntity hopper) {
            ((HopperBlockEntity) to).cooldownTime = hopper.cooldownTime;
        } else if (from instanceof final AbstractFurnaceBlockEntity furnace) {
            final AbstractFurnaceBlockEntity other = (AbstractFurnaceBlockEntity) to;
            other.cookingTimer = furnace.cookingTimer;
            other.cookingTotalTime = furnace.cookingTotalTime;
            other.litTimeRemaining = furnace.litTimeRemaining;
            LIT_TOTAL_TIME.set(other, (int) LIT_TOTAL_TIME.get(furnace));
            SPEED_MULTIPLIER.set(other, (float) SPEED_MULTIPLIER.get(furnace));
            other.cookSpeedMultiplier = furnace.cookSpeedMultiplier;
            for (final Object key : furnace.recipesUsed.keySet()) { // one by one, so that the map grows as Paper's does
                other.recipesUsed.put((net.minecraft.resources.ResourceKey<net.minecraft.world.item.crafting.Recipe<?>>) key, furnace.recipesUsed.getInt(key));
            }
        }
        return true;
    }

    private static boolean copy(final SignBlockEntity from, final SignBlockEntity to, final HolderLookup.Provider registries) {
        if (from.allowOpFeatures) {
            return false; // then reading does more with the lines
        }
        final SignText front = copy(from.getText(SignTextSlot.FRONT), registries);
        final SignText back = copy(from.getText(SignTextSlot.BACK), registries);
        if (front == null || back == null) {
            return false;
        }
        to.setText(front, SignTextSlot.FRONT); // without a level nobody is told
        to.setText(back, SignTextSlot.BACK);
        to.setWaxed(from.isWaxed());
        return true;
    }

    private static @Nullable SignText copy(final SignText text, final HolderLookup.Provider registries) {
        final List<Component> messages = text.getMessages(false);
        final List<Component> filtered = text.getMessages(true);
        if (messages.size() != SignText.LINES || filtered.size() != SignText.LINES) {
            return null;
        }
        final List<Component> messagesCopy = copy(messages, registries);
        final List<Component> filteredCopy = filtered == messages || filtered.equals(messages) ? messagesCopy : copy(filtered, registries);
        return messagesCopy == null || filteredCopy == null ? null : new SignText(messagesCopy, filteredCopy, text.getColor(), text.hasGlowingText());
    }

    private static @Nullable List<Component> copy(final List<Component> lines, final HolderLookup.Provider registries) {
        final Component[] copies = new Component[SignText.LINES];
        for (int i = 0; i < SignText.LINES; ++i) {
            if ((copies[i] = ParsedText.of(lines.get(i), registries)) == null) {
                return null;
            }
        }
        return List.of(copies);
    }

    /** Throws if the item cannot be written or read. */
    private static ItemStack copy(final ItemStack item, final HolderLookup.Provider registries) {
        if (item.getCount() <= MAX_COUNT) {
            final Map<DataComponentType<?>, Object> patch = item.getComponentsPatch().map;
            Component name = null;
            Component itemName = null;
            ItemLore lore = null;
            boolean isKnown = true;
            if (!patch.isEmpty()) {
                final DataComponentMap prototype = item.getPrototype();
                for (final Map.Entry<DataComponentType<?>, Object> entry : patch.entrySet()) {
                    final DataComponentType<?> type = entry.getKey();
                    final Object value = Removed.removedToNull(entry.getValue());
                    final Object usual = prototype.get(type);
                    if (Objects.equals(value, usual)) { // reading drops it
                        isKnown = false;
                        break;
                    }
                    if (value == null) {
                        if (!type.isTransient()) {
                            continue;
                        }
                        isKnown = false;
                        break;
                    }
                    switch (KINDS.getInt(type)) {
                        case VALUE -> { }
                        case TEXT -> {
                            final Component text = ParsedText.of((Component) value, registries);
                            isKnown = text != null;
                            if (text != value) {
                                if (type == DataComponents.CUSTOM_NAME) {
                                    name = text;
                                } else {
                                    itemName = text;
                                }
                            }
                        }
                        case LORE -> {
                            final ItemLore copy = copy((ItemLore) value, registries);
                            isKnown = copy != null;
                            if (copy != value) {
                                lore = copy;
                            }
                        }
                        case ENCHANTMENTS -> isKnown = comesBackEqual((ItemEnchantments) value);
                        case DATA -> isKnown = comesBackEqual(((CustomData) value).getUnsafe(), 0);
                        case POSITIVE -> isKnown = (Integer) value > 0;
                        case NOT_NEGATIVE -> isKnown = (Integer) value >= 0;
                        case STACK_SIZE -> isKnown = (Integer) value > 0 && (Integer) value <= MAX_COUNT;
                        case ATTRIBUTES -> isKnown = comesBackEqual((ItemAttributeModifiers) value);
                        case POTION -> isKnown = comesBackEqual((PotionContents) value);
                        default -> isKnown = false;
                    }
                    if (!isKnown) {
                        break;
                    }
                }
            }
            if (isKnown) {
                final ItemStack copy = item.copy();
                copy.setPopTime(0);
                if (name != null) {
                    copy.set(DataComponents.CUSTOM_NAME, name);
                }
                if (itemName != null) {
                    copy.set(DataComponents.ITEM_NAME, itemName);
                }
                if (lore != null) {
                    copy.set(DataComponents.LORE, lore);
                }
                return copy;
            }
        }
        final DynamicOps<Tag> ops = registries.createSerializationContext(NbtOps.INSTANCE);
        return ItemStack.CODEC.encodeStart(ops, item).flatMap(tag -> ItemStack.CODEC.parse(ops, tag)).getOrThrow();
    }

    private static @Nullable ItemLore copy(final ItemLore lore, final HolderLookup.Provider registries) {
        final List<Component> lines = lore.lines();
        List<Component> copies = null;
        for (int i = 0, size = lines.size(); i < size; ++i) {
            final Component line = lines.get(i);
            final Component copy = ParsedText.of(line, registries);
            if (copy == null) {
                return null;
            }
            if (copy != line && copies == null) {
                copies = new ArrayList<>(size);
                copies.addAll(lines.subList(0, i));
            }
            if (copies != null) {
                copies.add(copy);
            }
        }
        return copies == null ? lore : new ItemLore(List.copyOf(copies));
    }

    private static boolean comesBackEqual(final ItemEnchantments enchantments) {
        for (final Object2IntMap.Entry<Holder<Enchantment>> entry : enchantments.entrySet()) {
            if (entry.getIntValue() < 1 || entry.getIntValue() > 255 || !(entry.getKey() instanceof Holder.Reference<Enchantment>)) {
                return false;
            }
        }
        return true;
    }

    private static boolean comesBackEqual(final ItemAttributeModifiers modifiers) {
        for (final ItemAttributeModifiers.Entry entry : modifiers.modifiers()) {
            if (!(entry.attribute() instanceof Holder.Reference<?>) || entry.display() instanceof ItemAttributeModifiers.Display.OverrideText) { // which has a text
                return false;
            }
        }
        return true;
    }

    private static boolean comesBackEqual(final PotionContents potion) {
        return potion.customEffects().isEmpty() && (potion.potion().isEmpty() || potion.potion().get() instanceof Holder.Reference<?>);
    }

    /** A tag with NaN is equal to nothing but itself, so an item with one must not share it with its copy. All others come back as they were. */
    private static boolean comesBackEqual(final CompoundTag tag, final int depth) {
        if (depth > MAX_DEPTH) {
            return false;
        }
        for (final String key : tag.keySet()) {
            if (!comesBackEqual(tag.get(key), depth)) {
                return false;
            }
        }
        return true;
    }

    private static boolean comesBackEqual(final Tag value, final int depth) {
        if (value instanceof final CompoundTag compound) {
            return comesBackEqual(compound, depth + 1);
        }
        if (value instanceof final ListTag list) {
            if (depth > MAX_DEPTH) {
                return false;
            }
            for (int i = 0, size = list.size(); i < size; ++i) { // its parts can be of different kinds
                if (!comesBackEqual(list.get(i), depth + 1)) {
                    return false;
                }
            }
            return true;
        }
        return !(value instanceof final NumericTag number) || !Double.isNaN(number.doubleValue());
    }

    // verify mode

    public static void check(final BlockEntity block, final BlockEntity copy, final BlockEntity paper, final HolderLookup.Provider registries) {
        final String difference = difference(copy, paper, registries);
        Verify.check("blockcopies", difference == null, () -> block.saveWithFullMetadata(registries) + ": " + difference);
    }

    static @Nullable String difference(final BlockEntity a, final BlockEntity b, final HolderLookup.Provider registries) {
        if (b == null || a.getClass() != b.getClass() || a.getBlockState() != b.getBlockState() || !a.getBlockPos().equals(b.getBlockPos()) || a.getLevel() != b.getLevel()) {
            return "the block";
        }
        if (!same(a.saveWithFullMetadata(registries), b.saveWithFullMetadata(registries))) {
            return "the NBT " + b.saveWithFullMetadata(registries);
        }
        if (a.components() != b.components() || !a.collectComponents().keySet().equals(b.collectComponents().keySet())) {
            return "the components";
        }
        if (!same(a.persistentDataContainer.getRaw(), b.persistentDataContainer.getRaw()) || !List.copyOf(a.persistentDataContainer.getRaw().keySet()).equals(List.copyOf(b.persistentDataContainer.getRaw().keySet()))) {
            return "the plugin data";
        }
        if (a instanceof final SignBlockEntity x) {
            final SignBlockEntity y = (SignBlockEntity) b;
            return same(x.getText(SignTextSlot.FRONT), y.getText(SignTextSlot.FRONT)) && same(x.getText(SignTextSlot.BACK), y.getText(SignTextSlot.BACK)) && x.isWaxed() == y.isWaxed()
                && x.allowOpFeatures == y.allowOpFeatures
                && Objects.equals(x.getPlayerWhoMayEdit(), y.getPlayerWhoMayEdit()) ? null : "the text";
        }
        final BaseContainerBlockEntity x = (BaseContainerBlockEntity) a;
        final BaseContainerBlockEntity y = (BaseContainerBlockEntity) b;
        if ((x.lockKey == LockCode.NO_LOCK) != (y.lockKey == LockCode.NO_LOCK) || !same(x.lockKey, y.lockKey)) {
            return "the lock";
        }
        if ((x.name == null) != (y.name == null) || x.name != null && !SameText.sameParsed(x.name, y.name)) {
            return "the name";
        }
        if (x.getContents().size() != y.getContents().size()) {
            return "the size";
        }
        for (int i = 0; i < x.getContents().size(); ++i) {
            final String difference = difference(x.getContents().get(i), y.getContents().get(i));
            if (difference != null) {
                return "item " + i + ": " + difference;
            }
        }
        if (x instanceof final RandomizableContainerBlockEntity c) {
            final RandomizableContainerBlockEntity d = (RandomizableContainerBlockEntity) y;
            if (c.getLootTable() != d.getLootTable() || c.getLootTableSeed() != d.getLootTableSeed()) {
                return "the loot table";
            }
        }
        if (x instanceof final HopperBlockEntity c && c.cooldownTime != ((HopperBlockEntity) y).cooldownTime) {
            return "the hopper";
        }
        if (x instanceof final AbstractFurnaceBlockEntity c) {
            final AbstractFurnaceBlockEntity d = (AbstractFurnaceBlockEntity) y;
            if (c.cookingTimer != d.cookingTimer || c.cookingTotalTime != d.cookingTotalTime || c.litTimeRemaining != d.litTimeRemaining
                || (int) LIT_TOTAL_TIME.get(c) != (int) LIT_TOTAL_TIME.get(d) || (float) SPEED_MULTIPLIER.get(c) != (float) SPEED_MULTIPLIER.get(d) || c.cookSpeedMultiplier != d.cookSpeedMultiplier || !c.recipesUsed.equals(d.recipesUsed)) {
                return "the furnace";
            }
        }
        return null;
    }

    /** Tags with NaN are not equal to their copies. */
    private static boolean same(final Object a, final Object b) {
        return a.equals(b) || a.toString().contains("NaN") && a.toString().replaceAll("@\\p{XDigit}+", "").equals(b.toString().replaceAll("@\\p{XDigit}+", ""));
    }

    private static @Nullable String difference(final ItemStack a, final ItemStack b) {
        if ((a == ItemStack.EMPTY) != (b == ItemStack.EMPTY) || a.getItem() != b.getItem() || a.getCount() != b.getCount() || a.getPopTime() != b.getPopTime()) {
            return "the item";
        }
        final Map<DataComponentType<?>, Object> x = new java.util.HashMap<>(a.getComponentsPatch().map);
        final Map<DataComponentType<?>, Object> y = new java.util.HashMap<>(b.getComponentsPatch().map);
        if (!same(x, y) || x.equals(y) && !a.getComponents().equals(b.getComponents())) {
            return "the components " + x + " instead of " + y;
        }
        for (final DataComponentType<Component> type : List.of(DataComponents.CUSTOM_NAME, DataComponents.ITEM_NAME)) {
            if (x.get(type) != null && x.get(type) != Removed.INSTANCE && !SameText.sameParsed(a.get(type), b.get(type))) {
                return "the name";
            }
        }
        if (x.get(DataComponents.LORE) != null && x.get(DataComponents.LORE) != Removed.INSTANCE) {
            final ItemLore c = a.get(DataComponents.LORE);
            final ItemLore d = b.get(DataComponents.LORE);
            for (int i = 0; i < c.lines().size(); ++i) {
                if (!SameText.sameParsed(c.lines().get(i), d.lines().get(i)) || !SameText.sameParsed(c.styledLines().get(i), d.styledLines().get(i))) {
                    return "the lore";
                }
            }
        }
        return null;
    }

    private static boolean same(final SignText a, final SignText b) {
        for (int i = 0; i < SignText.LINES; ++i) {
            if (!SameText.sameParsed(a.getMessages(false).get(i), b.getMessages(false).get(i)) || !SameText.sameParsed(a.getMessages(true).get(i), b.getMessages(true).get(i))) {
                return false;
            }
        }
        return a.getColor() == b.getColor() && a.hasGlowingText() == b.hasGlowingText() && (a.getMessages(false) == a.getMessages(true)) == (b.getMessages(false) == b.getMessages(true));
    }
}
