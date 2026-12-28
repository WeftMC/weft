package weft.worldgen.ground;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.util.Mth;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.BlockColumn;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensityFunction;
import net.minecraft.world.level.levelgen.densityfunction.DensitySampler;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.material.MaterialSystem;
import net.minecraft.world.level.levelgen.material.rule.OreVeinRule;
import weft.Switch;
import weft.worldgen.BlockBiomes;
import weft.worldgen.BlockValues;
import weft.worldgen.Cells;
import weft.worldgen.Octaves;
import weft.worldgen.Terrain;

/**
 * The surface step of one chunk, without asking the rules for every block.
 *
 * <p>Every test of {@link Rules} knows down to which height its answer stays the same within an unbroken run of solid blocks: the depth below the surface grows by one per block, a height is
 * passed once, a noise has one value per column, a biome lasts for some blocks, an ore vein begins where its density does. So one walk through the graph is good for all blocks down to the
 * lowest height that all of its answers share. Where a test has to be asked for each block (random layers, veins, noises in 3D), the walk for the next block begins there.</p>
 *
 * <p>The columns are done in the order of the game, from the top down: the lists of ticking blocks and of the marks for fluids show it, and the slope of a column reads the heights of its
 * neighbours, of which two are finished.</p>
 */
final class Surface {

    static final Switch RUNS = Switch.of("gen.surfaceruns", true);
    /** Asks the noise where a vein can be at all, before it asks for the densities of blocks. */
    static final Switch VEINS = Switch.of("gen.veins", true);

    private static final VarHandle LONGS = MethodHandles.byteArrayViewVarHandle(long[].class, ByteOrder.LITTLE_ENDIAN);
    private static final int DRY = Integer.MIN_VALUE;
    /** If more columns than this ask for a flat noise, all get it. */
    private static final int MANY = 32;

    private final Terrain terrain;
    private final Rules rules;
    private final int[] nodes;
    private final Cells cells;
    private final byte[] ids;
    private final int minY;
    private final int minX;
    private final int minZ;
    private final int seaLevel;
    private final boolean runs = RUNS.on();
    private final Numbers random = new Numbers();
    private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
    /** Only one block is asked for, with rules made for it alone: {@link #top}. */
    private final boolean single;

    // biomes
    private final BiomeManager manager;
    private final @Nullable BlockBiomes biomes;
    private final @Nullable Set<Holder<Biome>> possible;
    private final long[] any;
    private final long[] all;
    private final int[] graph; // see Rules.graph: of this chunk, as long as the biome is not known
    @SuppressWarnings("unchecked")
    private Holder<Biome>[] present = new Holder[8];
    private int[][] graphs = new int[8][];
    private int presentCount;
    private int biome; // of the column, between these two
    private int biomeFrom;
    private int biomeUntil;

    // the column
    private int x;
    private int z;
    private int column; // x + z * 16 in the chunk
    private int base; // the place of its lowest block in ids
    private int ownHeight; // when it was begun
    private int number; // of columns so far: what has another number below is of an old column
    private int depthNumber;
    private int depth;
    private int levelNumber;
    private int level;
    private int steepNumber;
    private boolean steep;
    private final int[] noiseNumber;
    private final float[] noiseValue;
    private final int[] noiseAsked; // how many columns have
    private final float[] @Nullable [] noiseAll; // of the whole chunk, z * 16 + x
    private final int[] limitNumber;
    private final int[] limitValue;

    // 3D noises, 16 heights at once
    private final Octaves.@Nullable Columns[] spaces;
    private final float[] @Nullable [] spaceValues;
    private final long[] @Nullable [] spaceKnown;
    private final int[] spaceNumber;
    private final long[] wanted;

    // ore veins
    private final @Nullable Vein[] veins;

    // the run of solid blocks, heights in the world
    private int depthAbove; // at the block that is asked for
    private int waterHeight;
    private int runBottom;
    private boolean pure; // only the default block
    private int until;
    /** The first test of the last walk whose answer was good for one block only, or -1. All answers before it are good down to the height, so the block below can begin there. */
    private int again = -1;
    private int againUntil;
    private int[] againGraph;

