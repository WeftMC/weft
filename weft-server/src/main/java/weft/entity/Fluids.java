package weft.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;
import weft.Switch;
import weft.Verify;
import weft.Weft;

/**
 * Proves from the fluid masks of the chunk sections that there is no fluid somewhere, without reading a block.
 * {@code false} proves nothing: the caller then runs the original code.
 */
public final class Fluids {

    public static final Switch SWITCH = Switch.of("fluidmask", true);

    /** The own height of a water source. */
    static final float WATER_HEIGHT = 8 / 9.0F;

    private Fluids() {
    }

    /**
     * The height that {@link net.minecraft.world.entity.EntityFluidInteraction#update} finds for water if all fluids in the box are still
     * water that does not push the entity, -1.0 if it finds none, NaN if that is not known. For an entity without a vehicle.
     */
    public static double stillWater(final Entity entity) {
        final AABB box = entity.getBoundingBox().deflate(1.0E-3);
        final int minX = Mth.floor(box.minX);
        final int minY = Mth.floor(box.minY);
        final int minZ = Mth.floor(box.minZ);
        final int maxX = Mth.ceil(box.maxX) - 1;
        final int maxY = Mth.ceil(box.maxY) - 1;
        final int maxZ = Mth.ceil(box.maxZ) - 1;
        final double height = Surroundings.waterHeight(entity, box.minY, entity.getBoundingBox().minY, minX, minY, minZ, maxX, maxY, maxZ);
        return height < 0.0 || !entity.isPushedByFluid() || Surroundings.isCalm(entity, minX, minY, minZ, maxX, maxY, maxZ) ? height : Double.NaN;
    }

    /** What the search remembers as the place of the water. Only after {@link #stillWater} has found some. */
    @Nullable
    public static BlockPos lastStillWater(final Entity entity) {
        final AABB box = entity.getBoundingBox().deflate(1.0E-3);
        return Surroundings.lastWater(entity, box.minY, Mth.floor(box.minX), Mth.floor(box.minY), Mth.floor(box.minZ), Mth.ceil(box.maxX) - 1, Mth.ceil(box.maxY) - 1, Mth.ceil(box.maxZ) - 1);
    }

    /** What a search for fluids would find if it is what the last one found: 1 for water, 0 for no fluid, no push. Otherwise -1. */
    public static int known(final Entity entity) {
        final int facts = Surroundings.facts(entity);
        if ((facts & Surroundings.FLUIDS) == 0) {
            return -1;
        }
        if ((facts & Surroundings.WET) == 0) {
            return 0;
        }
        return (facts & Surroundings.NO_FLOW) != 0 || !entity.isPushedByFluid() ? 1 : -1;
    }

    /**
     * Only after {@link #stillWater} knew the answer: 1 if the search finds the eyes in the water, 0 if not, -1 if that is not known. A source
     * reaches up to the camera if the block above it is sturdy, and the search looks for the eyes only in the blocks of the box.
     */
    public static int eyesInStillWater(final Entity entity) {
        final AABB box = entity.getBoundingBox().deflate(1.0E-3);
        final int x = entity.getBlockX();
        final int z = entity.getBlockZ();
        final double eyeY = entity.getEyeY();
        final int y = Mth.floor(eyeY);
        if (y == eyeY) {
            return -1; // between two blocks, both count
        }
        if (x < Mth.floor(box.minX) || x > Mth.ceil(box.maxX) - 1 || y < Mth.floor(box.minY) || y > Mth.ceil(box.maxY) - 1 || z < Mth.floor(box.minZ) || z > Mth.ceil(box.maxZ) - 1) {
            return 0;
        }
        final double top = Surroundings.waterTop(entity, x, y, z);
        if (Double.isNaN(top)) {
            return -1;
        }
        if (top < box.minY) { // also if there is no water
            return 0;
        }
        if (eyeY <= top) {
            return 1;
        }
        final BlockPos above = new BlockPos(x, y + 1, z);
        final BlockState state = entity.weft$blockState(above);
        return state.getBlock().hasDynamicShape() ? -1 : state.isFaceSturdy(entity.level(), above, Direction.DOWN) ? 1 : 0;
    }

