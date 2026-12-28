package weft.worldgen.ground;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.EnumSet;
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

/** {@link Heights} against what the height maps are for: the highest block of each kind. */
class HeightsTest {

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void theHighestBlocks() {
        org.junit.jupiter.api.Assumptions.assumeTrue(Heights.SWITCH.enabled()); // without it the game counts them
        final Random random = new Random(31L + Long.getLong("weft.test.seed", 0L));
        final Block[] blocks = {Blocks.STONE, Blocks.WATER, Blocks.CAVE_AIR, Blocks.OAK_LEAVES, Blocks.SHORT_GRASS, Blocks.LAVA, Blocks.VOID_AIR, Blocks.OAK_FENCE, Blocks.KELP, Blocks.SNOW, Blocks.POWDER_SNOW, Blocks.GLASS};
        for (int n = 0; n < 400; ++n) {
            final LevelHeightAccessor heights = LevelHeightAccessor.create(-64 + 16 * random.nextInt(6), 16 * (1 + random.nextInt(8)));
            final LevelChunkSection[] sections = new LevelChunkSection[heights.getSectionsCount()];
            for (int i = 0; i < sections.length; ++i) {
                sections[i] = new LevelChunkSection(new PalettedContainer<>(Blocks.AIR.defaultBlockState(), Strategy.createForBlockStates(Block.BLOCK_STATE_REGISTRY), null), null);
            }
            final ProtoChunk chunk = new ProtoChunk(new ChunkPos(random.nextInt(9) - 4, random.nextInt(9) - 4), UpgradeData.EMPTY, sections, new ProtoChunkTicks<>(), new ProtoChunkTicks<>(), heights, null, null);
            final int all = n % 4 == 0 ? 3000 : n % 4 == 1 ? 60 : 1 + random.nextInt(blocks.length); // up to the palette of all states
            final int most = random.nextInt(4) == 0 ? 6000 : random.nextInt(400);
            for (int i = random.nextInt(most + 1); i > 0; --i) {
                final int which = random.nextInt(all);
                final BlockState state = which < blocks.length ? blocks[which].defaultBlockState() : Block.stateById(which * 7);
                sections[random.nextInt(sections.length)].setBlockState(random.nextInt(16), random.nextInt(16), random.nextInt(16), state, false);
            }
            final EnumSet<Heightmap.Types> types = EnumSet.noneOf(Heightmap.Types.class);
            for (final Heightmap.Types type : Heightmap.Types.values()) {
                if (random.nextInt(3) != 0) {
                    types.add(type);
                }
            }
            if (types.isEmpty()) {
                types.add(Heightmap.Types.MOTION_BLOCKING);
            }
            final int[][] right = new int[6][256];
            for (final Heightmap.Types type : types) {
                final int[] map = right[type.ordinal()];
                if (random.nextBoolean()) { // what columns without such a block keep
                    for (int i = 0; i < 256; ++i) {
                        map[i] = random.nextInt(heights.getHeight() + 1);
                    }
                    chunk.getOrCreateHeightmapUnprimed(type).weft$set(map);
                }
                for (int i = 0; i < 256; ++i) {
                    for (int y = heights.getMaxY(); y >= heights.getMinY(); --y) {
                        final BlockState state = chunk.getBlockState(new BlockPos(i & 15, y, i >> 4));
                        if (!state.is(Blocks.AIR) && type.isOpaque().test(state)) {
                            map[i] = y + 1 - heights.getMinY();
                            break;
                        }
                    }
                }
            }
            assertTrue(Heights.prime(chunk, types));
            for (final Heightmap.Types type : types) {
                final int[] ours = new int[256];
                for (int i = 0; i < 256; ++i) {
                    ours[i] = chunk.getOrCreateHeightmapUnprimed(type).getFirstAvailable(i & 15, i >> 4) - heights.getMinY();
                }
                assertArrayEquals(right[type.ordinal()], ours, "round " + n + " " + type);
            }
            for (final Heightmap.Types type : Heightmap.Types.values()) {
                assertEquals(types.contains(type), chunk.hasPrimedHeightmap(type));
            }
        }
    }
}
