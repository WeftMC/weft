package weft.player;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.HashedPatchMap;
import net.minecraft.network.HashedStack;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.PlayerEquipment;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerListener;
import net.minecraft.world.inventory.ContainerSynchronizer;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.RemoteSlot;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.saveddata.maps.MapId;
import org.bukkit.craftbukkit.inventory.CraftItemStack;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Two players to whom the same happens. One has marks per slot, the other has an inventory of a plugin's class, which is looked at like in Paper. */
class BaggageTest {

    @BeforeAll
    static void bootstrap() throws Exception {
        weft.net.RandomItems.registries(); // since 26.1 an item knows what it is made of only when the data has been loaded
    }

    private static ItemStack make(final int kind, final int count) {
        final ItemStack stack = switch (kind) {
            case 0 -> ItemStack.EMPTY;
            case 1 -> new ItemStack(Items.AIR, count);
            case 2 -> new ItemStack(Items.DIAMOND_CHESTPLATE);
            case 3 -> new ItemStack(Items.DIAMOND_SWORD);
            case 4 -> new ItemStack(Items.TURTLE_HELMET);
            case 5 -> new ItemStack(Items.COMPASS, count);
            case 6 -> new ItemStack(Items.PAPER, count);
            case 7 -> new ItemStack(Items.ENDER_PEARL, Math.min(count, 16));
            default -> new ItemStack(Items.GOLDEN_APPLE, count);
        };
        if (kind == 6) {
            stack.set(DataComponents.MAP_ID, new MapId(count));
        }
        if (kind == 3 || kind == 9) {
            stack.set(DataComponents.CUSTOM_NAME, Component.literal("name " + count)); // can be changed in place
        }
        return stack;
    }

    private static String text(final ItemStack stack) {
        return stack.isEmpty() ? "-" : stack + " " + stack.getComponentsPatch();
    }

    /** Of the inventory: 36 of its own, armor, the other hand, body and saddle. */
    private static final int SLOTS = 43;
    /** What the client sends of an item that it has moved. */
    private static final HashedPatchMap.HashGenerator HASHES = component -> component.toString().hashCode();

    /** One of the two players. */
    private static final class World implements ContainerListener, ContainerSynchronizer {
        final ServerPlayer player = Mockito.mock(ServerPlayer.class, Mockito.withSettings().stubOnly()); // a record of the calls would grow with every tick
        final PlayerEquipment equipment = new PlayerEquipment(this.player);
        final Inventory inventory;
        final InventoryMenu menu;
        final List<ItemStack> kept = new ArrayList<>(); // by plugins
        final List<String> log = new ArrayList<>();
        final Random listener = new Random(5L);

        World(final boolean ofPlugin) {
            this.inventory = ofPlugin ? new Inventory(this.player, this.equipment) { } : new Inventory(this.player, this.equipment);
            Mockito.when(this.player.getInventory()).thenReturn(this.inventory);
            this.menu = new InventoryMenu(this.inventory, true, this.player);
            this.menu.addSlotListener(this);
            this.menu.setSynchronizer(this);
        }

        @Override
        public void slotChanged(final AbstractContainerMenu menu, final int slot, final ItemStack stack) {
            throw new AssertionError();
        }

        @Override
        public void slotChanged(final AbstractContainerMenu menu, final int slot, final ItemStack old, final ItemStack stack) {
            this.log.add("event " + slot + " " + text(old) + " -> " + text(stack));
            if (this.listener.nextInt(12) == 0) { // it changes another slot, before or after this one, or the same
                final int other = this.listener.nextInt(46);
                switch (this.listener.nextInt(3)) {
                    case 0 -> this.menu.getSlot(other).set(make(this.listener.nextInt(10), 1 + this.listener.nextInt(60)));
                    case 1 -> this.menu.getSlot(other).getItem().shrink(1);
                    default -> this.menu.setRemoteSlot(other, make(8, 3));
                }
            }
            if (this.listener.nextInt(60) == 0) {
                this.menu.broadcastChanges();
            }
        }