    /** The veins of one rule in this chunk. */
    private final class Vein {
        final Rules.Ore ore;
        /** Where the noise has heights, only there are blocks: CompiledGround.oresFit. */
        final int lowest;
        final int highest;
        final BlockValues density;
        @Nullable BlockValues richness;
        final DensitySampler.Bound gap;
        /** In this column, a bit per height: the density is above 0. */
        final long[] blocks;
        final long[] known;
        int number;

        Vein(final Rules.Ore ore) {
            this.ore = ore;
            final DensityVolume volume = Surface.this.terrain.noiseChunk.volume();
            this.lowest = Surface.this.single ? ore.lowest() : Math.max(ore.lowest(), volume.minBlockY());
            this.highest = Surface.this.single ? ore.highest() : Math.min(ore.highest(), volume.minBlockY() + volume.sizeY() - 1);
            this.density = Surface.this.values(ore.rule().density());
            this.gap = Surface.this.terrain.noiseChunk.cachingSamplers().get(ore.rule().fillerGap());
            this.blocks = new long[Surface.this.cells.height + 63 >> 6];
            this.known = new long[this.blocks.length + 63 >> 6];
        }

        /** The highest block of a vein from y down to lowest, or a height below that. */
        int next(final int y, final int lowest) {
            if (this.number != Surface.this.number) {
                this.number = Surface.this.number;
                Arrays.fill(this.known, 0L);
                if (VEINS.on() && !this.density.some(Surface.this.x & 15, Surface.this.z & 15, this.lowest, this.highest)) {
                    Arrays.fill(this.known, -1L);
                    Arrays.fill(this.blocks, 0L);
                }
            }
            int at = Math.min(y, this.highest) - Surface.this.minY;
            final int end = Math.max(lowest, this.lowest) - Surface.this.minY;
            while (at >= end) {
                final int word = at >> 6;
                if ((this.known[word >> 6] >>> word & 1L) == 0L) {
                    this.known[word >> 6] |= 1L << word;
                    this.blocks[word] = this.word(word);
                }
                final long bits = this.blocks[word] & -1L >>> 63 - (at & 63);
                if (bits != 0L) {
                    final int found = (word << 6) + 63 - Long.numberOfLeadingZeros(bits);
                    return found < end ? Integer.MIN_VALUE : found + Surface.this.minY;
                }
                at = (word << 6) - 1;
            }
            return Integer.MIN_VALUE;
        }

        private long word(final int word) {
            final int x = Surface.this.x & 15;
            final int z = Surface.this.z & 15;
            final int from = Math.max((word << 6) + Surface.this.minY, this.lowest);
            final int to = Math.min((word << 6) + 63 + Surface.this.minY, this.highest);
            final boolean ask = VEINS.on();
            long bits = 0L;
            for (int low = from; low <= to; ) {
                final int high = Math.min(low | 7, to);
                if (!ask || this.density.some(x, z, low, high)) {
                    for (int y = low; y <= high; ++y) {
                        if (!(this.density.at(x, y, z) <= 0.0F)) {
                            bits |= 1L << y - Surface.this.minY;
                        }
                    }
                }
                low = high + 1;
            }
            return bits;
        }

        /** The rule at a block where the density is above 0: the number of a result, 0 for nothing. */
        int result(final int y) {
            final Surface surface = Surface.this;
            final OreVeinRule rule = this.ore.rule();
            final Numbers random = surface.random;
            random.at(this.ore.draws(), surface.x, y, surface.z);
            if (random.nextFloat() > this.density.at(surface.x & 15, y, surface.z & 15)) {
                return 0;
            }
            if (this.richness == null) {
                this.richness = surface.values(rule.richness());
            }
            if (random.nextFloat() < this.richness.at(surface.x & 15, y, surface.z & 15) && this.gap.sampleValue(surface.x, y, surface.z) < 0.0F) {
                return ~(random.nextFloat() < rule.rawOreChance() ? this.ore.rawOre() : this.ore.ore());
            }
            return ~this.ore.filler();
        }
    }

