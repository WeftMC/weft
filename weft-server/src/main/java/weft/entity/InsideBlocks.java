package weft.entity;

import java.util.Map;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import net.minecraft.advancements.triggers.CriteriaTriggers;
import net.minecraft.advancements.triggers.EnterBlockTrigger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.server.PlayerAdvancements;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.InsideBlockEffectApplier;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.material.EmptyFluid;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.WaterFluid;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import weft.Switch;
import weft.Verify;
import weft.Weft;

/**
 * {@code Entity.checkInsideBlocks} tells every block and every fluid on the way of an entity that the entity is inside. Nearly all blocks do not
 * care: if that is true for all of them, the whole step has no effect and can be left out. Water only puts out the fire, so it is one of them for
 * an entity that does not burn.
 */
public final class InsideBlocks {

    public static final Switch SWITCH = Switch.of("inside", true);

    private static final ClassValue<Boolean> PASSIVE = new ClassValue<>() {
        @Override
        protected Boolean computeValue(final Class<?> type) {
            return ClassInfo.declaredBy(type, BlockBehaviour.class, "entityInside", BlockState.class, Level.class, BlockPos.class, Entity.class, InsideBlockEffectApplier.class, boolean.class)
                && ClassInfo.declaredBy(type, BlockBehaviour.class, "getEntityInsideCollisionShape", BlockState.class, BlockGetter.class, BlockPos.class, Entity.class);
        }
    };

    /** Also for players, who tell their advancements about every block, and for more than one movement in a tick. */
    public static final Switch PLAYERS = Switch.of("inside.players", true);

    /** For {@code Entity.weft$passiveBlocksAsked}: no passive block does anything for the entity. */
    public static final int NONE = 0;
    /** Only water does. */
    public static final int WATER = 1;
    /** Any block can. */
    public static final int ALL = 2;

    /** Longer ways go through too many blocks for one look at all of them. */
    private static final double MAX_WAY = 6.0;

    private static final ClassValue<Boolean> PLAIN_PLAYER = new ClassValue<>() {
        @Override
        protected Boolean computeValue(final Class<?> type) {
            return ClassInfo.declaredBy(type, ServerPlayer.class, "onInsideBlock", BlockState.class, BooleanSupplier.class);
        }
    };

    private InsideBlocks() {
    }

    /** What the criteria for entered blocks ask for that the player has not met yet. */
    public static int askedBy(final ServerPlayer player) {
        if (!PLAIN_PLAYER.get(player.getClass())) {
            return ALL;
        }
        final PlayerAdvancements advancements = player.getAdvancements();
        final Map<PlayerAdvancements.TriggerInstanceKey, EnterBlockTrigger.TriggerInstance> listeners = advancements.getTriggerMapForType(CriteriaTriggers.ENTER_BLOCK);
        if (listeners == null) {
            return NONE;
        }
        // Asked again when a listener came or went, which PlayerAdvancements tells. The rest is for those who do not go that way.
        if (advancements.weft$asked < 0 || advancements.weft$askedBy != listeners || advancements.weft$askedByCount != listeners.size()) {
            advancements.weft$asked = askedBy(listeners);
            advancements.weft$askedBy = listeners;
            advancements.weft$askedByCount = listeners.size();
        } else if (Weft.VERIFY) {
            Verify.check("inside.asked", advancements.weft$asked == askedBy(listeners), player::toString);
        }
        return advancements.weft$asked == WATER && !Surroundings.SWITCH.on() ? ALL : advancements.weft$asked;
    }

    private static int askedBy(final Map<PlayerAdvancements.TriggerInstanceKey, EnterBlockTrigger.TriggerInstance> listeners) {
        int asked = NONE;
        for (final EnterBlockTrigger.TriggerInstance trigger : listeners.values()) {
            if (trigger.block().isEmpty()) {
                return ALL;
            }
            for (final Holder<Block> holder : trigger.block().get()) { // several, or a tag
                final Block block = holder.value();
                if (block == Blocks.WATER) {
                    asked = WATER;
                } else if (isPassive(block)) {
                    return ALL;
                }
            }
        }
        return asked;
    }