        @Override
        public void dataChanged(final AbstractContainerMenu menu, final int slot, final int value) {
        }

        @Override
        public void sendInitialData(final AbstractContainerMenu menu, final List<ItemStack> items, final ItemStack carried, final int[] data) {
            this.log.add("all " + items.stream().map(BaggageTest::text).toList());
        }

        @Override
        public void sendSlotChange(final AbstractContainerMenu menu, final int slot, final ItemStack stack) {
            this.log.add("send " + slot + " " + text(stack));
        }

        @Override
        public void sendCarriedChange(final AbstractContainerMenu menu, final ItemStack stack) {
            this.log.add("carried " + text(stack));
        }

        @Override
        public void sendDataChange(final AbstractContainerMenu menu, final int id, final int value) {
        }

        @Override
        public RemoteSlot createSlot() {
            return new RemoteSlot.Synchronized(HASHES);
        }

        void tick() {
            this.equipment.tick(this.player); // from LivingEntity
            this.inventory.tick(); // from Player
            this.menu.broadcastChanges();
        }

        private void change(final ItemStack stack, final Random random) {
            if (stack == ItemStack.EMPTY) {
                return;
            }
            switch (random.nextInt(9)) {
                case 0 -> stack.setCount(random.nextInt(65));
                case 1 -> stack.shrink(1);
                case 2 -> stack.setDamageValue(random.nextInt(50));
                case 3 -> stack.set(DataComponents.CUSTOM_NAME, Component.literal("n" + random.nextInt(4)));
                case 4 -> stack.remove(DataComponents.CUSTOM_NAME);
                case 5 -> stack.setPopTime(random.nextInt(4));
                case 6 -> stack.setItem(random.nextBoolean() ? Items.COMPASS : Items.APPLE);
                case 7 -> CraftItemStack.asBukkitMirror(stack).setAmount(1 + random.nextInt(20));
                default -> {
                    if (stack.get(DataComponents.CUSTOM_NAME) instanceof final MutableComponent name) {
                        name.append("+"); // nobody hears that
                    }
                }
            }
        }

        void step(final Random random) {
            final int slot = random.nextInt(SLOTS);
            switch (random.nextInt(16)) {
                case 0, 1 -> this.inventory.setItem(slot, make(random.nextInt(10), 1 + random.nextInt(64)));
                case 2 -> {
                    if (this.kept.size() < 30) {
                        this.kept.add(this.inventory.getItem(slot));
                    } else {
                        this.kept.set(random.nextInt(30), this.inventory.getItem(slot));
                    }
                }
                case 3, 4 -> {
                    if (!this.kept.isEmpty()) {
                        this.change(this.kept.get(random.nextInt(this.kept.size())), random);
                    }
                }
                case 5, 6, 7 -> this.change(this.inventory.getItem(slot), random);
                case 8 -> { // one stack in two slots
                    if (random.nextInt(4) == 0) {
                        this.inventory.setItem(slot, this.inventory.getItem(random.nextInt(SLOTS)));
                    }
                }
                case 9 -> {
                    final int other = random.nextInt(SLOTS);
                    final ItemStack stack = this.inventory.getItem(slot);
                    this.inventory.setItem(slot, this.inventory.getItem(other));
                    this.inventory.setItem(other, stack);
                }
                case 10 -> { // what the client believes to have
                    final int at = random.nextInt(46);
                    switch (random.nextInt(3)) {
                        case 0 -> this.menu.setRemoteSlotUnsafe(at, HashedStack.create(make(random.nextInt(10), 1 + random.nextInt(5)), HASHES));
                        case 1 -> this.menu.setRemoteSlotUnsafe(at, HashedStack.create(this.menu.getSlot(at).getItem(), HASHES)); // it is right
                        default -> {
                            final ItemStack stack = this.menu.getSlot(at).getItem();
                            final ItemStack same = stack.copy();
                            if (stack.get(DataComponents.CUSTOM_NAME) instanceof final Component name) {
                                same.set(DataComponents.CUSTOM_NAME, name.copy());
                            }
                            this.menu.setRemoteSlot(at, same); // equal, but not the same objects
                        }
                    }
                }
                case 11 -> this.menu.getSlot(random.nextInt(5)).set(make(random.nextInt(10), 1 + random.nextInt(5)));
                case 12 -> {
                    if (random.nextInt(10) == 0) {
                        this.menu.sendAllDataToRemote();
                    } else if (random.nextInt(20) == 0) {
                        this.inventory.clearContent();
                    }
                }
                case 13 -> {
                    this.menu.suppressRemoteUpdates();
                    if (random.nextBoolean()) {
                        this.menu.broadcastChanges();
                    }
                    this.menu.resumeRemoteUpdates();
                }
                case 14 -> this.inventory.setSelectedSlot(random.nextInt(9));
                default -> this.inventory.removeItem(slot, 1 + random.nextInt(3));
            }
        }
    }