    /**
     * @param possible the biomes that can be in the chunk, or null if nobody knows them, as the rules get them in the game
     * @param single for {@link #top} only
     */
    Surface(final Terrain terrain, final Rules rules, final Cells cells, final BiomeManager biomes, final @Nullable Set<Holder<Biome>> possible, final boolean single) {
        this.terrain = terrain;
        this.rules = rules;
        this.nodes = rules.nodes;
        this.cells = cells;
        this.ids = cells.ids;
        this.minY = cells.minY;
        this.minX = terrain.chunk.getPos().getMinBlockX();
        this.minZ = terrain.chunk.getPos().getMinBlockZ();
        this.seaLevel = terrain.steps.random.surfaceSystem().getSeaLevel();
        this.single = single;
        this.manager = biomes;
        this.biomes = single ? null : BlockBiomes.of(biomes, terrain.chunk.getPos().x(), terrain.chunk.getPos().z());
        this.possible = possible;
        this.any = new long[rules.words()];
        this.all = new long[rules.words()];
        if (possible == null) {
            Arrays.fill(this.any, -1L);
        } else {
            Arrays.fill(this.all, -1L);
            for (final Holder<Biome> biome : possible) {
                final long[] in = rules.in(biome).biomes();
                for (int i = 0; i < in.length; ++i) {
                    this.any[i] |= in[i];
                    this.all[i] &= in[i];
                }
            }
        }
        this.graph = rules.graphOfChunk(this.any, this.all);
        this.noiseNumber = new int[rules.noises.length];
        this.noiseValue = new float[rules.noises.length];
        this.noiseAsked = new int[rules.noises.length];
        this.noiseAll = new float[rules.noises.length][];
        this.limitNumber = new int[rules.numbers.length];
        this.limitValue = new int[rules.numbers.length];
        this.spaces = new Octaves.Columns[rules.noises.length];
        this.spaceValues = new float[rules.noises.length][];
        this.spaceKnown = new long[rules.noises.length][];
        this.spaceNumber = new int[rules.noises.length];
        this.wanted = new long[cells.height + 63 >> 6];
        this.veins = new Vein[rules.ores.length];
    }

    private BlockValues values(final DensityFunction function) {
        return this.single ? new Lone(this.terrain, function) : this.terrain.noise().values(function);
    }

    /** The densities that {@code topMaterial} sees: those of a volume of one block, which can be rounded in another way than those of a chunk. */
    private static final class Lone implements BlockValues {
        private final DensitySampler.Bound sampler;
        private final int minX;
        private final int minZ;
        private final DensityBuffer buffer = DensityBuffer.createUnpooled(1);

        Lone(final Terrain terrain, final DensityFunction function) {
            this.sampler = terrain.noiseChunk.cachingSamplers().get(function);
            this.minX = terrain.chunk.getPos().getMinBlockX();
            this.minZ = terrain.chunk.getPos().getMinBlockZ();
        }

        @Override
        public boolean some(final int x, final int z, final int fromY, final int toY) {
            return true;
        }

        @Override
        public float at(final int x, final int y, final int z) {
            this.sampler.sampleVolume(this.buffer, new DensityVolume(1, 1, 1, this.minX + x, y, this.minZ + z));
            return this.buffer.get(0);
        }
    }

    // ---- the chunk

    private void begin(final int x, final int z) {
        this.column = (z & 15) << 4 | x & 15;
        this.x = x;
        this.z = z;
        this.base = this.column * this.cells.height;
        ++this.number;
        this.biomeFrom = Integer.MIN_VALUE;
        this.biomeUntil = Integer.MAX_VALUE;
    }

    /** {@code MaterialSystem.buildSurface} */
    void build() {
        boolean tops = this.possible == null;
        if (!tops) {
            for (final Holder<Biome> biome : this.possible) {
                tops |= biome.is(Biomes.ERODED_BADLANDS) || biome.is(Biomes.FROZEN_OCEAN) || biome.is(Biomes.DEEP_FROZEN_OCEAN);
            }
        }
        final MaterialSystem system = this.terrain.steps.random.surfaceSystem();
        final Column blocks = tops ? new Column() : null;
        for (int i = 0; i < 16; ++i) {
            for (int k = 0; k < 16; ++k) {
                this.begin(this.minX + i, this.minZ + k);
                Holder<Biome> top = null;
                final int start = this.minY + this.cells.surface[this.column];
                if (tops) { // else the biome at the top makes no difference
                    final int number = this.biome(start, Math.max(start - 8, this.minY)); // may replace the array
                    top = this.present[number];
                    if (top.is(Biomes.ERODED_BADLANDS)) {
                        system.erodedBadlandsExtension(blocks, this.x, this.z, start, this.terrain.chunk);
                    }
                }
                this.ownHeight = this.cells.surface[this.column];
                this.blocks();
                if (tops && (top.is(Biomes.FROZEN_OCEAN) || top.is(Biomes.DEEP_FROZEN_OCEAN))) {
                    system.frozenOceanExtension(this.level(), top.value(), blocks, this.pos, this.x, this.z, start);
                }
            }
        }
    }

