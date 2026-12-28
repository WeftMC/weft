package weft.worldgen;

import org.jspecify.annotations.Nullable;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.NoiseSettings;
import net.minecraft.world.level.levelgen.RandomState;

/**
 * What Weft does by itself in the generation of one world. Hangs on the world's RandomState and goes with it, is made once, and is used by all generation threads at the same time.
 * Without a step the world goes Paper's way in this part.
 */
public final class Steps {

    private static final org.slf4j.Logger LOGGER = com.mojang.logging.LogUtils.getLogger();

    public final NoiseGeneratorSettings settings;
    public final RandomState random;
    public final States states = new States();
    private @Nullable NoiseStep noise;
    private @Nullable GroundStep ground;

    /** Looks at the settings of a world and returns null if it does not know all that is in them, or if its switch is off. */
    @FunctionalInterface
    private interface Maker<T> {
        @Nullable
        T make(Steps steps) throws ReflectiveOperationException;
    }

    private Steps(final NoiseGeneratorSettings settings, final RandomState random) {
        this.settings = settings;
        this.random = random;
        this.noise = this.make("noise", weft.worldgen.compile.CompiledNoise::make);
        this.ground = this.make("ground", weft.worldgen.ground.CompiledGround::make);
    }

    private <T> @Nullable T make(final String what, final Maker<T> maker) {
        try {
            return maker.make(this);
        } catch (final Exception | LinkageError e) {
            LOGGER.error("[weft] no {} step for this world, its chunks are generated the usual way", what, e);
            return null;
        }
    }

    public @Nullable NoiseStep noise() {
        return this.noise;
    }

    public @Nullable GroundStep ground() {
        return this.ground;
    }

    /** Null for a RandomState that was not made from settings, or not from these. */
    public static @Nullable Steps of(final NoiseGeneratorSettings settings, final RandomState random) {
        final Steps steps = of(random);
        return steps != null && steps.settings == settings ? steps : null;
    }

    public static @Nullable Steps of(final RandomState random) {
        Steps steps = random.weft$steps;
        if (steps == null && random.weft$settings != null) {
            synchronized (random) {
                steps = random.weft$steps;
                if (steps == null) {
                    steps = new Steps(random.weft$settings, random);
                    random.weft$steps = steps;
                }
            }
        }
        return steps;
    }

    /** The step for questions about places that have no chunk yet, or null. */
    public static @Nullable NoiseStep questions(final NoiseGeneratorSettings settings, final RandomState random, final LevelHeightAccessor heights) {
        final Steps steps = of(settings, random);
        if (steps == null || steps.noise == null) {
            return null;
        }
        final NoiseSettings noise = settings.noiseSettings();
        return heights.getMinY() <= noise.minY() && heights.getMinY() + heights.getHeight() >= noise.minY() + noise.height() ? steps.noise : null;
    }
}