    /** The equipment and the main hand, compared the way {@code LivingEntity} and {@code Player} do it. */
    private static final class Compared {
        final ItemStack[] last = new ItemStack[EquipmentSlot.values().length];
        ItemStack hand = ItemStack.EMPTY;

        Compared() {
            java.util.Arrays.fill(this.last, ItemStack.EMPTY);
        }

        private static ItemStack get(final Inventory inventory, final EquipmentSlot slot) {
            return inventory.equipment.get(slot); // the one of a player gives the selected item for the main hand
        }

        int look(final Inventory inventory, final Inventory paper, final Random random) {
            final Baggage baggage = inventory.weft$baggage;
            int looked = 0;
            if (baggage.equipmentRests(inventory.getSelectedSlot())) {
                for (final EquipmentSlot slot : EquipmentSlot.VALUES) {
                    assertTrue(ItemStack.matches(this.last[slot.ordinal()], get(inventory, slot)), slot::toString);
                }
            } else if (!Baggage.SLOTS.on()) {
                boolean different = false;
                for (final EquipmentSlot slot : EquipmentSlot.VALUES) {
                    final ItemStack stack = get(inventory, slot);
                    if (!ItemStack.matches(this.last[slot.ordinal()], stack)) {
                        this.last[slot.ordinal()] = stack.copy();
                        different = true;
                    }
                }
                if (different) {
                    baggage.equipmentChanged();
                } else {
                    baggage.equipmentCompared(inventory);
                }
            } else {
                baggage.equipmentBegin();
                final java.util.Map<EquipmentSlot, ItemStack> map = new java.util.EnumMap<>(EquipmentSlot.class);
                for (final EquipmentSlot slot : EquipmentSlot.VALUES) {
                    final boolean rests = baggage.equipmentRests(inventory, slot);
                    final ItemStack stack = get(inventory, slot);
                    if (rests) {
                        assertTrue(ItemStack.matches(this.last[slot.ordinal()], stack), slot::toString);
                        continue;
                    }
                    ++looked;
                    if (!ItemStack.matches(this.last[slot.ordinal()], stack)) {
                        map.put(slot, stack);
                        if (random.nextInt(20) == 0) { // a listener
                            final EquipmentSlot other = EquipmentSlot.VALUES.get(random.nextInt(EquipmentSlot.VALUES.size()));
                            get(inventory, other).shrink(1);
                            get(paper, other).shrink(1);
                        }
                        if (random.nextInt(20) == 0) {
                            final int selected = random.nextInt(9);
                            inventory.setSelectedSlot(selected);
                            paper.setSelectedSlot(selected);
                        }
                        if (random.nextInt(20) == 0) { // gives him another item, and something that he calls asks for the equipment
                            final int at = random.nextInt(SLOTS);
                            inventory.setItem(at, make(8, 7));
                            paper.setItem(at, make(8, 7));
                            this.look(inventory, paper, random);
                        }
                    }
                }
                map.forEach((slot, stack) -> this.last[slot.ordinal()] = stack.copy()); // of what was there when it was compared
                if (random.nextInt(50) != 0) { // else it was an exception
                    baggage.equipmentDone();
                }
            }
            if (baggage.handRests(inventory.getSelectedSlot())) {
                assertTrue(ItemStack.matches(this.hand, inventory.getSelectedItem()));
            } else if (Baggage.SLOTS.on()) {
                baggage.handLook(inventory);
                this.hand = inventory.getSelectedItem().copy();
            } else if (ItemStack.matches(this.hand, inventory.getSelectedItem())) {
                baggage.handCompared(inventory);
            } else {
                this.hand = inventory.getSelectedItem().copy();
                baggage.handChanged();
            }
            return looked;
        }
    }