    /** The column for the code of the game. */
    private final class Column implements BlockColumn {
        private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

        @Override
        public BlockState getBlock(final int blockY) {
            final int up = blockY - Surface.this.minY;
            return up < 0 || up >= Surface.this.cells.height ? Blocks.VOID_AIR.defaultBlockState() : Surface.this.cells.state(Surface.this.x & 15, blockY, Surface.this.z & 15);
        }

        @Override
        public void setBlock(final int blockY, final BlockState state) {
            final int up = blockY - Surface.this.minY;
            if (up >= 0 && up < Surface.this.cells.height) {
                Surface.this.cells.set(Surface.this.x & 15, blockY, Surface.this.z & 15, Surface.this.cells.id(state));
                if (!state.getFluidState().isEmpty()) {
                    Surface.this.terrain.chunk.markPosForPostProcessing(this.pos.set(Surface.this.x, blockY, Surface.this.z));
                }
            }
        }
    }

    private boolean solid(final int id) {
        return (this.cells.kind(id) & (Cells.NOT_AIR | Cells.FLUID)) == Cells.NOT_AIR;
    }

    /** All runs of solid blocks of the column, from the top down. */
    private void blocks() {
        final byte[] ids = this.ids;
        final int base = this.base;
        int depth = 0; // solid blocks since the last air
        this.waterHeight = DRY;
        int up = this.cells.surface[this.column] - 1;
        while (up >= 0) {
            final int id = ids[base + up] & 255;
            if (this.solid(id)) {
                final int bottom = this.solidDownFrom(up);
                this.runBottom = bottom + this.minY;
                this.run(up + this.minY, depth);
                depth += up - bottom + 1;
                up = bottom - 1;
                continue;
            }
            if ((this.cells.kind(id) & Cells.NOT_AIR) == 0) {
                depth = 0;
                this.waterHeight = DRY;
            } else if (this.waterHeight == DRY) {
                this.waterHeight = up + this.minY + 1;
            }
            up = this.sameDownFrom(up, id) - 1;
        }
    }

    /** The lowest height of the blocks from up on that have the same number. */
    private int sameDownFrom(final int up, final int id) {
        final int base = this.base;
        final long pattern = id * 0x0101010101010101L;
        int at = up;
        while (at >= 7) {
            final long different = (long)LONGS.get(this.ids, base + at - 7) ^ pattern;
            if (different != 0L) {
                return at - (Long.numberOfLeadingZeros(different) >>> 3) + 1;
            }
            at -= 8;
        }
        while (at >= 0 && (this.ids[base + at] & 255) == id) {
            --at;
        }
        return at + 1;
    }

    /** The lowest height of the run of solid blocks from up on. */
    private int solidDownFrom(final int up) {
        final int most = this.rules.defaultBlock;
        this.pure = true;
        int at = up;
        while (at >= 0) {
            final int id = this.ids[this.base + at] & 255;
            if (id != most) {
                if (!this.solid(id)) {
                    break;
                }
                this.pure = false;
            }
            at = this.sameDownFrom(at, id) - 1;
        }
        return at + 1;
    }

    /** From here down to {@link #runBottom}, with so many solid blocks above it. */
    private void run(final int from, final int depth) {
        this.again = -1;
        int y = from;
        while (y >= this.runBottom) {
            this.depthAbove = depth + from - y + 1;
            final int result = this.rules.results[this.walk(y)];
            final int last = this.runs ? this.until : y;
            if (result == Rules.BANDS) {
                final int offset = Math.round(this.noise(this.rules.bandsNoise) * 4.0F); // MaterialSystem.getBand
                for (int at = y; at >= last; --at) {
                    this.set(at, this.rules.bands[(at + offset + this.rules.bands.length) % this.rules.bands.length]);
                }
            } else if (result != Rules.NOTHING) {
                this.set(y, last, result);
            }
            y = last - 1;
        }
    }

