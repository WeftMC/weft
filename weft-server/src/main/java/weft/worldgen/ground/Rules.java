package weft.worldgen.ground;

import io.papermc.paper.world.worldgen.OptionallyFlatBedrockCondition;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Interval;
import net.minecraft.util.Mth;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Noises;
import net.minecraft.world.level.levelgen.PositionalRandomFactory;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.VerticalAnchor;
import net.minecraft.world.level.levelgen.densityfunction.DensityFunction;
import net.minecraft.world.level.levelgen.densityfunction.DensityFunctions;
import net.minecraft.world.level.levelgen.densityfunction.TracyProfiledFunction;
import net.minecraft.world.level.levelgen.densityfunction.generator.ConstantFunction;
import net.minecraft.world.level.levelgen.densityfunction.generator.GradientFunction;
import net.minecraft.world.level.levelgen.densityfunction.op.CacheFunction;
import net.minecraft.world.level.levelgen.densityfunction.op.RangeChoiceFunction;
import net.minecraft.world.level.levelgen.material.condition.AbovePreliminarySurfaceCondition;
import net.minecraft.world.level.levelgen.material.condition.BiomeCondition;
import net.minecraft.world.level.levelgen.material.condition.HoleCondition;
import net.minecraft.world.level.levelgen.material.condition.MaterialCondition;
import net.minecraft.world.level.levelgen.material.condition.NoiseThresholdCondition;
import net.minecraft.world.level.levelgen.material.condition.NotCondition;
import net.minecraft.world.level.levelgen.material.condition.SteepCondition;
import net.minecraft.world.level.levelgen.material.condition.StoneDepthCondition;
import net.minecraft.world.level.levelgen.material.condition.TemperatureCondition;
import net.minecraft.world.level.levelgen.material.condition.VerticalGradientCondition;
import net.minecraft.world.level.levelgen.material.condition.WaterCondition;
import net.minecraft.world.level.levelgen.material.condition.YCondition;
import net.minecraft.world.level.levelgen.material.rule.BandlandsRule;
import net.minecraft.world.level.levelgen.material.rule.BlockRule;
import net.minecraft.world.level.levelgen.material.rule.ConditionRule;
import net.minecraft.world.level.levelgen.material.rule.MaterialRule;
import net.minecraft.world.level.levelgen.material.rule.OreVeinRule;
import net.minecraft.world.level.levelgen.material.rule.SequenceRule;
import net.minecraft.world.level.levelgen.placement.CaveSurface;
import net.minecraft.world.level.levelgen.synth.Noise;
import weft.worldgen.Caches;
import weft.worldgen.Octaves;
import weft.worldgen.States;
import weft.worldgen.Steps;

/**
 * The material rules of one world laid flat: a graph of tests, made once per world and per set of heights and used by all threads. {@link Surface} walks through it.
 *
 * <p>A node is four numbers: kind, number of its test, where to go on if the test says yes, where if no. A place below 0 is the end: ~(number of a result). The nodes behind a node have
 * smaller numbers. Equal tests are one test, so that what is known about it in a column or in a biome is known everywhere. A test has no effect but its answer, in the game too, so one that
 * decides nothing is left out.</p>
 */
final class Rules {

    static final int BIOME = 0;
    static final int ABOVE_PRELIMINARY = 1;
    static final int GRADIENT = 2;
    static final int FLOOR = 3;
    static final int CEILING = 4;
    static final int HEIGHT = 5;
    static final int WATER = 6;
    static final int NOISE = 7;
    static final int NOISE_3D = 8;
    static final int STEEP = 9;
    static final int HOLE = 10;
    static final int TEMPERATURE = 11;
    static final int ORE = 12;

    // results that are not the number of a state
    static final int NOTHING = -1;
    static final int BANDS = -2;

    private static final int MOST_NODES = 20_000;

    /** An ore vein: what it needs besides the three densities, and between which heights there can be any. */
    record Ore(OreVeinRule rule, Draws draws, int lowest, int highest, int ore, int rawOre, int filler) {
    }

    /** Something here is not known to this class. */
    private static final class Unknown extends RuntimeException {
        Unknown(final String what) {
            super(what, null, false, false);
        }
    }

    private record Test(int kind, Object what) {
    }

    private record Node(int kind, int test, int yes, int no) {
    }