    private static void checkFacts(final Inventory inventory) {
        int occupied = 0;
        int full = 0;
        boolean map = false;
        boolean helmet = false;
        boolean compass = false;
        for (int slot = 0; slot < SLOTS; ++slot) {
            final ItemStack stack = inventory.getItem(slot);
            if (!stack.isEmpty()) {
                ++occupied;
                full += stack.getCount() >= stack.getMaxStackSize() ? 1 : 0;
                map |= stack.has(DataComponents.MAP_ID);
                helmet |= stack.is(Items.TURTLE_HELMET);
                compass |= stack.is(Items.COMPASS) || stack.getPopTime() > 0;
            }
        }
        final Baggage baggage = inventory.weft$baggage;
        assertEquals(occupied, baggage.count(inventory, Baggage.OCCUPIED));
        assertEquals(full, baggage.count(inventory, Baggage.FULL));
        assertEquals(map, Baggage.mayHave(inventory, Baggage.MAP));
        assertEquals(helmet, Baggage.mayHave(inventory, Baggage.TURTLE_HELMET));
        assertEquals(compass, Baggage.mayHave(inventory, Baggage.TICKED));
    }

    /** With {@code -Dweft.ab=baggage.slots} the tests change the side like an A/B test does. */
    private static void side(final boolean on) throws ReflectiveOperationException {
        final java.lang.reflect.Field side = weft.AbTest.class.getDeclaredField("on");
        side.setAccessible(true);
        side.setInt(null, on ? -1 : 0);
    }

    @Test
    void sameEventsAndPacketsAsPaper() throws ReflectiveOperationException {
        assumeTrue(Baggage.SWITCH.on());
        int lines = 0;
        for (int seed = 0; seed < 60; ++seed) {
            final World marked = new World(false);
            final World paper = new World(true);
            assertFalse(marked.inventory.weft$baggage == null);
            assertTrue(paper.inventory.weft$baggage == null);
            final Compared compared = new Compared();
            final Random other = new Random(seed);
            for (int tick = 0; tick < 1_000; ++tick) {
                final long steps = seed * 100_003L + tick;
                if (tick % 3 == 0) {
                    side(other.nextBoolean());
                }
                for (final World world : List.of(marked, paper)) {
                    final Random random = new Random(steps);
                    for (int left = random.nextInt(4); left > 0; --left) {
                        world.step(random);
                    }
                    world.tick();
                }
                final String when = "seed " + seed + " tick " + tick;
                assertEquals(paper.log, marked.log, when);
                lines += paper.log.size();
                paper.log.clear();
                marked.log.clear();
                for (int slot = 0; slot < 46; ++slot) {
                    final ItemStack stack = marked.menu.getSlot(slot).getItem();
                    assertTrue(ItemStack.matches(paper.menu.getSlot(slot).getItem(), stack), when);
                    assertEquals(paper.menu.getSlot(slot).getItem().getPopTime(), stack.getPopTime(), when);
                }
                checkFacts(marked.inventory);
                compared.look(marked.inventory, paper.inventory, other);
            }
        }
        side(true);
        assertTrue(lines > 50_000, lines + " lines");
    }

    private static int touched(final World world) {
        int touched = 0;
        final Baggage baggage = world.inventory.weft$baggage;
        for (int i = baggage.nextTouched(0); i < Baggage.IN_MENU; i = baggage.nextTouched(i + 1)) {
            ++touched;
        }
        return touched;
    }

