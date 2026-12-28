package weft.worldgen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Proxy;
import java.util.List;
import java.util.SplittableRandom;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.server.Bootstrap;
import net.minecraft.util.RandomSource;
import net.minecraft.util.valueproviders.UniformInt;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.GeodeBlockSettings;
import net.minecraft.world.level.levelgen.GeodeCrackSettings;
import net.minecraft.world.level.levelgen.GeodeLayerSettings;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.feature.GeodeFeature;
import net.minecraft.world.level.levelgen.feature.stateproviders.BlockStateProvider;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Geodes in land by chance: every block that is set and every tick in their order, and the random numbers that follow. The number is that of Paper's own code (-Dweft.gen.geodes=false). */
class GeodesTest {

    private static final long PAPER = -8536826154494307861L;
    private static final int GEODES = 60;

    private long hash;
    private int calls;

    @BeforeAll
    static void start() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static Holder<BlockStateProvider> of(final Block block) {
        return BlockStateProvider.holderOf(block);
    }

    private void note(final long value) {
        this.hash = (this.hash ^ value) * 0x100000001b3L + (this.hash >>> 29);
    }

    private static BlockState at(final long seed, final BlockPos pos) {
        final long mixed = (pos.asLong() ^ seed) * 0x9E3779B97F4A7C15L >>> 58;
        return (mixed == 0 ? Blocks.AIR : mixed < 6 ? Blocks.WATER : mixed == 7 ? Blocks.BEDROCK : Blocks.STONE).defaultBlockState();
    }

    private WorldGenLevel level(final long seed) {
        return (WorldGenLevel)Proxy.newProxyInstance(WorldGenLevel.class.getClassLoader(), new Class<?>[] {WorldGenLevel.class}, (proxy, method, args) -> switch (method.getName()) {
            case "getSeed" -> seed;
            case "getBlockState" -> at(seed, (BlockPos)args[0]);
            case "getFluidState" -> at(seed, (BlockPos)args[0]).getFluidState();
            case "setBlock" -> {
                this.note(((BlockPos)args[0]).asLong());
                this.note(Block.getId((BlockState)args[1]) * 31L + (int)args[2]);
                ++this.calls;
                yield true;
            }
            case "scheduleTick" -> {
                this.note(~((BlockPos)args[0]).asLong());
                ++this.calls;
                yield null;
            }
            default -> throw new UnsupportedOperationException(method.toString());
        });
    }

    @Test
    void sameAsPaper() {
        final SplittableRandom random = new SplittableRandom(263L);
        int made = 0;
        for (int i = 0; i < GEODES; ++i) {
            final GeodeFeature geode = new GeodeFeature(
                new GeodeBlockSettings(of(random.nextInt(4) == 0 ? Blocks.WATER : Blocks.AIR), of(Blocks.AMETHYST_BLOCK), of(Blocks.BUDDING_AMETHYST), of(Blocks.CALCITE), of(Blocks.SMOOTH_BASALT),
                    List.of(Blocks.SMALL_AMETHYST_BUD.defaultBlockState(), Blocks.AMETHYST_CLUSTER.defaultBlockState()), HolderSet.direct(Block::builtInRegistryHolder, Blocks.BEDROCK),
                    HolderSet.direct(Block::builtInRegistryHolder, Blocks.WATER)),
                i % 3 == 0 ? new GeodeLayerSettings(1.7, 2.2, 3.2, 4.2) : new GeodeLayerSettings(random.nextDouble(1.0, 2.0), random.nextDouble(2.0, 3.0), random.nextDouble(3.0, 4.0), random.nextDouble(4.0, 7.0)),
                new GeodeCrackSettings(random.nextInt(4) == 0 ? 0.0 : 0.95, random.nextDouble(0.5, 3.0), random.nextInt(4)), 0.35, 0.083, random.nextBoolean(),
                UniformInt.of(4, random.nextInt(4, 8)), UniformInt.of(3, random.nextInt(3, 6)), UniformInt.of(1, random.nextInt(1, 4)), -random.nextInt(8, 18), random.nextInt(8, 18),
                i % 3 == 0 ? 0.05 : random.nextDouble(0.0, 0.5), 5
            );
            final long seed = i % 5 == 4 ? random.nextLong() : 4242L; // now and then another world
            final BlockPos origin = new BlockPos(random.nextInt(-29_000_000, 29_000_000), random.nextInt(-58, 30), random.nextInt(-29_000_000, 29_000_000));
            final RandomSource numbers = new LegacyRandomSource(random.nextLong());
            final boolean done = geode.place(this.level(seed), null, numbers, origin);
            this.note(done ? 1L : 0L);
            this.note(numbers.nextLong());
            made += done ? 1 : 0;
        }
        System.out.println("geodes: " + made + " of " + GEODES + ", " + this.calls + " blocks and ticks, hash " + this.hash + "L, with Weft's rows: " + Geodes.SWITCH.on());
        assertTrue(made > GEODES / 2 && this.calls > 10_000);
        assertEquals(PAPER, this.hash);
    }
}
