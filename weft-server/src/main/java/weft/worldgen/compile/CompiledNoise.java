package weft.worldgen.compile;

import java.util.function.Predicate;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.blending.Blender;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import weft.Switch;
import weft.worldgen.NoiseStep;
import weft.worldgen.Steps;
import weft.worldgen.Terrain;

/**
 * The noise step of a world whose density functions are known: they are read once ({@link Reader}) and become a plan ({@link Program}) that computes noise only where a block depends on it
 * ({@link Work}).
 */
public final class CompiledNoise implements NoiseStep {

    static final Logger LOGGER = com.mojang.logging.LogUtils.getLogger();

    public static final Switch SWITCH = Switch.of("gen.compile", true);
    /** Cells that are solid or open as a whole, by the limits of their corners. Off: all blocks from exact corners. */
    static final Switch CELLS = Switch.of("gen.opencells", true, SWITCH);
    /** A noise is left out where the limits of others say enough. Off: all noises at each corner that is asked for. */
    static final Switch SHORTCUTS = Switch.of("gen.shortcuts", true, SWITCH);
    /** Values per column are kept in a table for neighbour chunks and other questions. Off: only for one chunk. */
    static final Switch FLAT = Switch.of("gen.flatnoise", true, SWITCH);
    /** What is known about the edges of a chunk is left to its neighbours. */
    static final Switch EDGES = Switch.of("gen.edges", true, SWITCH);
    static final Switch WATER = Switch.of("gen.aquifer", true, SWITCH);
    /** What structures add only in cells that they reach. */
    static final Switch BEARDS = Switch.of("gen.beardcells", true, SWITCH);
    static final Switch HEIGHTS = Switch.of("gen.baseheight", true, SWITCH);
    /** The densities of ore veins by cells. */
    static final Switch ORES = Switch.of("gen.orecells", true, SWITCH);

    /** Chunks with older ones around them, as long as these only change the height of the ground. Off: Paper's noise there. */
    static final Switch BLENDED = Switch.of("gen.blendnoise", true, SWITCH);

    private final Steps steps;
    private final World world;
    /** Made when the first chunk needs it: most worlds have no old chunks. Null and known: Paper's way. */
    private @Nullable World blended;
    private volatile boolean blendedKnown;

    private CompiledNoise(final Steps steps, final World world) {
        this.steps = steps;
        this.world = world;
    }

    /** Null: Paper's way. */
    public static @Nullable NoiseStep make(final Steps steps) throws ReflectiveOperationException {
        if (!SWITCH.enabled()) {
            return null;
        }
        try {
            return new CompiledNoise(steps, new World(steps, false));
        } catch (final Node.Unknown unknown) {
            LOGGER.info("[weft] the noise of a world is computed the usual way, it uses something that is not known here: {}", unknown.getMessage());
            return null;
        }
    }

    @Override
    public @Nullable InChunk fill(final Terrain terrain) {
        final InChunk chunk = this.inChunk(terrain);
        if (chunk != null) {
            ((Filler)chunk).fill(terrain);
        }
        return chunk;
    }

    @Override
    public @Nullable InChunk inChunk(final Terrain terrain) {
        final World world = SWITCH.on() ? this.world(terrain.blender) : null;
        if (world == null) {
            return null;
        }
        final Filler filler = world.take();
        filler.begin(terrain);
        return filler;
    }

    /** Null: Paper's way. */
    private @Nullable World world(final Blender blender) {
        if (blender.isEmpty()) {
            return this.world;
        }
        if (!BLENDED.on()) {
            return null;
        }
        return switch (blender.weft$changes()) {
            case NOTHING -> this.world;
            case HEIGHTS -> this.blended();
            case ALL -> null;
        };
    }

    private @Nullable World blended() {
        if (!this.blendedKnown) {
            synchronized (this) {
                if (!this.blendedKnown) {
                    try {
                        this.blended = new World(this.steps, true);
                    } catch (final Node.Unknown unknown) {
                        LOGGER.info("[weft] the noise near old chunks is computed the usual way, it uses something that is not known here: {}", unknown.getMessage());
                    }
                    this.blendedKnown = true;
                }
            }
        }
        return this.blended;
    }

    @Override
    public int baseHeight(final int x, final int z, final Predicate<BlockState> stop) {
        if (!HEIGHTS.on() || this.world.paperWater) {
            return UNKNOWN;
        }
        final Filler filler = this.world.take();
        try {
            return filler.baseHeight(x, z, stop);
        } finally {
            filler.done();
        }
    }

    @Override
    public boolean baseColumn(final int x, final int z, final BlockState[] column) {
        if (!HEIGHTS.on() || this.world.paperWater || column.length != this.world.height) {
            return false;
        }
        final Filler filler = this.world.take();
        try {
            filler.baseColumn(x, z, column);
            return true;
        } finally {
            filler.done();
        }
    }

    @Override
    public boolean climate(final int quartX, final int quartZ, final int minQuartY, final int count, final float[] out) {
        final Filler filler = this.world.take();
        try {
            filler.begin(quartX >> 2 << 4, quartZ >> 2 << 4);
            return this.world.climate(quartX, quartZ, minQuartY, count, out, filler);
        } finally {
            filler.done();
        }
    }
}
