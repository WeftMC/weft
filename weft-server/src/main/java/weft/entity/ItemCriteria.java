package weft.entity;

import it.unimi.dsi.fastutil.objects.Reference2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.ReferenceOpenHashSet;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;
import net.minecraft.advancements.triggers.InventoryChangeTrigger;
import net.minecraft.advancements.predicates.ItemPredicate;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.server.PlayerAdvancements;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import weft.Switch;
import weft.Verify;
import weft.net.RegistryCache;

/**
 * Which advancement criteria a change of an item in an inventory can fulfil at all. Nearly every recipe has a criterion
 * for having one certain item, and Paper asks all of them, more than a thousand, for every change of a slot. All players
 * have the same criteria, so one table is enough for the whole server. {@link Listeners} belong to the area of their player.
 */
public final class ItemCriteria {

    public static final Switch SWITCH = Switch.of("itemcriteria", true);
    /** For a criterion with several items: looks for one after the other and stops at the first that is missing, instead of asking all of them about every slot. */
    public static final Switch SEVERAL = Switch.of("itemcriteria.several", true);

    /** The last one made. It is replaced by a larger copy if a player has criteria that are not in it, so whoever has one can read it. */
    private static volatile Table table = new Table(-1);

    private ItemCriteria() {
    }

    /** Not changed any more once others can see it. */
    private static final class Table {

        /** {@link RegistryCache#version}: the items of a tag. */
        private final int registries;
        /** The criteria that need exactly one kind of item, by this item. */
        private final Reference2ObjectOpenHashMap<Item, List<InventoryChangeTrigger.TriggerInstance>> byItem = new Reference2ObjectOpenHashMap<>();
        /** One predicate that names no item. */
        private final List<InventoryChangeTrigger.TriggerInstance> anyItem = new ArrayList<>();
        /** All others. They may match without looking at the changed item. */
        private final List<InventoryChangeTrigger.TriggerInstance> always = new ArrayList<>();
        private final ReferenceOpenHashSet<InventoryChangeTrigger.TriggerInstance> known = new ReferenceOpenHashSet<>();

        private Table(final int registries) {
            this.registries = registries;
        }

        private Table copy() {
            final Table copy = new Table(this.registries);
            this.byItem.reference2ObjectEntrySet().fastForEach(entry -> copy.byItem.put(entry.getKey(), new ArrayList<>(entry.getValue())));
            copy.anyItem.addAll(this.anyItem);
            copy.always.addAll(this.always);
            copy.known.addAll(this.known);
            return copy;
        }

        private void index(final InventoryChangeTrigger.TriggerInstance instance) {
            if (!this.known.add(instance)) {
                return;
            }
            final List<ItemPredicate> predicates = instance.items();
            if (predicates.size() != 1) {
                this.always.add(instance);
                return;
            }
            final Optional<HolderSet<Item>> items = predicates.get(0).items();
            if (items.isEmpty()) {
                this.anyItem.add(instance);
                return;
            }
            final List<Holder<Item>> holders;
            try {
                holders = items.get().stream().toList();
            } catch (final IllegalStateException e) { // a tag without contents
                this.anyItem.add(instance);
                return;
            }
            for (final Holder<Item> holder : new HashSet<>(holders)) {
                this.byItem.computeIfAbsent(holder.value(), item -> new ArrayList<>(2)).add(instance);
            }
        }
    }

    /** A table with all of these criteria. */
    private static synchronized Table tableFor(final int registries, final Listeners listeners) {
        Table table = ItemCriteria.table;
        boolean own = false;
        if (table.registries != registries) {
            table = new Table(registries);
            own = true;
        }
        for (final InventoryChangeTrigger.TriggerInstance instance : listeners.values()) {
            if (!table.known.contains(instance)) {
                if (!own) {
                    table = table.copy();
                    own = true;
                }
                table.index(instance);
            }
        }
        if (own) {
            ItemCriteria.table = table;
        }
        return table;
    }

    /** The criteria that a player still has to fulfil: the map that {@code PlayerAdvancements} has for {@link InventoryChangeTrigger}. */
    public static final class Listeners extends HashMap<PlayerAdvancements.TriggerInstanceKey, InventoryChangeTrigger.TriggerInstance> {

        /** Which advancement each of them belongs to. Null: has to be built again. */
        private Reference2ObjectOpenHashMap<InventoryChangeTrigger.TriggerInstance, PlayerAdvancements.TriggerInstanceKey> byInstance;
        /** Has everything that is in {@link #byInstance}. */
        private Table table;

