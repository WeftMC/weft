package weft.worldgen.compile;

import java.lang.ref.SoftReference;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.NoiseRouter;
import net.minecraft.world.level.levelgen.densityfunction.DensityFunction;
import net.minecraft.world.level.levelgen.material.rule.ConditionRule;
import net.minecraft.world.level.levelgen.material.rule.MaterialRule;
import net.minecraft.world.level.levelgen.material.rule.OreVeinRule;
import net.minecraft.world.level.levelgen.material.rule.SequenceRule;
import org.jspecify.annotations.Nullable;
import weft.worldgen.Caches;
import weft.worldgen.States;
import weft.worldgen.Steps;

/** What the density functions of a world are after they were read: the same for all threads, never changed. */
final class World {

    /** Groups of values in the table of the columns: only for the climate, climate that the ground needs too, preliminary levels, the ground. */
    private static final int CLIMATE = 0;
    private static final int SHAPE = 1;
    private static final int LEVELS = 2;
    static final int GROUND = 3;

    /** For chunks that have older ones around them, but not next to them. What is computed with these is only good for one chunk: each of them sees other old chunks. */
    final boolean blended;
    final int minY;
    final int height;
    /** The numbers of the fluids of {@link Water}: that of the world, lava, air. */
    final int[] fluids = new int[3];
    final BlockState[] fluidStates;
    private final int seaLevel;
    private final int lavaBelow;
    private final int lavaFluid;

    final Points.Shared points;
    final Rows.Layout layout;
    final Program density;
    final Water.@Nullable Shared water;
    final boolean paperWater;
    private final Map<DensityFunction, Program> ores = new HashMap<>();
    // the levels for the surface: a constant, or the corners of cells that are this wide, or Paper's
    final int levelCell; // 0: a constant, -1: not known here
    final boolean levelAlongX;
    private final int levelPlace;
    final int levelConstant;
    // the climate, null if Minecraft may round it in two ways
    private final Node @Nullable [] climate;
    private final int[] climateGroup = new int[5];
    private final int[] climatePlace = new int[5];

    /** Tables that are only there to save work. They go when memory is short. */
    static final class Tables {

        final Rows rows;
        final Queue<Filler> idle = new ConcurrentLinkedQueue<>();
        private final Map<Program, Edges[]> edges = new HashMap<>();

        private Tables(final World world) {
            this.rows = new Rows(world.layout, world.keeps() ? 7 : 0);
            if (CompiledNoise.EDGES.enabled() && !world.blended) {
                this.add(world.density);
                world.ores.values().forEach(this::add);
            }
        }

        private void add(final Program program) {
            final Edges[] edges = new Edges[program.slabs.length];
            java.util.Arrays.setAll(edges, i -> new Edges());
            this.edges.put(program, edges);
        }

        @Nullable
        Edges edges(final Program program, final int slab) {
            final Edges[] edges = this.edges.get(program);
            return edges == null ? null : edges[slab];
        }
    }

    private volatile SoftReference<Tables> tables = new SoftReference<>(null);

    /** Values per column are the same for all chunks. */
    boolean keeps() {
        return CompiledNoise.FLAT.enabled() && !this.blended;
    }