    /** What a hit costs: the slots of the armor and nothing else, once because they have changed and once more because the client has got something new. */
    @Test
    void onlyWhatWasTouchedIsLookedAt() {
        assumeTrue(Baggage.SLOTS.on());
        final World world = new World(false);
        final Inventory inventory = world.inventory;
        for (int i = 0; i < 4; ++i) {
            inventory.setItem(36 + i, new ItemStack(Items.DIAMOND_CHESTPLATE));
        }
        for (int i = 0; i < 20; ++i) {
            inventory.setItem(i, new ItemStack(Items.GOLDEN_APPLE, 5));
        }
        final Compared compared = new Compared();
        final Random never = new Random() {
            @Override
            public int nextInt(final int bound) {
                return 1;
            }
        };
        for (int i = 0; i < 3; ++i) {
            world.menu.broadcastChanges();
            compared.look(inventory, inventory, never);
        }
        assertEquals(0, touched(world));
        assertTrue(world.menu.lastSlots.get(8).is(Items.DIAMOND_CHESTPLATE));
        for (int i = 0; i < 4; ++i) {
            inventory.getItem(36 + i).setDamageValue(7);
        }
        assertEquals(4, touched(world));
        assertEquals(4, compared.look(inventory, inventory, never));
        assertEquals(0, compared.look(inventory, inventory, never));
        world.menu.broadcastChanges();
        assertEquals(4, touched(world));
        world.menu.broadcastChanges();
        assertEquals(0, touched(world));
        inventory.getItem(3).shrink(1);
        assertEquals(1, touched(world));
        assertEquals(0, compared.look(inventory, inventory, never)); // not in his hand
        inventory.setSelectedSlot(3);
        assertEquals(1, compared.look(inventory, inventory, never));
        // who has left the slot says nothing about it any more
        final ItemStack dropped = inventory.getItem(4);
        inventory.setItem(4, ItemStack.EMPTY);
        world.menu.broadcastChanges();
        world.menu.broadcastChanges();
        assertEquals(0, touched(world));
        dropped.shrink(1);
        assertEquals(0, touched(world));
    }

    /** A listener for the first piece gives him another one, and something that he calls asks for the equipment. The copy that is kept in the end is the one of the first piece. */
    @Test
    void equipmentAskedForWithinAListenerIsLookedAtAgain() {
        assumeTrue(Baggage.SLOTS.on());
        final Inventory inventory = new World(false).inventory;
        final Baggage baggage = inventory.weft$baggage;
        for (int i = 0; i < 2; ++i) {
            baggage.equipmentBegin();
            for (final EquipmentSlot slot : EquipmentSlot.VALUES) {
                baggage.equipmentRests(inventory, slot);
            }
            baggage.equipmentDone();
        }
        assertTrue(baggage.equipmentRests(inventory.getSelectedSlot()));
        inventory.setItem(Inventory.SLOT_OFFHAND, new ItemStack(Items.APPLE));
        baggage.equipmentBegin();
        assertFalse(baggage.equipmentRests(inventory, EquipmentSlot.OFFHAND)); // the apple is going to be the copy
        inventory.setItem(Inventory.SLOT_OFFHAND, new ItemStack(Items.PAPER));
        baggage.equipmentBegin();
        assertFalse(baggage.equipmentRests(inventory, EquipmentSlot.OFFHAND));
        baggage.equipmentDone();
        baggage.equipmentDone();
        assertFalse(baggage.equipmentRests(inventory.getSelectedSlot()));
        baggage.equipmentBegin();
        assertFalse(baggage.equipmentRests(inventory, EquipmentSlot.OFFHAND));
    }