        @Override
        public InventoryChangeTrigger.TriggerInstance put(final PlayerAdvancements.TriggerInstanceKey key, final InventoryChangeTrigger.TriggerInstance instance) {
            this.byInstance = null;
            return super.put(key, instance);
        }

        @Override
        public InventoryChangeTrigger.TriggerInstance remove(final Object key) {
            final InventoryChangeTrigger.TriggerInstance removed = super.remove(key);
            if (removed != null && this.byInstance != null) {
                this.byInstance.remove(removed);
            }
            return removed;
        }

        @Override
        public void clear() {
            this.byInstance = null;
            super.clear();
        }

        private boolean build() {
            final int registries = RegistryCache.version();
            if (this.byInstance != null && this.table.registries == registries && this.byInstance.size() == this.size()) { // the sizes: Paper only calls the methods above, a plugin could take others
                return true;
            }
            this.table = tableFor(registries, this);
            this.byInstance = new Reference2ObjectOpenHashMap<>(this.size());
            for (final Map.Entry<PlayerAdvancements.TriggerInstanceKey, InventoryChangeTrigger.TriggerInstance> entry : this.entrySet()) {
                this.byInstance.put(entry.getValue(), entry.getKey());
            }
            if (this.byInstance.size() != this.size()) { // two advancements share an object
                this.byInstance = null;
                return false;
            }
            return true;
        }

        /**
         * Those that may match, in any order.
         *
         * @return null if all of them have to be asked
         */
        public List<InventoryChangeTrigger.TriggerInstance> candidates(final ItemStack stack) {
            if (!this.build()) {
                return null;
            }
            List<InventoryChangeTrigger.TriggerInstance> candidates = this.collect(this.table.always, List.of());
            if (!stack.isEmpty()) {
                candidates = this.collect(this.table.anyItem, candidates);
                candidates = this.collect(this.table.byItem.getOrDefault(stack.getItem(), List.of()), candidates);
            }
            return candidates;
        }

        private List<InventoryChangeTrigger.TriggerInstance> collect(final List<InventoryChangeTrigger.TriggerInstance> from, List<InventoryChangeTrigger.TriggerInstance> to) {
            for (int i = 0, len = from.size(); i < len; ++i) {
                final InventoryChangeTrigger.TriggerInstance instance = from.get(i);
                if (this.byInstance.containsKey(instance)) { // the player has not fulfilled it yet
                    if (to.isEmpty()) {
                        to = new ArrayList<>();
                    }
                    to.add(instance);
                }
            }
            return to;
        }

        /** Those of the candidates that do match, in the order in which all of them would be asked. */
        public List<Map.Entry<PlayerAdvancements.TriggerInstanceKey, InventoryChangeTrigger.TriggerInstance>> matching(
            final List<InventoryChangeTrigger.TriggerInstance> candidates, final Predicate<InventoryChangeTrigger.TriggerInstance> test
        ) {
            final List<Map.Entry<PlayerAdvancements.TriggerInstanceKey, InventoryChangeTrigger.TriggerInstance>> matching = new ArrayList<>(candidates.size());
            for (final InventoryChangeTrigger.TriggerInstance instance : candidates) {
                if (test.test(instance)) {
                    matching.add(Map.entry(this.byInstance.get(instance), instance));
                }
            }
            if (matching.size() > 1) {
                final ReferenceOpenHashSet<InventoryChangeTrigger.TriggerInstance> found = new ReferenceOpenHashSet<>(matching.size());
                for (final Map.Entry<PlayerAdvancements.TriggerInstanceKey, InventoryChangeTrigger.TriggerInstance> entry : matching) {
                    found.add(entry.getValue());
                }
                matching.clear();
                for (final Map.Entry<PlayerAdvancements.TriggerInstanceKey, InventoryChangeTrigger.TriggerInstance> entry : this.entrySet()) {
                    if (found.contains(entry.getValue())) {
                        matching.add(entry);
                    }
                }
            }
            return matching;
        }

        /** Verify mode: whether asking all of them gives the same ones. */
        public void verify(
            final List<Map.Entry<PlayerAdvancements.TriggerInstanceKey, InventoryChangeTrigger.TriggerInstance>> found, final Predicate<InventoryChangeTrigger.TriggerInstance> test
        ) {
            final List<Object> expected = new ArrayList<>();
            for (final Map.Entry<PlayerAdvancements.TriggerInstanceKey, InventoryChangeTrigger.TriggerInstance> entry : this.entrySet()) {
                if (test.test(entry.getValue())) {
                    expected.add(entry);
                }
            }
            Verify.check(expected.isEmpty() ? "itemcriteria.none" : "itemcriteria.some", expected.equals(found), () -> found + " instead of " + expected);
        }
    }
}