    private final MaterialRule rule;
    private final int minGenY;
    private final int genDepth;
    private final int seaLevel;
    private final @Nullable Boolean flatBedrock;
    /** Null: all is known. Else why this world goes Paper's way. */
    final @Nullable String unknown;

    final int minY;
    final int height;
    int[] nodes;
    int entry;
    /** Per result the number of its state in {@link States}, or one of those above. */
    int[] results;
    /** Per test what it compares with. */
    int[][] numbers;
    double[][] limits;
    long[][] chances;
    Noise[] noises;
    @Nullable Octaves[] octaves;
    Draws[] draws;
    Ore[] ores;
    /** The biomes of the tests of biomes, in their own numbers. */
    HolderSet<Biome>[] biomes;
    /** The same in all worlds: these numbers of {@link #noises}. */
    int surfaceNoise;
    int secondaryNoise;
    int bandsNoise;
    int[] bands;
    final Draws depthDraws;

    // only while it is made
    private final RandomState random;
    private final States states;
    private final VerticalAnchor.Context context;
    private final Map<Node, Integer> nodeNumbers = new HashMap<>();
    private final IntArrayList nodeList = new IntArrayList();
    private final Map<Integer, Integer> resultNumbers = new HashMap<>();
    private final IntArrayList resultList = new IntArrayList();
    private final Map<Test, Integer> testNumbers = new HashMap<>();
    private final List<int[]> numberList = new ArrayList<>();
    private final List<double[]> limitList = new ArrayList<>();
    private final List<long[]> chanceList = new ArrayList<>();
    private final List<Noise> noiseList = new ArrayList<>();
    private final List<Draws> drawList = new ArrayList<>();
    private final List<Ore> oreList = new ArrayList<>();
    private final List<HolderSet<Biome>> biomeList = new ArrayList<>();
    private final Set<DensityFunction> gaps = new HashSet<>();
    private final Set<DensityFunction> filled = new HashSet<>();

    /** What the rules look like in one biome that is known: {@link #graph} for it. */
    private volatile Map<Holder<Biome>, Known> byBiome = Map.of();

    record Known(long[] biomes, int[] graph) {
    }

    /** The graph of the last chunk: the next one has mostly the same biomes. */
    private record Base(long[] any, long[] all, int[] graph) {
    }

    private volatile @Nullable Base base;

    Rules(final Steps steps, final VerticalAnchor.Context context, final @Nullable Boolean flatBedrock, final int minY, final int height) {
        this.rule = steps.settings.materialRule().value();
        this.random = steps.random;
        this.states = steps.states;
        this.context = context;
        this.minGenY = context.minY();
        this.genDepth = context.height();
        this.seaLevel = context.seaLevel();
        this.flatBedrock = flatBedrock;
        this.minY = minY;
        this.height = height;
        this.depthDraws = new Draws(this.random.materialSystem().weft$noiseRandom());
        String unknown = null;
        try {
            // what the badlands, the icebergs and the carvers write
            this.state(steps.settings.defaultFluid());
            this.state(Blocks.LAVA.defaultBlockState());
            this.state(Blocks.PACKED_ICE.defaultBlockState());
            this.state(Blocks.SNOW_BLOCK.defaultBlockState());
            this.entry = this.rule(this.rule, this.result(NOTHING), 0);
            final BlockState[] bands = this.random.materialSystem().weft$bands();
            this.bands = new int[bands.length];
            for (int i = 0; i < bands.length; ++i) {
                this.bands[i] = this.resultNumbers.containsKey(BANDS) ? this.state(bands[i]) : 0;
            }
        } catch (final RuntimeException e) {
            unknown = e instanceof Unknown ? e.getMessage() : e.toString();
        }
        this.unknown = unknown;
        this.surfaceNoise = this.noise(this.random.getOrCreateNoise(Noises.SURFACE));
        this.secondaryNoise = this.noise(this.random.getOrCreateNoise(Noises.SURFACE_SECONDARY));
        this.bandsNoise = this.noise(this.random.getOrCreateNoise(Noises.CLAY_BANDS_OFFSET));
        this.finish();
    }

