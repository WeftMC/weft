package weft.world;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ca.spottedleaf.moonrise.patches.block_counting.BlockCountingEntry;
import java.util.List;
import java.util.SplittableRandom;
import java.util.function.Predicate;
import java.util.stream.IntStream;
import net.minecraft.SharedConstants;
import net.minecraft.core.IdMap;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.Bootstrap;
import net.minecraft.util.SimpleBitStorage;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.Palette;
import net.minecraft.world.level.chunk.PaletteResize;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Random storages, counted here and with the lists of Paper. */
class BlockCountsTest {

    /** A state per number of a palette, every third one ticks by chance. */
    private static BlockState[] states;

    @BeforeAll
    static void start() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        final List<BlockState> all = IntStream.range(0, Block.BLOCK_STATE_REGISTRY.size()).mapToObj(Block.BLOCK_STATE_REGISTRY::byId).toList();
        final List<BlockState> ticking = all.stream().filter(BlockState::isRandomlyTicking).limit(86).toList();
        final List<BlockState> quiet = all.stream().filter(state -> !state.isRandomlyTicking()).limit(256).toList();
        states = IntStream.range(0, 256).mapToObj(i -> i % 3 == 0 ? ticking.get(i / 3) : quiet.get(i)).toArray(BlockState[]::new);
    }

    @Test
    void sameNumbersPlacesAndOrderAsTheLists() {
        org.junit.jupiter.api.Assumptions.assumeTrue(weft.Switch.of("load.counts", true).on()); // with -Dweft.all=false there is nothing to see
        int ticking = 0;
        final SplittableRandom random = new SplittableRandom(11L);
        for (int round = 0; round < 4_000; ++round) {
            final int bits = 1 + random.nextInt(8);
            final int kinds = 1 + random.nextInt(1 << bits);
            final int run = 1 + random.nextInt(random.nextBoolean() ? 3 : 200);
            final int[] values = new int[4096];
            for (int i = 0; i < values.length; ++i) {
                values[i] = i > 0 && random.nextInt(run) != 0 ? values[i - 1] : random.nextInt(kinds);
            }
            final SimpleBitStorage storage = new SimpleBitStorage(bits, values.length, values);
            if (random.nextBoolean() && 64 % bits != 0) { // bits that belong to no number say nothing
                final long[] words = storage.getRaw();
                for (int i = 0; i < words.length; ++i) {
                    words[i] |= random.nextLong() << 64 / bits * bits;
                }
            }
            final BlockCounts counts = BlockCounts.of(storage);
            final Palette<BlockState> palette = new Palette<>() { // every id is a state of its own, some of them tick by chance
                @Override
                public int idFor(final BlockState value, final PaletteResize<BlockState> resizeHandler) {
                    throw new UnsupportedOperationException();
                }

                @Override
                public boolean maybeHas(final Predicate<BlockState> predicate) {
                    throw new UnsupportedOperationException();
                }

                @Override
                public BlockState valueFor(final int index) {
                    return states[index];
                }

                @Override
                public void read(final FriendlyByteBuf buffer, final IdMap<BlockState> globalMap) {
                }

                @Override
                public void write(final FriendlyByteBuf buffer, final IdMap<BlockState> globalMap) {
                }

                @Override
                public int getSerializedSize(final IdMap<BlockState> globalMap) {
                    return 0;
                }

                @Override
                public int getSize() {
                    return kinds;
                }

                @Override
                public Palette<BlockState> copy() {
                    return this;
                }
            };
            final List<BlockCountingEntry> paper = storage.moonrise$countBlocks(palette);
            assertEquals(paper.size(), counts.known());
            for (int i = 0; i < counts.known(); ++i) { // the order decides which block a random number means later
                final int id = counts.id(i);
                assertSame(paper.get(i).state, states[id]);
                assertEquals(paper.get(i).count, counts.count(id));
                if (states[id].isRandomlyTicking()) {
                    assertArrayEquals(paper.get(i).coords.toShortArray(), counts.places(id));
                    ++ticking;
                }
            }
        }
        assertTrue(ticking > 1_000);
    }
}