    /** Two listeners in one comparison, for two pieces, and each calls something that asks for the equipment. The second one too has to look at the piece that is being compared. */
    @Test
    void theSecondLookWithinOneComparisonSeesAllAgain() {
        assumeTrue(Baggage.SLOTS.on());
        final World world = new World(false);
        final Inventory inventory = world.inventory;
        final Baggage baggage = inventory.weft$baggage;
        for (int i = 0; i < 2; ++i) {
            this.lookAtAll(baggage, inventory);
        }
        inventory.setItem(Inventory.SLOT_OFFHAND, new ItemStack(Items.APPLE));
        inventory.setItem(EquipmentSlot.HEAD.getIndex(Inventory.INVENTORY_SIZE), new ItemStack(Items.DIAMOND_HELMET));
        baggage.equipmentBegin();
        assertFalse(baggage.equipmentRests(inventory, EquipmentSlot.OFFHAND));
        this.lookAtAll(baggage, inventory); // the listener for the apple
        assertFalse(baggage.equipmentRests(inventory, EquipmentSlot.HEAD));
        baggage.equipmentBegin(); // the listener for the helmet: nobody has kept a copy of it yet
        assertFalse(baggage.equipmentRests(inventory, EquipmentSlot.HEAD));
        baggage.equipmentDone();
        baggage.equipmentDone();
        assertFalse(baggage.equipmentRests(inventory.getSelectedSlot()));
        this.lookAtAll(baggage, inventory);
        assertTrue(baggage.equipmentRests(inventory.getSelectedSlot()));
        baggage.equipmentBegin(); // ends with an exception
        world.inventory.tick();
        assertFalse(baggage.equipmentRests(inventory.getSelectedSlot()));
        this.lookAtAll(baggage, inventory);
        assertTrue(baggage.equipmentRests(inventory.getSelectedSlot()));
    }

    private void lookAtAll(final Baggage baggage, final Inventory inventory) {
        baggage.equipmentBegin();
        for (final EquipmentSlot slot : EquipmentSlot.VALUES) {
            baggage.equipmentRests(inventory, slot);
        }
        baggage.equipmentDone();
    }

    /** While the marks were not used, the copies of the main hand became those of another slot. */
    @Test
    void afterTheOtherSideOfAnAbTestTheHandIsLookedAt() throws ReflectiveOperationException {
        assumeTrue(weft.Weft.AB);
        final World world = new World(false);
        final Inventory inventory = world.inventory;
        inventory.setItem(0, new ItemStack(Items.APPLE));
        inventory.setItem(1, new ItemStack(Items.DIAMOND_SWORD));
        final Compared compared = new Compared();
        final Random never = new Random() {
            @Override
            public int nextInt(final int bound) {
                return 1;
            }
        };
        side(true);
        compared.look(inventory, inventory, never);
        compared.look(inventory, inventory, never);
        side(false);
        inventory.setSelectedSlot(1);
        compared.look(inventory, inventory, never);
        side(true);
        inventory.setSelectedSlot(0);
        compared.look(inventory, inventory, never);
        assertTrue(compared.hand.is(Items.APPLE));
        assertTrue(compared.last[EquipmentSlot.MAINHAND.ordinal()].is(Items.APPLE));
    }

    /** A plugin puts a slot of its own into the menu, or shows another item there. */
    @Test
    void strangeMenuIsComparedLikeInPaper() {
        assumeTrue(Baggage.SWITCH.on());
        final World world = new World(false);
        final Baggage baggage = world.inventory.weft$baggage;
        assertTrue(baggage.knows(world.menu, world.inventory));
        final Slot usual = world.menu.slots.get(12);
        world.menu.slots.set(12, new Slot(world.inventory, 13, 0, 0, Slot.Section.INVENTORY));
        assertFalse(baggage.knows(world.menu, world.inventory));
        world.log.clear();
        world.inventory.setItem(13, new ItemStack(Items.APPLE));
        world.menu.broadcastChanges();
        assertEquals(4, world.log.size()); // an event and a packet for each of the two slots
        world.menu.slots.set(12, usual);
        assertTrue(baggage.knows(world.menu, world.inventory));
        world.log.clear();
        world.menu.broadcastChanges();
        assertEquals(2, world.log.size());
        world.menu.lastSlots = NonNullList.withSize(46, ItemStack.EMPTY);
        assertFalse(baggage.knows(world.menu, world.inventory));
    }
}