    @SuppressWarnings("unchecked")
    private void finish() {
        this.nodes = this.nodeList.toIntArray();
        this.results = this.resultList.toIntArray();
        this.numbers = this.numberList.toArray(new int[0][]);
        this.limits = this.limitList.toArray(new double[0][]);
        this.chances = this.chanceList.toArray(new long[0][]);
        this.noises = this.noiseList.toArray(new Noise[0]);
        this.octaves = new Octaves[this.noises.length];
        for (int i = 0; i < this.noises.length; ++i) {
            this.octaves[i] = Octaves.of(this.noises[i]);
        }
        this.draws = this.drawList.toArray(new Draws[0]);
        this.ores = this.oreList.toArray(new Ore[0]);
        this.biomes = this.biomeList.toArray(new HolderSet[0]);
    }

    boolean fits(final Steps steps, final VerticalAnchor.Context context, final @Nullable Boolean flatBedrock, final int minY, final int height) {
        return this.rule == steps.settings.materialRule().value() && this.minGenY == context.minY() && this.genDepth == context.height() && this.seaLevel == context.seaLevel()
            && java.util.Objects.equals(this.flatBedrock, flatBedrock) && this.minY == minY && this.height == height;
    }

    // ---- reading the rules

    private int rule(final MaterialRule rule, final int next, final int depth) {
        if (depth > 200) {
            throw new Unknown("rules in rules without end");
        }
        return switch (rule) {
            case MaterialRule.HolderHolder(final Holder<MaterialRule> holder) -> this.rule(holder.value(), next, depth + 1);
            case BlockRule(final BlockState state) -> this.result(this.state(state));
            case SequenceRule(final List<MaterialRule> rules) -> {
                int node = next;
                for (int i = rules.size() - 1; i >= 0; --i) {
                    node = this.rule(rules.get(i), node, depth + 1);
                }
                yield node;
            }
            case ConditionRule(final MaterialCondition condition, final MaterialRule then) -> this.test(condition, this.rule(then, next, depth + 1), next, depth + 1);
            case BandlandsRule.INSTANCE -> this.result(BANDS);
            case final OreVeinRule ore -> this.ore(ore, next);
            default -> throw new Unknown("the rule " + rule.getClass().getName());
        };
    }

    private int test(final MaterialCondition condition, final int yes, final int no, final int depth) {
        if (yes == no) {
            return yes;
        }
        if (depth > 200) {
            throw new Unknown("conditions in conditions without end");
        }
        return switch (condition) {
            case MaterialCondition.HolderHolder(final Holder<MaterialCondition> holder) -> this.test(holder.value(), yes, no, depth + 1);
            case NotCondition(final MaterialCondition target) -> this.test(target, no, yes, depth + 1);
            case final BiomeCondition biome -> this.node(BIOME, this.number(BIOME, biome, () -> {
                this.biomeList.add(biome.biomes());
                return new int[] {this.biomeList.size() - 1};
            }), yes, no);
            case AbovePreliminarySurfaceCondition.INSTANCE -> this.node(ABOVE_PRELIMINARY, this.number(ABOVE_PRELIMINARY, condition, () -> new int[0]), yes, no);
            case SteepCondition.INSTANCE -> this.node(STEEP, this.number(STEEP, condition, () -> new int[0]), yes, no);
            case HoleCondition.INSTANCE -> this.node(HOLE, this.number(HOLE, condition, () -> new int[0]), yes, no);
            case TemperatureCondition.INSTANCE -> this.node(TEMPERATURE, this.number(TEMPERATURE, condition, () -> new int[0]), yes, no);
            case final StoneDepthCondition stone -> {
                final int kind = stone.surfaceType() == CaveSurface.CEILING ? CEILING : FLOOR;
                yield this.node(kind, this.number(kind, stone, () -> new int[] {stone.offset(), stone.addSurfaceDepth() ? 1 : 0, stone.secondaryDepthRange()}), yes, no);
            }
            case final YCondition y -> this.node(HEIGHT, this.number(HEIGHT, y, () -> new int[] {y.anchor().resolveY(this.context), y.surfaceDepthMultiplier(), y.addStoneDepth() ? 1 : 0}), yes, no);
            case final WaterCondition water -> this.node(WATER, this.number(WATER, water, () -> new int[] {water.offset(), water.surfaceDepthMultiplier(), water.addStoneDepth() ? 1 : 0}), yes, no);
            case final NoiseThresholdCondition noise -> {
                final int kind = noise.is3d() ? NOISE_3D : NOISE;
                yield this.node(kind, this.number(kind, noise, () -> {
                    this.limitList.add(new double[] {noise.minThreshold(), noise.maxThreshold()});
                    return new int[] {this.noise(this.random.getOrCreateNoise(noise.noise())), this.limitList.size() - 1};
                }), yes, no);
            }
            case final VerticalGradientCondition gradient -> this.node(GRADIENT, this.number(GRADIENT, gradient,
                () -> this.gradient(gradient.trueAtAndBelow().resolveY(this.context), gradient.falseAtAndAbove().resolveY(this.context), gradient.randomName())), yes, no);
            case final OptionallyFlatBedrockCondition gradient -> this.node(GRADIENT, this.number(GRADIENT, gradient, () -> {
                int below = gradient.trueAtAndBelow().resolveY(this.context);
                int above = gradient.falseAtAndAbove().resolveY(this.context);
                if (this.flatBedrock == null) {
                    throw new Unknown("a world without settings for its bedrock");
                }
                if (this.flatBedrock) {
                    below = above = gradient.isRoof() ? Math.max(above, below) - 1 : Math.min(above, below);
                }
                return this.gradient(below, above, gradient.randomName());
            }), yes, no);
            default -> throw new Unknown("the condition " + condition.getClass().getName());
        };
    }