    World(final Steps steps, final boolean blended) {
        this.blended = blended;
        final NoiseGeneratorSettings settings = steps.settings;
        final NoiseRouter router = settings.noiseRouter();
        final Reader reader = new Reader(steps.random, blended);
        this.minY = settings.noiseSettings().minY();
        this.height = settings.noiseSettings().height();
        this.seaLevel = settings.seaLevel();
        this.lavaBelow = Math.min(-54, this.seaLevel);

        if (blended && settings.aquifers().isPresent()) { // before all others: a function is read only once
            reader.far = true;
            final Aquifer.Config fluids = settings.aquifers().get();
            for (final DensityFunction function : List.of(fluids.barrierNoise(), fluids.fluidLevelFloodednessNoise(), fluids.fluidLevelSpreadNoise(), fluids.lavaNoise(), fluids.exclusion(), fluids.surfaceLevel())) {
                reader.read(function);
            }
            reader.far = false;
        }
        final Node root = reader.read(router.finalDensity());
        final List<OreVeinRule> ores = ores(settings.materialRule().value(), new ArrayList<>());
        caches(reader, settings, ores);
        final Map<DensityFunction, Node> oreRoots = new HashMap<>();
        if (CompiledNoise.ORES.enabled()) {
            for (final OreVeinRule ore : ores) {
                for (final DensityFunction function : List.of(ore.density(), ore.richness())) {
                    try {
                        oreRoots.put(function, reader.read(function));
                    } catch (final Node.Unknown unknown) {
                        CompiledNoise.LOGGER.debug("[weft] ore veins are asked block by block: {}", unknown.getMessage());
                    }
                }
            }
        }
        this.paperWater = settings.aquifers().isPresent() && !CompiledNoise.WATER.enabled();
        this.water = settings.aquifers().isPresent() && !this.paperWater
            ? new Water.Shared(settings.aquifers().get(), reader, steps.random.getOrCreateRandomFactory(Water.randomName()), settings.defaultFluid(), this.seaLevel, this.minY, this.height, LEVELS,
                this.keeps())
            : null;
        final BlockState lava = net.minecraft.world.level.block.Blocks.LAVA.defaultBlockState();
        this.fluidStates = new BlockState[] {settings.defaultFluid(), lava, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState()};
        this.lavaFluid = settings.defaultFluid() == lava ? 0 : 1;
        for (int i = 0; i < 3; ++i) {
            if (this.fluidStates[i].isAir() && this.fluidStates[i] != net.minecraft.world.level.levelgen.NoiseColumn.AIR) {
                throw new Node.Unknown("a fluid of air that is not the usual air");
            }
            this.fluids[i] = id(steps.states, this.fluidStates[i]);
        }

        final List<Node> levels = new ArrayList<>();
        Node waterLevel = null;
        if (this.water != null) {
            waterLevel = reader.read(settings.aquifers().get().surfaceLevel());
            if (waterLevel.usesY || !waterLevel.same) {
                throw new Node.Unknown("the level of the surface for the fluids");
            }
            if (waterLevel.constant()) {
                waterLevel = null;
            } else {
                levels.add(waterLevel);
            }
            this.water.constantLevel = waterLevel == null ? Mth.floor(reader.read(settings.aquifers().get().surfaceLevel()).a) : 0;
        }
        final Node surface = this.surface(reader, router.chunkSurfaceLevel());
        Node surfaceCorner = null;
        boolean alongX = true;
        if (surface == null) {
            this.levelCell = -1;
        } else if (surface.constant()) {
            this.levelCell = 0;
        } else {
            this.levelCell = (int)surface.a;
            alongX = ((int)surface.xz & DensityFunction.AXIS_X) != 0;
            surfaceCorner = surface.in[0];
            if (!levels.contains(surfaceCorner)) {
                levels.add(surfaceCorner);
            }
        }
        this.levelAlongX = alongX;
        this.levelConstant = surface != null && surface.constant() ? Mth.floor(surface.a) : 0;

        this.climate = blended ? null : this.climate(reader, router); // the biomes do not ask here
        final List<Node> onlyClimate = new ArrayList<>();
        final List<Node> shape = new ArrayList<>();
        if (this.climate != null) {
            for (int i = 0; i < 5; ++i) {
                final Node node = this.climate[i];
                if (!node.constant()) { // also what is the same everywhere but has to be computed
                    final List<Node> group = i < 2 ? onlyClimate : shape;
                    if (!group.contains(node)) {
                        group.add(node);
                    }
                }
            }
            topFlats(this.climate[5], shape);
        }

        final Points.Shared first = new Points.Shared(reader.nodes());
        final Points points = new Points(first);
        final List<Node> ground = new ArrayList<>();
        this.density = new Program(root, this.minY, this.height, GROUND, ground, points);
        for (final Map.Entry<DensityFunction, Node> ore : oreRoots.entrySet()) {
            try {
                if (!ore.getValue().level() && (ore.getKey().domainAxes() & DensityFunction.AXIS_Y) != 0) { // one without heights is asked for a volume of the height 1
                    this.ores.put(ore.getKey(), new Program(ore.getValue(), this.minY, this.height, GROUND, ground, points));
                }
            } catch (final Node.Unknown unknown) {
                CompiledNoise.LOGGER.debug("[weft] ore veins are asked block by block: {}", unknown.getMessage());
            }
        }
        this.points = first;
        this.layout = new Rows.Layout(List.of(onlyClimate, shape, levels, ground));
        this.density.place(this.layout);
        this.ores.values().forEach(program -> program.place(this.layout));
        if (waterLevel != null) {
            this.water.levelPlace = this.layout.groups[LEVELS].place(waterLevel);
        }
        this.levelPlace = surfaceCorner == null ? -1 : this.layout.groups[LEVELS].place(surfaceCorner);
        for (int i = 0; this.climate != null && i < 5; ++i) {
            this.climateGroup[i] = i < 2 ? CLIMATE : SHAPE;
            this.climatePlace[i] = this.layout.groups[this.climateGroup[i]].place(this.climate[i]);
        }
    }