    private void set(final int from, final int last, final int id) {
        if (this.pure) {
            if (id == this.rules.defaultBlock) {
                return;
            }
            final int kind = this.cells.kind(id);
            if ((kind & (Cells.TICKS | Cells.FLUID)) == 0 && ((kind ^ this.cells.kind(this.rules.defaultBlock)) & (Cells.NOT_AIR | Cells.FLOOR | Cells.TICKS)) == 0) {
                // changes nothing but the block
                Arrays.fill(this.ids, this.base + last - this.minY, this.base + from - this.minY + 1, (byte)id);
                this.cells.changed(last, from);
                return;
            }
        }
        for (int y = from; y >= last; --y) {
            this.set(y, id);
        }
    }

    private void set(final int y, final int id) {
        this.cells.set(this.x & 15, y, this.z & 15, id);
        if ((this.cells.kind(id) & Cells.FLUID) != 0) {
            this.terrain.chunk.markPosForPostProcessing(this.pos.set(this.x, y, this.z));
        }
    }

    // ---- the rules

    /** The number of the result for the block, and in {@link #until} down to which height it is the same, at least {@link #runBottom}. */
    private int walk(final int y) {
        final int[] nodes = this.nodes;
        final Rules rules = this.rules;
        int[] graph;
        int until;
        int node;
        if (this.again >= 0 && y >= this.againUntil) {
            graph = this.againGraph;
            until = this.againUntil;
            node = this.again;
        } else {
            graph = this.graph;
            until = this.runBottom;
            node = rules.entry;
            if (node >= 0) {
                node = graph[node * 3];
            }
        }
        boolean first = this.runs; // no test yet that is good for this block only
        while (node >= 0) {
            final int test = nodes[node * 4 + 1];
            final int[] numbers = rules.numbers[test];
            final boolean answer;
            switch (nodes[node * 4]) {
                case Rules.BIOME -> {
                    final int biome = this.biome(y, until);
                    until = Math.max(until, this.biomeUntil);
                    graph = this.graphs[biome];
                    node = graph[node * 3];
                    continue;
                }
                case Rules.ABOVE_PRELIMINARY -> {
                    answer = y >= this.level();
                    if (answer) {
                        until = Math.max(until, this.level());
                    }
                }
                case Rules.GRADIENT -> {
                    if (y <= numbers[0]) {
                        answer = true;
                    } else if (y >= numbers[1]) {
                        answer = false;
                        until = Math.max(until, Math.max(numbers[1], numbers[0] + 1));
                    } else {
                        if (first) {
                            first = this.again(node, until, graph);
                        }
                        this.random.at(rules.draws[numbers[2]], this.x, y, this.z);
                        answer = this.random.next24() < rules.chances[numbers[3]][y - numbers[0] - 1];
                        until = y;
                    }
                }
                case Rules.FLOOR -> {
                    final int limit = this.limit(test, numbers);
                    answer = this.depthAbove <= limit;
                    if (answer) {
                        until = (int)Math.max(until, (long)y + this.depthAbove - limit); // limits have no bounds in a data pack
                    }
                }
                case Rules.CEILING -> {
                    final int limit = this.limit(test, numbers);
                    answer = y - this.runBottom + 1 <= limit;
                    if (!answer) {
                        until = (int)Math.max(until, (long)this.runBottom + limit);
                    }
                }
                case Rules.HEIGHT -> {
                    final int threshold = numbers[0] + (numbers[1] == 0 ? 0 : this.depth() * numbers[1]);
                    if (numbers[2] != 0) {
                        answer = y + this.depthAbove >= threshold; // the same in the whole run
                    } else {
                        answer = y >= threshold;
                        if (answer) {
                            until = Math.max(until, threshold);
                        }
                    }
                }
                case Rules.WATER -> {
                    if (this.waterHeight == DRY) {
                        answer = true;
                    } else {
                        final int threshold = this.waterHeight + numbers[0] + (numbers[1] == 0 ? 0 : this.depth() * numbers[1]);
                        if (numbers[2] != 0) {
                            answer = y + this.depthAbove >= threshold;
                        } else {
                            answer = y >= threshold;
                            if (answer) {
                                until = Math.max(until, threshold);
                            }
                        }
                    }
                }
                case Rules.NOISE -> {
                    final double value = this.noise(numbers[0]);
                    final double[] limits = rules.limits[numbers[1]];
                    answer = value >= limits[0] && value <= limits[1];
                }
                case Rules.NOISE_3D -> {
                    if (first) {
                        first = this.again(node, until, graph);
                    }
                    final double value = this.space(numbers[0], y);
                    final double[] limits = rules.limits[numbers[1]];
                    answer = value >= limits[0] && value <= limits[1];
                    until = y;
                }
                case Rules.STEEP -> answer = this.steep();
                case Rules.HOLE -> answer = this.depth() <= 0;
                case Rules.TEMPERATURE -> {
                    final int biome = this.biome(y, until);
                    until = y > this.seaLevel + 17 ? y : Math.max(until, this.biomeUntil); // up there it gets colder with every block
                    answer = this.present[biome].value().coldEnoughToSnow(this.pos.set(this.x, y, this.z), this.seaLevel);
                }
                default -> { // ORE
                    final Rules.Ore ore = rules.ores[numbers[0]];
                    if (y > ore.highest()) {
                        until = Math.max(until, ore.highest() + 1);
                    } else if (y >= ore.lowest()) {
                        Vein vein = this.veins[numbers[0]];
                        if (vein == null) {
                            this.veins[numbers[0]] = vein = new Vein(ore);
                        }
                        final int next = vein.next(y, until);
                        if (next != y) {
                            until = Math.max(until, next + 1);
                        } else {
                            if (first) {
                                first = this.again(node, until, graph);
                            }
                            until = y;
                            final int result = vein.result(y);
                            if (result != 0) {
                                this.until = y;
                                return result;
                            }
                        }
                    }
                    answer = false;
                }
            }
            node = graph[node * 3 + (answer ? 1 : 2)];
        }
        this.until = until;
        return ~node;
    }