    private int node(final int kind, final int test, final int yes, final int no) {
        return this.nodeNumbers.computeIfAbsent(new Node(kind, test, yes, no), node -> {
            if (this.nodeNumbers.size() >= MOST_NODES) {
                throw new Unknown("so many rules");
            }
            this.nodeList.add(kind);
            this.nodeList.add(test);
            this.nodeList.add(yes);
            this.nodeList.add(no);
            return this.nodeList.size() / 4 - 1;
        });
    }

    private int number(final int kind, final Object what, final java.util.function.Supplier<int[]> numbers) {
        final Test test = new Test(kind, what);
        Integer number = this.testNumbers.get(test);
        if (number == null) {
            this.numberList.add(numbers.get());
            number = this.numberList.size() - 1;
            this.testNumbers.put(test, number);
        }
        return number;
    }

    /** ~(number of a result). */
    private int result(final int state) {
        return ~this.resultNumbers.computeIfAbsent(state, key -> {
            this.resultList.add(state);
            return this.resultList.size() - 1;
        });
    }

    private int state(final BlockState state) {
        final int id = this.states.id(state);
        if (id == States.FULL) {
            throw new Unknown("more than 256 states");
        }
        return id;
    }

    private int noise(final Noise noise) {
        for (int i = 0; i < this.noiseList.size(); ++i) {
            if (this.noiseList.get(i) == noise) {
                return i;
            }
        }
        this.noiseList.add(noise);
        return this.noiseList.size() - 1;
    }

    private int[] gradient(final int below, final int above, final Identifier name) {
        final PositionalRandomFactory factory = this.random.getOrCreateRandomFactory(name);
        final long[] chances = new long[Math.max(0, above - below - 1)];
        for (int i = 0; i < chances.length; ++i) {
            chances[i] = Draws.limit(Mth.map((double)(below + 1 + i), (double)below, (double)above, 1.0, 0.0));
        }
        this.chanceList.add(chances);
        this.drawList.add(new Draws(factory));
        return new int[] {below, above, this.drawList.size() - 1, this.chanceList.size() - 1};
    }

    // ---- ore veins

    private int ore(final OreVeinRule rule, final int next) {
        final Set<DensityFunction> caches = new HashSet<>();
        Caches.find(rule.fillerGap(), caches);
        if (!caches.isEmpty()) {
            throw new Unknown("an ore vein whose gap has a cache"); // what such a function says for one block depends on who has asked before
        }
        this.gaps.add(rule.fillerGap());
        this.filled.add(rule.density());
        this.filled.add(rule.richness());
        if (this.gaps.stream().anyMatch(this.filled::contains)) {
            throw new Unknown("an ore vein whose gap is the density of a vein"); // then Paper has it for the whole chunk, which is rounded in another way
        }
        int lowest = Integer.MAX_VALUE;
        int highest = Integer.MIN_VALUE;
        for (int y = this.minY; y < this.minY + this.height; ++y) {
            if (!(this.range(rule.density(), y).max() <= 0.0F)) {
                lowest = Math.min(lowest, y);
                highest = y;
            }
        }
        if (highest == Integer.MIN_VALUE) {
            return next;
        }
        final Draws draws = new Draws(this.random.getOrCreateRandomFactory(Identifier.withDefaultNamespace("ore")));
        final Ore ore = new Ore(rule, draws, lowest, highest, this.result(this.state(rule.oreBlock())), this.result(this.state(rule.rawOreBlock())), this.result(this.state(rule.fillerBlock())));
        final int number = this.number(ORE, rule, () -> {
            this.oreList.add(ore);
            return new int[] {this.oreList.size() - 1};
        });
        return this.node(ORE, number, ~0, next); // the first result is NOTHING, nobody goes there
    }

