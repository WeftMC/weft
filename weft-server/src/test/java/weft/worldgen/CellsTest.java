package weft.worldgen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Random;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.Strategy;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.ticks.ProtoChunkTicks;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** The same changes in the cells and in a chunk of the game: the same blocks, counts, ticking lists and heights. */
class CellsTest {

    private static final LevelHeightAccessor HEIGHTS = LevelHeightAccessor.create(-32, 80);

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static ProtoChunk chunk(final boolean presets) {
        final LevelChunkSection[] sections = new LevelChunkSection[HEIGHTS.getSectionsCount()];
        final BlockState[] always = presets ? new BlockState[] {Blocks.STONE.defaultBlockState(), Blocks.DIAMOND_ORE.defaultBlockState(), Blocks.GOLD_ORE.defaultBlockState()} : null; // as Anti-Xray
        for (int i = 0; i < sections.length; ++i) {
            sections[i] = new LevelChunkSection(new PalettedContainer<>(Blocks.AIR.defaultBlockState(), Strategy.createForBlockStates(Block.BLOCK_STATE_REGISTRY), always), null);
        }
        return new ProtoChunk(new ChunkPos(3, -5), UpgradeData.EMPTY, sections, new ProtoChunkTicks<>(), new ProtoChunkTicks<>(), HEIGHTS, null, null);
    }

    private static void same(final ProtoChunk right, final ProtoChunk ours) {
        for (int i = 0; i < right.getSectionsCount(); ++i) {
            for (int j = 0; j < 4096; ++j) {
                assertSame(right.getSection(i).getStates().get(j), ours.getSection(i).getStates().get(j));
            }
            assertTrue(right.getSection(i).weft$sameCounts(ours.getSection(i)), "counts of section " + i);
        }
        for (final Heightmap.Types type : new Heightmap.Types[] {Heightmap.Types.WORLD_SURFACE_WG, Heightmap.Types.OCEAN_FLOOR_WG}) {
            org.junit.jupiter.api.Assertions.assertArrayEquals(right.getOrCreateHeightmapUnprimed(type).getRawData(), ours.getOrCreateHeightmapUnprimed(type).getRawData());
            for (int i = 0; i < 256; ++i) {
                assertEquals(right.getHeight(type, i & 15, i >> 4), ours.getHeight(type, i & 15, i >> 4));
            }
        }
    }

    /** Anti-Xray only changes sections whose palette has its blocks in it, and what is in the palette is what the packet begins with. */
    @Test
    void sectionsOfOneBlockForAntiXray() {
        for (final Block block : new Block[] {Blocks.AIR, Blocks.STONE, Blocks.END_STONE}) {
            final ProtoChunk right = chunk(true);
            final ProtoChunk ours = chunk(true);
            final Cells cells = Cells.take(ours, new States());
            assertTrue(cells.read());
            for (int i = 0; i < 4096; ++i) {
                right.setBlockState(new BlockPos(48 + (i & 15), i >> 8, -80 + (i >> 4 & 15)), block.defaultBlockState(), 0);
                cells.set(i & 15, i >> 8, i >> 4 & 15, cells.id(block.defaultBlockState()));
            }
            cells.write();
            cells.give();
            same(right, ours);
            final PalettedContainer.Data<BlockState> expected = right.getSection(2).getStates().data;
            final PalettedContainer.Data<BlockState> found = ours.getSection(2).getStates().data;
            assertEquals(expected.storage().getBits() == 0, found.storage().getBits() == 0, "one value for all, " + block);
            for (int i = 0; i < expected.palette().getSize(); ++i) {
                final BlockState state = expected.palette().valueFor(i);
                assertTrue(state.isAir() || found.palette().maybeHas(other -> other == state), state + " in the palette, " + block);
            }
        }
    }

    @Test
    void theSameAsInAChunk() {
        final Random random = new Random(3L + Long.getLong("weft.test.seed", 0L));
        final Block[] blocks = {Blocks.AIR, Blocks.STONE, Blocks.WATER, Blocks.LAVA, Blocks.GRASS_BLOCK, Blocks.CAVE_AIR, Blocks.ICE, Blocks.SHORT_GRASS, Blocks.OAK_FENCE, Blocks.DEEPSLATE, Blocks.DIAMOND_ORE};
        for (int n = 0; n < 40; ++n) {
            final ProtoChunk right = chunk(n % 3 == 0);
            final ProtoChunk ours = chunk(n % 3 == 0);
            final States states = new States();
            final int all = n % 5 == 0 ? 200 : blocks.length;
            for (int round = 0; round < 3; ++round) {
                final Cells cells = Cells.take(ours, states);
                assertTrue(cells.read());
                for (int i = random.nextInt(9000); i > 0; --i) {
                    final int x = random.nextInt(16);
                    final int z = random.nextInt(16);
                    final int y = random.nextInt(n % 2 == 0 ? 80 : 30) - 32;
                    final int which = random.nextInt(all);
                    final BlockState state = which < blocks.length ? blocks[which].defaultBlockState() : Block.stateById(which * 7);
                    for (int up = y; up <= (i % 16 == 0 ? Math.min(y + 40, 47) : y); ++up) { // single blocks and pieces of columns
                        right.setBlockState(new BlockPos(48 + x, up, -80 + z), state, 0);
                        cells.set(x, up, z, cells.id(state));
                    }
                    assertSame(state, cells.state(x, y, z));
                }
                cells.write();
                cells.give();
                same(right, ours);
            }
            for (int i = 0; i < 300; ++i) { // the containers go on as before
                final BlockPos pos = new BlockPos(48 + random.nextInt(16), random.nextInt(80) - 32, -80 + random.nextInt(16));
                final BlockState state = Block.stateById(random.nextInt(3000));
                right.setBlockState(pos, state, 0);
                ours.setBlockState(pos, state, 0);
            }
            same(right, ours);
        }
    }
}