    /** Whether blocks of this class do nothing when an entity is inside. */
    public static boolean isPassive(final Block block) {
        return PASSIVE.get(block.getClass());
    }

    /** The answer of {@link #allPassive} for an entity that did not move, if nothing has changed since. */
    public static boolean isStillPassive(final Entity entity, final Vec3 at, final boolean dry) {
        final boolean passive = Surroundings.SWITCH.on() && (at == entity.position() || at.equals(entity.position())) && Surroundings.knows(entity, dry ? Surroundings.PASSIVE_DRY : Surroundings.PASSIVE);
        if (passive && Weft.VERIFY) Verify.check("inside.still", allPassive(entity, at, at, entity.weft$boxAtPosition(), dry, false), entity::toString);
        return passive;
    }

    /**
     * True if all blocks that {@code checkInsideBlocks} would look at for this movement are loaded and do nothing. All of them lie in the box around the whole way,
     * also if it goes there one axis after the other.
     *
     * @param box contains the bounding boxes at both ends of the movement
     * @param dry there must be no water either: it puts out the fire, advancements ask for it, and it ends a fall. To all others it does nothing
     * @param fallen there must be no block either that ends a fall
     */
    public static boolean allPassive(final Entity entity, final Vec3 from, final Vec3 to, final AABB box, final boolean dry, final boolean fallen) {
        final double length = to.subtract(from).lengthSqr();
        if (!(entity.level() instanceof ServerLevel level) || !(length < MAX_WAY * MAX_WAY)) {
            return false;
        }
        // For no movement the blocks of box.deflate(1.0E-5F), whose constructor swaps the sides of a box that is smaller than that. On a way BlockGetter moves the points where
        // it enters a block by up to as much, so there is no inset then.
        final double inset = length == 0.0 ? 1.0E-5F : 0.0;
        final int minX = Mth.floor(Math.min(box.minX + inset, box.maxX - inset));
        final int minY = Mth.floor(Math.min(box.minY + inset, box.maxY - inset));
        final int minZ = Mth.floor(Math.min(box.minZ + inset, box.maxZ - inset));
        final int maxX = Mth.floor(Math.max(box.minX + inset, box.maxX - inset));
        final int maxY = Mth.floor(Math.max(box.minY + inset, box.maxY - inset));
        final int maxZ = Mth.floor(Math.max(box.minZ + inset, box.maxZ - inset));

        if (dry && (!Surroundings.SWITCH.on() || Surroundings.dryness(entity, minX, minY, minZ, maxX, maxY, maxZ) != 1)) {
            return false;
        }
        if (fallen && !endsNoFall(entity, level, minX, minY, minZ, maxX, maxY, maxZ)) {
            return false;
        }
        if (Surroundings.SWITCH.on() && Surroundings.isPassive(entity, minX, minY, minZ, maxX, maxY, maxZ)) {
            if (to == entity.position() || to.equals(entity.position())) {
                Surroundings.remember(entity, dry ? Surroundings.PASSIVE | Surroundings.PASSIVE_DRY : Surroundings.PASSIVE);
            }
            return true;
        }
        return allPassive(level, minX, minY, minZ, maxX, maxY, maxZ);
    }