    /** Between what the function lies at a height, whatever x and z are. Only knows what decides by the height alone, everything else can be anything. */
    private Interval range(final DensityFunction function, final int y) {
        return switch (function) {
            case final DensityFunctions.HolderHolder holder -> this.range(holder.function().value(), y);
            case final TracyProfiledFunction named -> this.range(named.function(), y);
            case CacheFunction(final DensityFunction input) -> this.range(input, y);
            case ConstantFunction(final float value) -> Interval.ofExact(value);
            case final GradientFunction gradient when gradient.domainAxes() == DensityFunction.AXIS_Y -> Interval.ofExact(this.random.sampleBlockValueUncached(gradient, 0, y, 0)); // its ends may hang on the heights of the world
            case RangeChoiceFunction(final DensityFunction input, final float from, final float to, final DensityFunction in, final DensityFunction out) -> {
                final Interval at = this.range(input, y);
                if (at.min() >= from && at.max() < to) {
                    yield this.range(in, y);
                }
                yield at.min() == at.max() ? this.range(out, y) : Interval.INFINITE;
            }
            default -> Interval.INFINITE;
        };
    }

    // ---- blocks that may not be carved

    /** The heights from {@link #minY} on where the rules can give a state that may not be carved, one bit each, or null. The tags may have changed since the last chunk. */
    long @Nullable [] uncarvable(final weft.worldgen.Cells cells) {
        final java.util.BitSet results = new java.util.BitSet();
        for (int i = 0; i < this.results.length; ++i) {
            if (this.results[i] >= 0 && (cells.kind(this.results[i]) & weft.worldgen.Cells.UNCARVABLE) != 0) {
                results.set(i);
            } else if (this.results[i] == BANDS) {
                for (final int band : this.bands) {
                    if ((cells.kind(band) & weft.worldgen.Cells.UNCARVABLE) != 0) {
                        results.set(i);
                    }
                }
            }
        }
        if (results.isEmpty()) {
            return null;
        }
        Uncarvable known = this.uncarvable;
        if (known == null || !known.results.equals(results)) {
            this.uncarvable = known = new Uncarvable(results, this.heights(results));
        }
        return known.heights;
    }

    private record Uncarvable(java.util.BitSet results, long[] heights) {
    }

    private volatile @Nullable Uncarvable uncarvable;

    /** The heights where one of the results may come out. A test that is not about the height alone can say both. */
    private long[] heights(final java.util.BitSet results) {
        final int words = this.height + 63 >> 6;
        final int count = this.nodes.length / 4;
        final boolean[] here = new boolean[count];
        final long[] heights = new long[words];
        for (int up = 0; up < this.height; ++up) {
            final int y = this.minY + up;
            for (int node = 0; node < count; ++node) {
                final int[] numbers = this.numbers[this.nodes[node * 4 + 1]];
                boolean yes = true;
                boolean no = true;
                switch (this.nodes[node * 4]) {
                    case GRADIENT -> {
                        yes = y <= numbers[0] || y < numbers[1];
                        no = y > numbers[0];
                    }
                    case HEIGHT -> {
                        if (numbers[1] == 0 && numbers[2] == 0) {
                            yes = y >= numbers[0];
                            no = !yes;
                        }
                    }
                    case ORE -> {
                        final Ore ore = this.ores[numbers[0]];
                        yes = false;
                        here[node] = y >= ore.lowest && y <= ore.highest && (results.get(~ore.ore) || results.get(~ore.rawOre) || results.get(~ore.filler));
                    }
                    default -> {
                    }
                }
                final boolean ore = this.nodes[node * 4] == ORE && here[node];
                here[node] = ore || yes && reaches(this.nodes[node * 4 + 2], here, results) || no && reaches(this.nodes[node * 4 + 3], here, results);
            }
            if (reaches(this.entry, here, results)) {
                heights[up >> 6] |= 1L << up;
            }
        }
        return heights;
    }