    private boolean again(final int node, final int until, final int[] graph) {
        this.again = node;
        this.againUntil = until;
        this.againGraph = graph;
        return false;
    }

    private float noise(final int noise) {
        if (this.noiseNumber[noise] != this.number) {
            this.noiseNumber[noise] = this.number;
            final Octaves octaves = this.rules.octaves[noise];
            float[] all = this.noiseAll[noise];
            if (all == null && octaves != null && !this.single && (noise == this.rules.surfaceNoise || ++this.noiseAsked[noise] > MANY)) {
                this.noiseAll[noise] = all = new float[256]; // many columns at once are less work than many single ones
                octaves.flats(this.minX, this.minZ, all);
            }
            this.noiseValue[noise] = all != null ? all[this.column] : octaves != null ? octaves.flat(this.x, this.z) : this.rules.noises[noise].get(this.x, 0.0, this.z);
        }
        return this.noiseValue[noise];
    }

    private float space(final int noise, final int y) {
        final Octaves octaves = this.rules.octaves[noise];
        if (octaves == null) {
            return this.rules.noises[noise].get(this.x, y, this.z);
        }
        if (this.single) {
            return octaves.at(this.x, y, this.z);
        }
        float[] values = this.spaceValues[noise];
        if (values == null) {
            this.spaceValues[noise] = values = new float[this.cells.height];
            this.spaceKnown[noise] = new long[this.wanted.length];
            this.spaces[noise] = octaves.columns(1.0, 1.0, this.minY, 1, this.cells.height);
        }
        final long[] known = this.spaceKnown[noise];
        if (this.spaceNumber[noise] != this.number) {
            this.spaceNumber[noise] = this.number;
            Arrays.fill(known, 0L);
        }
        final int up = y - this.minY;
        if ((known[up >> 6] >>> up & 1L) == 0L) {
            // the blocks below are asked for next, if they are of the same biome: with the scale 1 a column has the same values as single blocks
            final int low = Math.max(Math.max(up & ~15, this.runBottom - this.minY), y >= this.biomeUntil && y <= this.biomeFrom ? this.biomeUntil - this.minY : 0);
            this.wanted[up >> 6] = -1L >>> 63 - (up & 63) & -1L << low;
            known[up >> 6] |= this.wanted[up >> 6];
            Arrays.fill(values, low, up + 1, 0.0F);
            this.spaces[noise].add(values, 0, this.x, this.z, this.wanted, 1.0F);
            this.wanted[up >> 6] = 0L;
        }
        return values[up];
    }