    private static int id(final States states, final BlockState state) {
        final int id = states.id(state);
        if (id == States.FULL) {
            throw new Node.Unknown("too many block states");
        }
        return id;
    }

    /**
     * Here nobody fills the caches of Minecraft, and the fluids, the ore veins and the biomes of the carvers ask for single blocks as if there were none ({@link Caches}). That is the same as
     * long as no cache that is asked for a block was filled for a volume before, or its function gives the same bits either way.
     */
    private static void caches(final Reader reader, final NoiseGeneratorSettings settings, final List<OreVeinRule> ores) {
        final Set<DensityFunction> filled = new HashSet<>();
        Caches.find(settings.noiseRouter().finalDensity(), filled);
        Caches.find(settings.noiseRouter().chunkSurfaceLevel(), filled);
        settings.aquifers().ifPresent(fluids -> Caches.find(fluids.surfaceLevel(), filled));
        final Set<DensityFunction> asked = new HashSet<>();
        for (final OreVeinRule ore : ores) { // the densities too, for blocks where the noise has none
            Caches.find(ore.fillerGap(), asked);
            Caches.find(ore.density(), asked);
            Caches.find(ore.richness(), asked);
        }
        final NoiseRouter router = settings.noiseRouter();
        for (final DensityFunction function : List.of(router.temperature(), router.vegetation(), router.continents(), router.erosion(), router.depth(), router.ridges())) {
            Caches.find(function, asked); // the biome in which a carver starts
        }
        same(reader, filled, asked);
        if (settings.aquifers().isPresent()) { // where the carvers were, they are asked again after the ore veins
            for (final OreVeinRule ore : ores) {
                Caches.find(ore.density(), filled);
                Caches.find(ore.richness(), filled);
            }
            final Aquifer.Config fluids = settings.aquifers().get();
            asked.clear();
            for (final DensityFunction function : List.of(fluids.barrierNoise(), fluids.fluidLevelFloodednessNoise(), fluids.fluidLevelSpreadNoise(), fluids.lavaNoise(), fluids.exclusion())) {
                Caches.find(function, asked);
            }
            same(reader, filled, asked);
        }
    }

    private static void same(final Reader reader, final Set<DensityFunction> filled, final Set<DensityFunction> asked) {
        for (final DensityFunction function : asked) {
            if (filled.contains(function) && !reader.read(function).same) {
                throw new Node.Unknown("a cache that is filled for a chunk and asked for single blocks");
            }
        }
    }