    private static boolean reaches(final int place, final boolean[] here, final java.util.BitSet results) {
        return place < 0 ? results.get(~place) : here[place];
    }

    // ---- the graph where something about the biomes is known

    /**
     * For every node: where to go on instead, then the same for its two ways.
     *
     * @param yes a bit per test of biomes that says yes for sure
     * @param no the same for no
     */
    int[] graph(final long[] yes, final long[] no) {
        final int[] nodes = this.nodes;
        final int count = nodes.length / 4;
        final int[] graph = new int[count * 3];
        for (int node = 0; node < count; ++node) {
            final int ifYes = nodes[node * 4 + 2];
            final int ifNo = nodes[node * 4 + 3];
            final int first = ifYes < 0 ? ifYes : graph[ifYes * 3];
            final int second = ifNo < 0 ? ifNo : graph[ifNo * 3];
            graph[node * 3] = node;
            graph[node * 3 + 1] = first;
            graph[node * 3 + 2] = second;
            final int kind = nodes[node * 4];
            if (kind == BIOME) {
                final int biomes = this.numbers[nodes[node * 4 + 1]][0];
                if ((yes[biomes >> 6] >>> biomes & 1L) != 0L) {
                    graph[node * 3] = first;
                } else if ((no[biomes >> 6] >>> biomes & 1L) != 0L) {
                    graph[node * 3] = second;
                }
            }
            if (first == second && kind != ORE) {
                graph[node * 3] = first;
            }
        }
        return graph;
    }

    /**
     * The graph for a chunk.
     *
     * @param any a bit per test of biomes: one of the biomes that the chunk may have is among those of the test
     * @param all the same if all of them are
     */
    int[] graphOfChunk(final long[] any, final long[] all) {
        Base base = this.base;
        if (base == null || !Arrays.equals(base.any, any) || !Arrays.equals(base.all, all)) {
            final long[] yes = new long[any.length];
            final long[] no = new long[any.length];
            for (int i = 0; i < any.length; ++i) {
                yes[i] = any[i] & all[i];
                no[i] = ~any[i];
            }
            this.base = base = new Base(any, all, this.graph(yes, no));
        }
        return base.graph;
    }

    int words() {
        return this.biomes.length + 63 >> 6;
    }

    /** A bit per test of biomes: whether the biome is among its biomes. Lists do not change, but a reload can change tags, so they are asked each time. */
    Known in(final Holder<Biome> biome) {
        final Known known = this.byBiome.get(biome);
        if (known != null) {
            boolean same = true;
            for (int i = 0; i < this.biomes.length; ++i) {
                if (!(this.biomes[i] instanceof HolderSet.Direct) && this.biomes[i].contains(biome) != ((known.biomes[i >> 6] >>> i & 1L) != 0L)) {
                    same = false;
                }
            }
            if (same) {
                return known;
            }
        }
        final long[] yes = new long[this.words()];
        final long[] no = new long[this.words()];
        for (int i = 0; i < this.biomes.length; ++i) {
            (this.biomes[i].contains(biome) ? yes : no)[i >> 6] |= 1L << i;
        }
        final Known made = new Known(yes, this.graph(yes, no));
        synchronized (this) {
            final Map<Holder<Biome>, Known> more = new IdentityHashMap<>(this.byBiome);
            more.put(biome, made);
            this.byBiome = more;
        }
        return made;
    }

    /** The graph for a biome that is not among those that the chunk was said to have. There Paper asks these first, see {@code BiomeCondition.compile}. */
    int[] graphOfStranger(final Holder<Biome> biome, final long[] any, final long[] all) {
        final long[] yes = this.in(biome).biomes.clone();
        final long[] no = new long[yes.length];
        for (int i = 0; i < yes.length; ++i) {
            yes[i] = any[i] & (yes[i] | all[i]);
            no[i] = ~yes[i];
        }
        return this.graph(yes, no);
    }
}