    /** Whether something can change without a change of a block: the block above the eyes, and with it the answer of the search. */
    public static boolean eyesUnderMovingShape(final Entity entity) {
        if (!entity.isInWater()) {
            return false;
        }
        final double eyeY = entity.getEyeY();
        final int y = Mth.floor(eyeY);
        return (eyeY == y || eyeY - y > 0.88) && (entity.weft$blockState(new BlockPos(entity.getBlockX(), y + 1, entity.getBlockZ())).getBlock().hasDynamicShape()
            || eyeY == y && entity.weft$blockState(new BlockPos(entity.getBlockX(), y, entity.getBlockZ())).getBlock().hasDynamicShape());
    }

    /** To be called before a search, gives a value for {@link #remember}. */
    public static int observe(final Entity entity) {
        final AABB box = entity.getBoundingBox();
        return Surroundings.observe(entity, Mth.floor(box.minX) - 1, Mth.floor(box.minY) - 1, Mth.floor(box.minZ) - 1, Mth.floor(box.maxX) + 1, Mth.floor(box.maxY) + 1, Mth.floor(box.maxZ) + 1);
    }

    /** {@code Entity.fluidInteraction} is up to date, {@link #isDry} was true. */
    public static void rememberDry(final Entity entity) {
        if (Surroundings.knows(entity, Surroundings.DRY)) {
            Surroundings.remember(entity, Surroundings.FLUIDS);
        }
    }

    /** {@code Entity.fluidInteraction} is up to date. The search has found no lava, and it has not pushed the entity. */
    public static void remember(final Entity entity, final int observed) {
        Surroundings.remember(entity, observed, Surroundings.FLUIDS | (entity.isInWater() ? Surroundings.WET : 0) | (entity.isPushedByFluid() ? Surroundings.NO_FLOW : 0));
    }

    /**
     * True if {@link Entity#touchingUnloadedChunk()} is false and {@link net.minecraft.world.entity.EntityFluidInteraction#update} would only
     * read blocks without a fluid.
     */
    public static boolean isDry(final Entity entity) {
        // isPushedByFluid() and the two methods above are not called any more, a plugin may have its own
        if (!entity.weft$classInfo.serverClass() || !(entity.level() instanceof ServerLevel level)) {
            return false;
        }
        final boolean known = Surroundings.SWITCH.on() && Surroundings.knows(entity, Surroundings.DRY);
        if (known && !Weft.VERIFY) {
            return true;
        }
        final AABB box = entity.getBoundingBox();
        // the blocks of box.deflate(1.0E-3), whose constructor swaps the sides of a box that is smaller than that
        final int minX = Mth.floor(Math.min(box.minX + 1.0E-3, box.maxX - 1.0E-3));
        final int minY = Mth.floor(Math.min(box.minY + 1.0E-3, box.maxY - 1.0E-3));
        final int minZ = Mth.floor(Math.min(box.minZ + 1.0E-3, box.maxZ - 1.0E-3));
        final int maxX = Mth.ceil(Math.max(box.minX + 1.0E-3, box.maxX - 1.0E-3)) - 1;
        final int maxY = Mth.ceil(Math.max(box.minY + 1.0E-3, box.maxY - 1.0E-3)) - 1;
        final int maxZ = Mth.ceil(Math.max(box.minZ + 1.0E-3, box.maxZ - 1.0E-3)) - 1;

        final int dryness = Surroundings.SWITCH.on() ? Surroundings.dryness(entity, minX, minY, minZ, maxX, maxY, maxZ) : 0;
        if (known) Verify.check("fluid.stilldry", dryness > 0, entity::toString);
        if (dryness > 0) {
            Surroundings.remember(entity, Surroundings.DRY);
        } else if (dryness < 0 || !isDry(level, box, minX, minY, minZ, maxX, maxY, maxZ)) {
            return false;
        }
        if (Weft.VERIFY) {
            final AABB inner = box.deflate(1.0E-3);
            Verify.check("fluid.dry", !entity.touchingUnloadedChunk()
                && BlockPos.betweenClosedStream(Mth.floor(inner.minX), Mth.floor(inner.minY), Mth.floor(inner.minZ), Mth.ceil(inner.maxX) - 1, Mth.ceil(inner.maxY) - 1, Mth.ceil(inner.maxZ) - 1)
                    .allMatch(pos -> level.getFluidState(pos).isEmpty()), entity::toString);
        }
        return true;
    }