    /** The ore veins, wherever they are in the rules of the surface. One that is not found is asked the way Paper does. */
    static List<OreVeinRule> ores(final MaterialRule rule, final List<OreVeinRule> out) {
        switch (rule) {
            case final MaterialRule.HolderHolder holder -> ores(holder.holder().value(), out);
            case final SequenceRule sequence -> sequence.sequence().forEach(inner -> ores(inner, out));
            case final ConditionRule condition -> ores(condition.thenRun(), out);
            case final OreVeinRule ore -> out.add(ore);
            default -> {
            }
        }
        return out;
    }

    private @Nullable Node surface(final Reader reader, final DensityFunction function) {
        try {
            final Node node = reader.read(function);
            if (node.constant()) {
                return node;
            }
            final boolean cells = node.op == Node.Op.INTERPOLATED && (node.a == 4.0F || node.a == 8.0F || node.a == 16.0F) && node.in[0].flat() && node.in[0].same;
            return cells ? node : null;
        } catch (final Node.Unknown unknown) {
            return null;
        }
    }

    private Node @Nullable [] climate(final Reader reader, final NoiseRouter router) {
        try {
            final Node[] nodes = {reader.read(router.temperature()), reader.read(router.vegetation()), reader.read(router.continents()), reader.read(router.erosion()), reader.read(router.ridges()),
                reader.read(router.depth())};
            for (int i = 0; i < nodes.length; ++i) {
                if (!nodes[i].same || i < 5 && nodes[i].usesY || nodes[i].open) {
                    return null;
                }
            }
            return nodes;
        } catch (final Node.Unknown unknown) {
            return null;
        }
    }

    private static void topFlats(final Node node, final List<Node> out) {
        if (node.flat()) {
            if (!out.contains(node)) {
                out.add(node);
            }
            return;
        }
        for (final Node input : node.in) {
            topFlats(input, out);
        }
    }

    // ---- while chunks are made

    Tables tables() {
        Tables tables = this.tables.get();
        if (tables == null) {
            synchronized (this) {
                tables = this.tables.get();
                if (tables == null) {
                    tables = new Tables(this);
                    this.tables = new SoftReference<>(tables);
                }
            }
        }
        return tables;
    }

    Filler take() {
        final Tables tables = this.tables();
        final Filler filler = tables.idle.poll();
        return filler != null ? filler : new Filler(this, tables);
    }

    @Nullable
    Program ore(final DensityFunction function) {
        return this.ores.get(function);
    }

    /** The number of the fluid at a height where there are no aquifers. */
    int global(final int y) {
        return y < this.lavaBelow ? y < -54 ? this.lavaFluid : 2 : y < this.seaLevel ? 0 : 2;
    }

    boolean climate(final int quartX, final int quartZ, final int minQuartY, final int count, final float[] out, final Filler filler) {
        if (this.climate == null) {
            return false;
        }
        final Rows rows = filler.rows();
        final Points points = filler.points();
        for (int i = 0; i < 5; ++i) {
            out[i] = this.climatePlace[i] < 0 ? this.climate[i].a : rows.values(quartX, quartZ, this.climateGroup[i], points)[this.climatePlace[i]];
        }
        final Rows.Group shape = this.layout.groups[SHAPE];
        final float[] values = shape.nodes.length == 0 ? null : rows.values(quartX, quartZ, SHAPE, points);
        points.move(quartX << 2, 0, quartZ << 2, true);
        for (int i = 0; i < shape.nodes.length; ++i) {
            points.put(shape.nodes[i], values[i]);
        }
        for (int i = 0; i < count; ++i) {
            points.height(minQuartY + i << 2);
            out[5 + i] = points.at(this.climate[5]);
        }
        return true;
    }

    float level(final int quartX, final int quartZ, final Rows rows, final Points points) {
        return rows.values(quartX, quartZ, LEVELS, points)[this.levelPlace];
    }
}