    /** {@code MaterialSystem.getSurfaceDepth} */
    private int depth() {
        if (this.depthNumber != this.number) {
            this.depthNumber = this.number;
            this.random.at(this.rules.depthDraws, this.x, 0, this.z);
            this.depth = (int)(this.noise(this.rules.surfaceNoise) * 2.75 + 3.0 + this.random.nextDouble() * 0.25);
        }
        return this.depth;
    }

    /** {@code MaterialRuleContext.getMinSurfaceLevel} */
    private int level() {
        if (this.levelNumber != this.number) {
            this.levelNumber = this.number;
            this.level = this.terrain.noise().surfaceLevel(this.x & 15, this.z & 15) + this.depth() - 8;
        }
        return this.level;
    }

    /** How many solid blocks a test of the depth lets through. */
    private int limit(final int test, final int[] numbers) {
        if (this.limitNumber[test] != this.number) {
            this.limitNumber[test] = this.number;
            this.limitValue[test] = 1 + numbers[0] + (numbers[1] != 0 ? this.depth() : 0)
                + (numbers[2] == 0 ? 0 : (int)Mth.map(this.noise(this.rules.secondaryNoise), -1.0, 1.0, 0.0, numbers[2]));
        }
        return this.limitValue[test];
    }

    /** Four blocks up to the west or to the south: {@code MaterialSystem.getSurfaceGradientX}, {@code SteepCondition}. The heights are those before the rules change this column. */
    private boolean steep() {
        if (this.steepNumber != this.number) {
            this.steepNumber = this.number;
            final int i = this.x & 15;
            final int k = this.z & 15;
            this.steep = this.height(Math.min(i + 1, 15), k) - this.height(Math.max(i - 1, 0), k) <= -4 || this.height(i, Math.min(k + 1, 15)) - this.height(i, Math.max(k - 1, 0)) >= 4;
        }
        return this.steep;
    }

    private int height(final int i, final int k) {
        final int column = k << 4 | i;
        return column == this.column ? this.ownHeight : this.cells.surface[column];
    }

    // ---- biomes

    /** The number of the biome at this height of the column. It is the same from there down to {@link #biomeUntil}, which is not looked for below lowest. */
    private int biome(final int y, final int lowest) {
        if (y <= this.biomeFrom && y >= this.biomeUntil) {
            return this.biome;
        }
        this.biomeFrom = y;
        if (this.biomes == null) { // these are searched for, and the search remembers what it found last: one question per block, as in the game
            this.biome = this.number(this.manager.getBiome(this.x, y, this.z));
            this.biomeUntil = y;
            return this.biome;
        }
        this.biome = this.number(this.biomes.at(this.x, y, this.z));
        this.biomeUntil = this.biomes.sameDownTo(this.x, y, this.z, Math.min(y, lowest));
        return this.biome;
    }

    private int number(final Holder<Biome> biome) {
        for (int i = 0; i < this.presentCount; ++i) {
            if (this.present[i] == biome) {
                return i;
            }
        }
        if (this.presentCount == this.present.length) {
            this.present = Arrays.copyOf(this.present, this.presentCount * 2);
            this.graphs = Arrays.copyOf(this.graphs, this.presentCount * 2);
        }
        this.present[this.presentCount] = biome;
        this.graphs[this.presentCount] = this.possible == null || this.possible.contains(biome) ? this.rules.in(biome).graph() : this.rules.graphOfStranger(biome, this.any, this.all);
        return this.presentCount++;
    }

    // ---- one block

    /** {@code MaterialSystem.topMaterial}: the number of the state that the rules give to a block at the surface, or {@link Rules#NOTHING}. */
    int top(final int x, final int y, final int z, final boolean underFluid) {
        this.begin(x, z);
        this.ownHeight = this.cells.surface[this.column];
        this.again = -1;
        this.depthAbove = 1;
        this.runBottom = y;
        this.waterHeight = underFluid ? y + 1 : DRY;
        final int result = this.rules.results[this.walk(y)];
        return result == Rules.BANDS ? this.rules.bands[(y + Math.round(this.noise(this.rules.bandsNoise) * 4.0F) + this.rules.bands.length) % this.rules.bands.length] : result;
    }
}