    private static boolean isDry(final ServerLevel level, final AABB box, final int minX, final int minY, final int minZ, final int maxX, final int maxY, final int maxZ) {
        // the chunks of box.inflate(1.0), they have to be loaded
        final int minChunkX = Mth.floor(box.minX - 1.0) >> 4;
        final int minChunkZ = Mth.floor(box.minZ - 1.0) >> 4;
        final int maxChunkX = Mth.ceil(box.maxX + 1.0) >> 4;
        final int maxChunkZ = Mth.ceil(box.maxZ + 1.0) >> 4;

        for (int chunkZ = minChunkZ; chunkZ <= maxChunkZ; ++chunkZ) {
            for (int chunkX = minChunkX; chunkX <= maxChunkX; ++chunkX) {
                final LevelChunk chunk = level.weft$chunk(chunkX, chunkZ);
                if (chunk == null) {
                    return false;
                }
                final int fromX = Math.max(minX - (chunkX << 4), 0);
                final int fromZ = Math.max(minZ - (chunkZ << 4), 0);
                final int toX = Math.min(maxX - (chunkX << 4), 15);
                final int toZ = Math.min(maxZ - (chunkZ << 4), 15);
                if (fromX <= toX && fromZ <= toZ && !isDry(level, chunk, fromX, minY, fromZ, toX, maxY, toZ)) {
                    return false;
                }
            }
        }
        return true;
    }

    /** x and z are local to the chunk, y is not. */
    private static boolean isDry(final ServerLevel level, final LevelChunk chunk, final int minX, final int minY, final int minZ, final int maxX, final int maxY, final int maxZ) {
        final LevelChunkSection[] sections = chunk.getSections();
        final int minSection = level.getMinSectionY();
        final int first = Math.max((minY >> 4) - minSection, 0);
        final int last = Math.min((maxY >> 4) - minSection, sections.length - 1);
        for (int index = first; index <= last; ++index) {
            final LevelChunkSection section = sections[index];
            if (section.hasOnlyAir()) {
                continue;
            }
            final long fluid = section.weft$fluidCells();
            if (fluid != 0L) {
                final int sectionY = (index + minSection) << 4;
                if ((fluid & cells(minX, Math.max(minY - sectionY, 0), minZ, maxX, Math.min(maxY - sectionY, 15), maxZ)) != 0L) {
                    return false;
                }
            }
        }
        return true;
    }

    /** The bits of {@link weft.world.CellMasks#bit(int, int, int)} for all blocks of a box, coordinates 0..15. */
    static long cells(final int minX, final int minY, final int minZ, final int maxX, final int maxY, final int maxZ) {
        final int fromX = minX >> 2;
        final int fromY = minY >> 2;
        final int fromZ = minZ >> 2;
        final long x = (0b1111L >>> (3 - ((maxX >> 2) - fromX))) << fromX;
        final long z = (0x1111L >>> (4 * (3 - ((maxZ >> 2) - fromZ)))) << (4 * fromZ);
        final long y = (0x0001_0001_0001_0001L >>> (16 * (3 - ((maxY >> 2) - fromY)))) << (16 * fromY);
        return x * z * y; // the factors have no overlapping digits, so there are no carries
    }
}
