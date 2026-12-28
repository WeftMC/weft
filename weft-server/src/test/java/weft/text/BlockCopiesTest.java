package weft.text;

import java.util.List;
import java.util.SplittableRandom;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.entity.SignTextSlot;
import net.minecraft.world.level.block.state.BlockState;
import org.junit.jupiter.api.Test;
import weft.net.RandomItems;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** The copy behind {@code block.getState()} against the one that Paper makes: through NBT and back. */
class BlockCopiesTest {

    private static final BlockPos POS = new BlockPos(-5, 70, 12);
    private static final List<Block> BLOCKS = List.of(Blocks.CHEST, Blocks.TRAPPED_CHEST, Blocks.BARREL, Blocks.HOPPER, Blocks.DISPENSER, Blocks.DROPPER, Blocks.SHULKER_BOX, Blocks.FURNACE, Blocks.SMOKER,
        Blocks.BLAST_FURNACE, Blocks.OAK_SIGN, Blocks.OAK_WALL_SIGN, Blocks.OAK_HANGING_SIGN, Blocks.COPPER_CHEST.weathering().unaffected());

    private static Component line(final SplittableRandom random) {
        return random.nextInt(3) == 0 ? RandomItems.text(random) : ServerTextTest.text(random, random.nextInt(2));
    }

    private static SignText sign(final SplittableRandom random) {
        final List<Component> messages = new java.util.ArrayList<>();
        final List<Component> filtered = new java.util.ArrayList<>();
        final boolean isFiltered = random.nextInt(4) == 0;
        for (int i = 0; i < SignText.LINES; ++i) {
            messages.add(random.nextBoolean() ? Component.empty() : line(random));
            filtered.add(isFiltered ? line(random) : messages.get(i));
        }
        return new SignText(messages, filtered, DyeColor.byId(random.nextInt(16)), random.nextBoolean());
    }

    private static CompoundTag data(final SplittableRandom random) {
        final CompoundTag out = new CompoundTag();
        out.putString("plugin:a", RandomItems.word(random));
        out.putDouble("plugin:b", random.nextInt(5) == 0 ? Double.NaN : random.nextDouble());
        final ListTag mixed = new ListTag(); // possible since 1.21.5
        mixed.add(StringTag.valueOf("x"));
        mixed.add(new CompoundTag());
        out.put("plugin:c", mixed);
        out.putByteArray("plugin:d", new byte[] {1, 2, 3});
        return out;
    }

    private static BlockEntity block(final SplittableRandom random, final BlockState state) {
        final BlockEntity out = ((EntityBlock) state.getBlock()).newBlockEntity(POS, state);
        if (random.nextInt(4) == 0) {
            out.persistentDataContainer.putAll(data(random));
        }
        if (out instanceof final SignBlockEntity sign) {
            sign.setText(sign(random), SignTextSlot.FRONT);
            sign.setText(sign(random), SignTextSlot.BACK);
            sign.setWaxed(random.nextBoolean());
            return out;
        }
        final BaseContainerBlockEntity container = (BaseContainerBlockEntity) out;
        if (random.nextInt(4) == 0) {
            container.name = line(random);
        }
        final List<ItemStack> items = container.getContents();
        for (int i = 0; i < items.size(); ++i) {
            if (random.nextInt(4) == 0) {
                items.set(i, RandomItems.item(random, random.nextInt(BuiltInRegistries.ITEM.size()), 1));
            }
        }
        if (out instanceof final HopperBlockEntity hopper) {
            hopper.cooldownTime = random.nextInt(-1, 20);
        } else if (out instanceof final AbstractFurnaceBlockEntity furnace) {
            furnace.cookingTimer = random.nextInt(200);
            furnace.cookingTotalTime = random.nextInt(200);
            furnace.litTimeRemaining = random.nextInt(20_000);
            furnace.cookSpeedMultiplier = random.nextInt(4);
        }
        return out;
    }

    @Test
    void asPaperWritesAndReads() throws Exception {
        assumeTrue(BlockCopies.SWITCH.on());
        final RegistryAccess.Frozen registries = RandomItems.registries();
        final SplittableRandom random = new SplittableRandom(9L);
        int copied = 0;
        int failed = 0;
        for (int i = 0; i < 14_000; ++i) {
            final BlockState state = BLOCKS.get(i % BLOCKS.size()).defaultBlockState();
            final BlockEntity block = block(random, state);
            final BlockEntity copy = BlockCopies.of(block, POS, state, registries);
            if (copy == null) {
                continue; // Paper is asked
            }
            ++copied;
            final BlockEntity paper = BlockEntity.loadStatic(POS, state, block.saveWithFullMetadata(registries), registries);
            final String difference = BlockCopies.difference(copy, paper, registries);
            if (difference != null && failed++ < 5) {
                System.out.println(state + ": " + difference + "\n  of " + block.saveWithFullMetadata(registries));
            }
        }
        final int wrong = failed;
        final int count = copied;
        assertTrue(wrong == 0, () -> wrong + " of " + count + " are different");
        assertTrue(count > 7_000, () -> "only " + count);
    }

    /** What is not a plain container or sign goes Paper's way. */
    @Test
    void othersAreLeftToPaper() throws Exception {
        final RegistryAccess.Frozen registries = RandomItems.registries();
        for (final Block block : List.of(Blocks.BREWING_STAND, Blocks.LECTERN, Blocks.PLAYER_HEAD, Blocks.CRAFTER, Blocks.DECORATED_POT, Blocks.OAK_SHELF)) {
            final BlockState state = block.defaultBlockState();
            assertNull(BlockCopies.of(((EntityBlock) block).newBlockEntity(POS, state), POS, state, registries), block::toString);
        }
    }
}