    /** Whether no block of the range ends a fall as ladders and vines do. Most of those who fall have only air around them. */
    static boolean endsNoFall(final Entity entity, final ServerLevel level, final int minX, final int minY, final int minZ, final int maxX, final int maxY, final int maxZ) {
        if (Surroundings.SWITCH.on() && Surroundings.isAir(entity, minX, minY, minZ, maxX, maxY, maxZ)) {
            return true;
        }
        for (int z = minZ; z <= maxZ; ++z) {
            for (int x = minX; x <= maxX; ++x) {
                final LevelChunk chunk = level.weft$chunk(x >> 4, z >> 4);
                if (chunk == null) {
                    return false;
                }
                for (int y = minY; y <= maxY; ++y) {
                    final BlockState state = chunk.getBlockState(x, y, z);
                    if (!state.isAir() && Surroundings.endsFalls(state)) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    /** Walks the way of {@code Entity.checkInsideBlocks} after {@link #allPassive} has said yes. */
    public static void verify(final Entity entity, final Vec3 from, final Vec3 to, final Optional<Vec3> original, final boolean dry, final boolean fallen) {
        final Vec3 way = to.subtract(from);
        Vec3 at = from;
        if (original.isPresent() && way.lengthSqr() > 0.0) {
            for (final Direction.Axis axis : Direction.axisStepOrder(original.get())) {
                final double distance = way.get(axis);
                if (distance != 0.0) {
                    final Vec3 next = at.relative(axis.getPositive(), distance);
                    verify(entity, at, next, dry, fallen);
                    at = next;
                }
            }
        } else {
            verify(entity, from, to, dry, fallen);
        }
        verify(entity, to, to, dry, fallen);
    }

    private static void verify(final Entity entity, final Vec3 from, final Vec3 to, final boolean dry, final boolean fallen) {
        final Map<PlayerAdvancements.TriggerInstanceKey, EnterBlockTrigger.TriggerInstance> listeners = entity instanceof final ServerPlayer player ? player.getAdvancements().getTriggerMapForType(CriteriaTriggers.ENTER_BLOCK) : null;
        final boolean nothing = BlockGetter.forEachBlockIntersectedBetween(from, to, entity.weft$boxAt(to).deflate(1.0E-5F), (pos, step) -> {
            final BlockState state = entity.level().getBlockState(pos);
            if (state.isAir()) {
                return true;
            }
            final Fluid fluid = state.getFluidState().getType();
            if (!isPassive(state.getBlock()) || !(fluid instanceof EmptyFluid) && (dry || !(fluid instanceof WaterFluid)) || fallen && state.is(BlockTags.FALL_DAMAGE_RESETTING)) {
                return false;
            }
            if (listeners != null) {
                for (final EnterBlockTrigger.TriggerInstance trigger : listeners.values()) {
                    if (trigger.matches(state)) {
                        return false;
                    }
                }
            }
            return true;
        });
        Verify.check("inside", nothing, () -> entity + " " + from + " -> " + to);
    }

    private static boolean allPassive(final ServerLevel level, final int minX, final int minY, final int minZ, final int maxX, final int maxY, final int maxZ) {
        final int minSection = level.getMinSectionY();
        for (int chunkZ = minZ >> 4; chunkZ <= maxZ >> 4; ++chunkZ) {
            for (int chunkX = minX >> 4; chunkX <= maxX >> 4; ++chunkX) {
                final LevelChunk chunk = level.weft$chunk(chunkX, chunkZ);
                if (chunk == null) {
                    return false;
                }
                final LevelChunkSection[] sections = chunk.getSections();
                final int first = Math.max((minY >> 4) - minSection, 0);
                final int last = Math.min((maxY >> 4) - minSection, sections.length - 1);
                for (int index = first; index <= last; ++index) {
                    if (sections[index].hasOnlyAir()) {
                        continue;
                    }
                    final int sectionX = chunkX << 4;
                    final int sectionY = (index + minSection) << 4;
                    final int sectionZ = chunkZ << 4;
                    if (!allPassive(sections[index],
                        Math.max(minX - sectionX, 0), Math.max(minY - sectionY, 0), Math.max(minZ - sectionZ, 0),
                        Math.min(maxX - sectionX, 15), Math.min(maxY - sectionY, 15), Math.min(maxZ - sectionZ, 15))) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    private static boolean allPassive(final LevelChunkSection section, final int minX, final int minY, final int minZ, final int maxX, final int maxY, final int maxZ) {
        for (int y = minY; y <= maxY; ++y) {
            for (int z = minZ; z <= maxZ; ++z) {
                for (int x = minX; x <= maxX; ++x) {
                    final BlockState state = section.getStates().get(y << 8 | z << 4 | x);
                    if (!state.isAir() && !state.weft$passiveInside) {
                        return false;
                    }
                }
            }
        }
        return true;
    }
}
