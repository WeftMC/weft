package weft.lane;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.world.CompoundContainer;
import net.minecraft.world.Container;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.Vec3;
import org.bukkit.craftbukkit.block.CraftBlock;
import org.bukkit.craftbukkit.entity.CraftEntity;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.bukkit.event.entity.EntityEvent;
import org.bukkit.event.hanging.HangingEvent;
import org.bukkit.event.vehicle.VehicleEvent;
import org.jspecify.annotations.Nullable;
import weft.area.Here;

/**
 * Steps that have items in their hands while listeners run: a hopper takes one out, calls the event, and writes afterwards what is left. In Paper only the listeners of this event can come
 * between. With areas a listener for somebody else could, while the thread waits for its turn at the main thread, and empty a chest whose items are then written back. So the main thread does such a
 * step as a whole, from before the event until after it. It costs the area the same one call. The same is true of a hit, see {@link #hit}, of what a player does with his hands, see
 * {@link #isHands}, and of a block that breaks, see {@link #isBreak}.
 */
public final class Steps {

    private Steps() {
    }

    /** Whether the main thread has to do it, because somebody listens. In front of the lambda. */
    public static boolean isStep(final HandlerList listeners) {
        return Lane.isCall() && listeners.getRegisteredListeners().length != 0;
    }

    /** The same for a step in which two events are called. */
    public static boolean isStep(final HandlerList first, final HandlerList second) {
        return Lane.isCall() && (first.getRegisteredListeners().length != 0 || second.getRegisteredListeners().length != 0);
    }

    /**
     * On the main thread.
     *
     * @param step runs unless one of the containers has gone while the area waited
     */
    public static boolean move(final Container from, final Container to, final BooleanSupplier step) {
        return Lane.ask(() -> !isGone(from) && !isGone(to) && step.getAsBoolean());
    }

    /**
     * Whether the main thread has to carry an item from one container into another: somebody hears that, or a comparator is told of it and somebody hears that. In the middle of it the one has the item still and the other one
     * has it already, or nobody has it.
     */
    public static boolean isMove(final Container from, final Container to) {
        return Lane.isCall() && (org.bukkit.event.inventory.InventoryMoveItemEvent.getHandlerList().getRegisteredListeners().length != 0 || isTold(from) || isTold(to));
    }

    /** Whether listeners run in the middle of a change of this container, because a comparator is told of it, or because its block is written. */
    public static boolean isTold(final Container container) {
        return Lane.isCall() && tells(container);
    }

    private static boolean tells(final Container container) {
        if (container instanceof Entity) {
            return false;
        }
        if (container instanceof final CompoundContainer both) {
            return tells(both.container1) || tells(both.container2);
        }
        if (!(container instanceof final net.minecraft.world.level.block.entity.BaseContainerBlockEntity of)) { // a composter, a jukebox, a bookshelf: the block itself becomes another one
            return isAnyHeard(OF_A_CHANGE) || io.papermc.paper.event.block.CompostItemEvent.getHandlerList().getRegisteredListeners().length != 0;
        }
        if (org.bukkit.event.block.BlockPhysicsEvent.getHandlerList().getRegisteredListeners().length == 0 || of.getLevel() == null) {
            return false;
        }
        return isAtComparator(of.getLevel(), of.getBlockPos());
    }

    /** The places that {@link Level#updateNeighbourForOutputSignal} looks at. */
    static boolean isAtComparator(final Level level, final BlockPos pos) {
        for (final net.minecraft.core.Direction direction : net.minecraft.core.Direction.Plane.HORIZONTAL) {
            final BlockPos beside = pos.relative(direction);
            if (level.hasChunkAt(beside)) {
                final BlockState state = level.getBlockState(beside);
                if (state.is(net.minecraft.world.level.block.Blocks.COMPARATOR) || state.isRedstoneConductor(level, beside) && level.getBlockState(beside.relative(direction)).is(net.minecraft.world.level.block.Blocks.COMPARATOR)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** The same for the item of one slot, which has to be there still. */
    public static boolean move(final Container from, final int slot, final ItemStack item, final Container to, final BooleanSupplier step) {
        return move(from, to, () -> from.getItem(slot) == item && !item.isEmpty() && step.getAsBoolean());
    }

    /** What is called between the first question of a hit and the death. Lists, because each event has its own and an area thread asks for all of them at every hit. */
    private static final HandlerList[] OF_A_HIT = {
        org.bukkit.event.entity.EntityDamageEvent.getHandlerList(), // the ones by an entity or a block are in the same list
        io.papermc.paper.event.entity.EntityKnockbackEvent.getHandlerList(), org.bukkit.event.entity.EntityKnockbackEvent.getHandlerList(), org.bukkit.event.entity.EntityResurrectEvent.getHandlerList(),
        org.bukkit.event.entity.EntityExhaustionEvent.getHandlerList(), org.bukkit.event.player.PlayerItemDamageEvent.getHandlerList(), io.papermc.paper.event.entity.EntityDamageItemEvent.getHandlerList(), org.bukkit.event.player.PlayerItemBreakEvent.getHandlerList(),
        org.bukkit.event.player.PlayerStatisticIncrementEvent.getHandlerList(), io.papermc.paper.event.player.PlayerShieldDisableEvent.getHandlerList(), org.bukkit.event.world.GenericGameEvent.getHandlerList(),
        com.destroystokyo.paper.event.player.PlayerAttackEntityCooldownResetEvent.getHandlerList(), // in front of the writing of the health
        org.bukkit.event.player.PlayerBedLeaveEvent.getHandlerList(), org.bukkit.event.entity.EntityPoseChangeEvent.getHandlerList(), // who sleeps gets up first
        io.papermc.paper.event.player.PlayerItemGroupCooldownEvent.getHandlerList(), org.bukkit.event.block.BlockReceiveGameEvent.getHandlerList() // a shield, and a sensor that hears the hit
    };

    /** Whether the main thread has to do a hit, because somebody listens to one of its events. In front of the lambda. */
    public static boolean isHit() {
        if (Lane.isCall()) {
            for (final HandlerList listeners : OF_A_HIT) {
                if (listeners.getRegisteredListeners().length != 0) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * What can be called while a player uses, places, gives, throws or drops what he has in his hands, or breaks a block. What nearly every server listens to is in front, so there the first look is the
     * last one. One that is missing here is added when it is {@link #heard} for the first time. The array itself is never written.
     */
    private static volatile HandlerList[] ofHands = {
        org.bukkit.event.player.PlayerInteractEvent.getHandlerList(), org.bukkit.event.block.BlockPlaceEvent.getHandlerList(), org.bukkit.event.block.BlockBreakEvent.getHandlerList(),
        org.bukkit.event.player.PlayerDropItemEvent.getHandlerList(), org.bukkit.event.player.PlayerInteractEntityEvent.getHandlerList(),
        org.bukkit.event.player.PlayerSwapHandItemsEvent.getHandlerList(), org.bukkit.event.player.PlayerArmorStandManipulateEvent.getHandlerList(),
        org.bukkit.event.player.PlayerBucketEmptyEvent.getHandlerList(), org.bukkit.event.player.PlayerBucketFillEvent.getHandlerList(),
        org.bukkit.event.player.PlayerBucketEntityEvent.getHandlerList(), org.bukkit.event.entity.ProjectileLaunchEvent.getHandlerList(),
        org.bukkit.event.entity.EntityShootBowEvent.getHandlerList(), org.bukkit.event.player.PlayerFishEvent.getHandlerList(), org.bukkit.event.player.PlayerItemConsumeEvent.getHandlerList(),
        org.bukkit.event.player.PlayerItemDamageEvent.getHandlerList(), org.bukkit.event.player.PlayerItemBreakEvent.getHandlerList(),
        com.destroystokyo.paper.event.player.PlayerLaunchProjectileEvent.getHandlerList(), com.destroystokyo.paper.event.player.PlayerReadyArrowEvent.getHandlerList(),
        com.destroystokyo.paper.event.player.PlayerElytraBoostEvent.getHandlerList(), org.bukkit.event.player.PlayerRiptideEvent.getHandlerList(),
        io.papermc.paper.event.entity.EntityLoadCrossbowEvent.getHandlerList(), io.papermc.paper.event.entity.EntityDamageItemEvent.getHandlerList(),
        io.papermc.paper.event.player.PlayerItemCooldownEvent.getHandlerList(), io.papermc.paper.event.player.PlayerItemGroupCooldownEvent.getHandlerList(),
        io.papermc.paper.event.player.PlayerStopUsingItemEvent.getHandlerList(), io.papermc.paper.event.player.PlayerItemFrameChangeEvent.getHandlerList(),
        io.papermc.paper.event.player.PlayerNameEntityEvent.getHandlerList(), io.papermc.paper.event.player.PlayerFlowerPotManipulateEvent.getHandlerList(),
        io.papermc.paper.event.player.PlayerInsertLecternBookEvent.getHandlerList(), io.papermc.paper.event.player.PlayerOpenSignEvent.getHandlerList(),
        org.bukkit.event.player.PlayerSignOpenEvent.getHandlerList(), org.bukkit.event.player.PlayerHarvestBlockEvent.getHandlerList(),
        org.bukkit.event.player.PlayerShearEntityEvent.getHandlerList(), io.papermc.paper.event.block.PlayerShearBlockEvent.getHandlerList(),
        org.bukkit.event.player.PlayerUnleashEntityEvent.getHandlerList(), org.bukkit.event.entity.PlayerLeashEntityEvent.getHandlerList(),
        org.bukkit.event.player.PlayerBedEnterEvent.getHandlerList(), // PlayerInteractAtEntityEvent has the list of PlayerInteractEntityEvent since 26
        io.papermc.paper.event.player.PlayerBedFailEnterEvent.getHandlerList(), com.destroystokyo.paper.event.player.PlayerSetSpawnEvent.getHandlerList(),
        org.bukkit.event.player.PlayerStatisticIncrementEvent.getHandlerList(), com.destroystokyo.paper.event.player.PlayerAdvancementCriterionGrantEvent.getHandlerList(),
        org.bukkit.event.player.PlayerAdvancementDoneEvent.getHandlerList(), org.bukkit.event.player.PlayerRecipeDiscoverEvent.getHandlerList(),
        org.bukkit.event.player.PlayerTeleportEvent.getHandlerList(), org.bukkit.event.player.PlayerVelocityEvent.getHandlerList(), org.bukkit.event.player.PlayerExpChangeEvent.getHandlerList(),
        org.bukkit.event.player.PlayerItemMendEvent.getHandlerList(), org.bukkit.event.player.PlayerGameModeChangeEvent.getHandlerList(),
        org.bukkit.event.player.PlayerToggleFlightEvent.getHandlerList(), org.bukkit.event.player.PlayerAnimationEvent.getHandlerList(),
        org.bukkit.event.player.PlayerSpawnChangeEvent.getHandlerList(), com.destroystokyo.paper.event.player.PlayerArmorChangeEvent.getHandlerList(),
        org.bukkit.event.inventory.InventoryOpenEvent.getHandlerList(), org.bukkit.event.inventory.InventoryCloseEvent.getHandlerList(),
        com.destroystokyo.paper.event.block.AnvilDamagedEvent.getHandlerList(), com.destroystokyo.paper.event.block.BlockDestroyEvent.getHandlerList(),
        com.destroystokyo.paper.event.block.TNTPrimeEvent.getHandlerList(), org.bukkit.event.block.TNTPrimeEvent.getHandlerList(), io.papermc.paper.event.block.BellRingEvent.getHandlerList(),
        org.bukkit.event.block.BellRingEvent.getHandlerList(), io.papermc.paper.event.block.BlockBreakBlockEvent.getHandlerList(),
        io.papermc.paper.event.block.BlockBreakProgressUpdateEvent.getHandlerList(), io.papermc.paper.event.block.BlockLockCheckEvent.getHandlerList(),
        io.papermc.paper.event.block.CompostItemEvent.getHandlerList(), org.bukkit.event.entity.EntityCombustEvent.getHandlerList(), org.bukkit.event.block.BlockCanBuildEvent.getHandlerList(),
        org.bukkit.event.block.BlockDamageEvent.getHandlerList(), org.bukkit.event.block.BlockDamageAbortEvent.getHandlerList(), org.bukkit.event.block.BlockDropItemEvent.getHandlerList(),
        org.bukkit.event.block.BlockExpEvent.getHandlerList(), org.bukkit.event.block.BlockExplodeEvent.getHandlerList(), org.bukkit.event.block.BlockFadeEvent.getHandlerList(),
        org.bukkit.event.block.BlockFertilizeEvent.getHandlerList(), org.bukkit.event.block.BlockFormEvent.getHandlerList(), org.bukkit.event.block.BlockFromToEvent.getHandlerList(),
        org.bukkit.event.block.BlockGrowEvent.getHandlerList(), org.bukkit.event.block.BlockIgniteEvent.getHandlerList(), org.bukkit.event.block.BlockPhysicsEvent.getHandlerList(),
        org.bukkit.event.block.BlockRedstoneEvent.getHandlerList(), org.bukkit.event.block.BlockReceiveGameEvent.getHandlerList(), org.bukkit.event.block.BlockSpreadEvent.getHandlerList(),
        org.bukkit.event.block.CauldronLevelChangeEvent.getHandlerList(), org.bukkit.event.block.NotePlayEvent.getHandlerList(), org.bukkit.event.block.SignChangeEvent.getHandlerList(),
        org.bukkit.event.block.SpongeAbsorbEvent.getHandlerList(), org.bukkit.event.block.CampfireStartEvent.getHandlerList(), org.bukkit.event.entity.CreatureSpawnEvent.getHandlerList(),
        org.bukkit.event.entity.EntitySpawnEvent.getHandlerList(), org.bukkit.event.entity.ItemSpawnEvent.getHandlerList(), org.bukkit.event.entity.EntityChangeBlockEvent.getHandlerList(),
        org.bukkit.event.entity.EntityDropItemEvent.getHandlerList(), org.bukkit.event.entity.EntityEnterLoveModeEvent.getHandlerList(), org.bukkit.event.entity.EntityMountEvent.getHandlerList(),
        org.bukkit.event.entity.EntityDismountEvent.getHandlerList(), org.bukkit.event.entity.EntityPlaceEvent.getHandlerList(), org.bukkit.event.entity.EntityPotionEffectEvent.getHandlerList(),
        org.bukkit.event.entity.EntityTameEvent.getHandlerList(), org.bukkit.event.entity.EntityBreedEvent.getHandlerList(), org.bukkit.event.entity.EntityTransformEvent.getHandlerList(),
        org.bukkit.event.entity.EntityExplodeEvent.getHandlerList(), org.bukkit.event.entity.EntityDeathEvent.getHandlerList(), org.bukkit.event.entity.EntityTargetEvent.getHandlerList(),
        org.bukkit.event.entity.EntityRemoveEvent.getHandlerList(), org.bukkit.event.entity.EntityToggleGlideEvent.getHandlerList(), org.bukkit.event.entity.SheepDyeWoolEvent.getHandlerList(),
        org.bukkit.event.entity.VillagerAcquireTradeEvent.getHandlerList(), org.bukkit.event.entity.FoodLevelChangeEvent.getHandlerList(),
        org.bukkit.event.entity.EntityRegainHealthEvent.getHandlerList(), org.bukkit.event.hanging.HangingBreakEvent.getHandlerList(), org.bukkit.event.hanging.HangingPlaceEvent.getHandlerList(),
        org.bukkit.event.vehicle.VehicleCreateEvent.getHandlerList(), org.bukkit.event.vehicle.VehicleEnterEvent.getHandlerList(), org.bukkit.event.vehicle.VehicleExitEvent.getHandlerList(),
        org.bukkit.event.world.StructureGrowEvent.getHandlerList(), org.bukkit.event.world.GenericGameEvent.getHandlerList(), org.bukkit.event.world.LootGenerateEvent.getHandlerList(),
        com.destroystokyo.paper.event.entity.EntityAddToWorldEvent.getHandlerList(), com.destroystokyo.paper.event.entity.EntityRemoveFromWorldEvent.getHandlerList(),
        io.papermc.paper.event.entity.EntityEquipmentChangedEvent.getHandlerList(), io.papermc.paper.event.player.PlayerInventorySlotChangeEvent.getHandlerList(),
        io.papermc.paper.event.player.PlayerTrackEntityEvent.getHandlerList(), io.papermc.paper.event.player.PlayerUntrackEntityEvent.getHandlerList(),
        com.destroystokyo.paper.event.entity.PreCreatureSpawnEvent.getHandlerList(), org.bukkit.event.entity.EntityExhaustionEvent.getHandlerList(),
        com.destroystokyo.paper.event.entity.EntityPathfindEvent.getHandlerList(), com.destroystokyo.paper.event.player.PlayerUseUnknownEntityEvent.getHandlerList(),
        io.papermc.paper.event.block.BeaconActivatedEvent.getHandlerList(),
        io.papermc.paper.event.block.BeaconDeactivatedEvent.getHandlerList(), org.bukkit.event.entity.EnderDragonChangePhaseEvent.getHandlerList(),
        org.bukkit.event.server.MapInitializeEvent.getHandlerList(), org.bukkit.event.world.ChunkLoadEvent.getHandlerList(), org.bukkit.event.world.ChunkPopulateEvent.getHandlerList(),
        org.bukkit.event.world.EntitiesLoadEvent.getHandlerList(),
        // new since 1.21.4: spears, the block and the saddle that a click puts on, golems of copper, vaults, age locks, sulfur cubes
        io.papermc.paper.event.entity.EntityLungeEvent.getHandlerList(), com.destroystokyo.paper.event.player.PlayerAttackEntityCooldownResetEvent.getHandlerList(),
        io.papermc.paper.event.player.PlayerSwapWithEquipmentSlotEvent.getHandlerList(), io.papermc.paper.event.entity.EntityAttemptSpinAttackEvent.getHandlerList(),
        io.papermc.paper.event.entity.FishHookStateChangeEvent.getHandlerList(), io.papermc.paper.event.player.PlayerMapFilledEvent.getHandlerList(),
        io.papermc.paper.event.player.PlayerToggleEntityAgeLockEvent.getHandlerList(), io.papermc.paper.event.entity.EntityIgniteEvent.getHandlerList(),
        io.papermc.paper.event.entity.SulfurCubeSwallowItemEvent.getHandlerList(), io.papermc.paper.event.entity.EntityConstructEvent.getHandlerList(),
        io.papermc.paper.event.block.VaultChangeStateEvent.getHandlerList(),
        // found by the probe of 1.21.11
        io.papermc.paper.event.entity.EntityCompostItemEvent.getHandlerList(), io.papermc.paper.event.entity.EntityDyeEvent.getHandlerList(), io.papermc.paper.event.entity.EntityToggleSitEvent.getHandlerList(),
        org.bukkit.event.entity.EntityPickupItemEvent.getHandlerList(), org.bukkit.event.entity.EntityUnleashEvent.getHandlerList(), org.bukkit.event.world.PortalCreateEvent.getHandlerList(),
        org.bukkit.event.inventory.PrepareItemCraftEvent.getHandlerList()
    };

    /**
     * Whether the main thread has to do as a whole what a player does with his hands ({@link weft.area.PacketRound}). Between the event and the writing of what is left he would otherwise be there for the
     * listeners of all other areas: one that clears his inventory, as the end of a game does, would see the items come back, twice if it has given them to somebody.
     */
    public static boolean isHands() {
        if (Lane.isCall()) {
            for (final HandlerList listeners : ofHands) {
                if (listeners.getRegisteredListeners().length != 0) {
                    return true;
                }
            }
        }
        return false;
    }

    /** An area thread calls listeners in the middle of what a player does with his hands, although {@link #isHands} has found none. From now on it will. */
    static synchronized void heard(final Event event) {
        final HandlerList listeners = event.getHandlers();
        final HandlerList[] before = ofHands;
        for (final HandlerList known : before) {
            if (known == listeners) {
                return; // registered in this moment, or another thread was here first
            }
        }
        final HandlerList[] after = java.util.Arrays.copyOf(before, before.length + 1);
        after[before.length] = listeners;
        ofHands = after;
        if (weft.Weft.VERIFY) {
            weft.Verify.check("steps.hands", false, () -> event.getEventName() + " was not in the list of what is called for the hands of a player");
        }
    }

    /**
     * A hit, from the question whether somebody can be hurt to his death: what it asks first (is he alive, has he been hit just now, what does he wear) has to be true still when his health is written.
     * It costs the area the one call that the event needs anyway, and those of his exhaustion and his death are part of it. All that it touches has gates: without listeners an area thread does the same itself.
     * What a listener for somebody else does while the thread waits counts: whoever hits and dies or is taken away meanwhile hits nobody any more, and nobody is hit who has been sent to another place, or by somebody who
     * has. In Paper the hit would have come before that, or not at all. The end of a round is such an event: all fighters go back to the lobby, where a hit out of their arena would kill them once more.
     */
    public static boolean hit(final DamageSource source, final Entity target, final BooleanSupplier step) {
        final boolean[] result = new boolean[1];
        final Entity by = source.getDirectEntity();
        final Stood attacker = by == null || by == target || !isThere(by) ? null : Stood.of(by); // TNT and a creeper have gone before they explode, an arrow if its own listener has removed it: they hit all the same
        final Stood hurt = Stood.of(target);
        Lane.call(Here.now(), () -> {
            if ((attacker == null || attacker.isStill() && isThere(by)) && hurt.isStill()) {
                result[0] = step.getAsBoolean();
            }
        }, source);
        return result[0];
    }

    /**
     * A player takes something that lies there. If somebody else has killed him or sent him away while his thread waited, he takes nothing: at the end of a round all fighters are cleared and go back to the lobby, and what
     * they were standing on in the arena stays there. The rest of what he has touched in this turn stays there too, see {@code Player.aiStep}. In Paper he would have taken it before that, or not at all.
     * What his own listeners do with him changes nothing, as in Paper.
     */
    public static void touch(final Player player, final Entity thing, final Runnable step) {
        final Stood stood = Stood.of(player);
        final boolean alive = player.isAlive();
        Lane.call(() -> {
            if (player.isRemoved() || alive && !player.isAlive() || !stood.isStill()) {
                player.weft$isSentAway = true;
            } else if (!thing.isRemoved()) {
                step.run();
            }
        });
    }

    private static boolean isThere(final Entity entity) {
        return entity instanceof final LivingEntity living ? living.isAlive() : !entity.isRemoved();
    }

    /** Where somebody stood when the thread began to wait. */
    private record Stood(Entity entity, Level level, Vec3 at) {

        /** Nobody goes that far while a thread waits, in a team neither: he was sent there. */
        private static final double FAR = 8.0 * 8.0;

        static Stood of(final Entity entity) {
            return new Stood(entity, entity.level(), entity.position());
        }

        /** Main thread: whether he is there still, or not far from it. */
        boolean isStill() {
            Lane.reach(this.entity);
            return this.entity.level() == this.level && this.entity.position().distanceToSqr(this.at) <= FAR;
        }
    }

    /** What is called while a mob takes an item: its event, for what it drops for that, and for whoever has thrown it. In the middle of all of them the item is in its hand and still in the world. */
    private static final HandlerList[] OF_A_PICK_UP = {
        org.bukkit.event.entity.EntityPickupItemEvent.getHandlerList(), org.bukkit.event.entity.EntityDropItemEvent.getHandlerList(), org.bukkit.event.entity.EntitySpawnEvent.getHandlerList(),
        com.destroystokyo.paper.event.entity.EntityAddToWorldEvent.getHandlerList(), org.bukkit.event.world.GenericGameEvent.getHandlerList(), org.bukkit.event.entity.EntityRemoveEvent.getHandlerList(),
        com.destroystokyo.paper.event.player.PlayerAdvancementCriterionGrantEvent.getHandlerList(), org.bukkit.event.player.PlayerAdvancementDoneEvent.getHandlerList()
    };

    /** What is called for two animals or villagers that get a child, before both have an age again. */
    private static final HandlerList[] OF_A_BIRTH = {
        org.bukkit.event.entity.EntityBreedEvent.getHandlerList(), io.papermc.paper.event.entity.EntityFertilizeEggEvent.getHandlerList(), org.bukkit.event.player.PlayerStatisticIncrementEvent.getHandlerList(),
        com.destroystokyo.paper.event.player.PlayerAdvancementCriterionGrantEvent.getHandlerList(), org.bukkit.event.player.PlayerAdvancementDoneEvent.getHandlerList()
    };

    /** What is called while a thing breaks that is no living entity, besides those of a hit: a frame, a painting, a cart, a boat, an item. Between the first and the last of them it still has what falls out of it. */
    private static final HandlerList[] OF_A_BREAK = {
        org.bukkit.event.hanging.HangingBreakEvent.getHandlerList(), io.papermc.paper.event.player.PlayerItemFrameChangeEvent.getHandlerList(),
        org.bukkit.event.vehicle.VehicleDamageEvent.getHandlerList(), org.bukkit.event.vehicle.VehicleDestroyEvent.getHandlerList(), org.bukkit.event.entity.EntityRemoveEvent.getHandlerList()
    };

    /** Whether the main thread has to do a hit on such a thing as a whole: two arrows, or two explosions, can come to it in the same tick. In front of the lambda. */
    public static boolean isBroken() {
        return isHit() || Lane.isCall() && isAnyHeard(OF_A_BREAK);
    }

    /** Whether the main thread has to let a mob take an item as a whole, because somebody listens to something in the middle of it. In front of the lambda. */
    public static boolean isPickUp() {
        return Lane.isCall() && isAnyHeard(OF_A_PICK_UP);
    }

    /** The same for a birth: somebody else could get a child with the same partner while the listeners run. */
    public static boolean isBirth() {
        return Lane.isCall() && isAnyHeard(OF_A_BIRTH);
    }

    private static boolean isAnyHeard(final HandlerList[] lists) {
        for (final HandlerList listeners : lists) {
            if (listeners.getRegisteredListeners().length != 0) {
                return true;
            }
        }
        return false;
    }

    /**
     * What is called for the things that fall out of a block, and for the burning TNT that it becomes: they come into the world before the block has gone. A listener for somebody else that breaks the same
     * block in between would have its items twice.
     */
    private static final HandlerList[] OF_WHAT_FALLS_OUT = {
        org.bukkit.event.entity.EntitySpawnEvent.getHandlerList(), // items, experience and mobs are in the same list
        com.destroystokyo.paper.event.entity.EntityAddToWorldEvent.getHandlerList(), org.bukkit.event.world.GenericGameEvent.getHandlerList()
    };

    /** Whether the main thread has to break a block as a whole, from the look at it until it has gone, because somebody listens to the event or to what falls out. In front of the lambda. */
    public static boolean isBreak(final HandlerList event) {
        return isStep(event) || isBreak();
    }

    /** The same for a block that has no event of its own. */
    public static boolean isBreak() {
        if (Lane.isCall()) {
            for (final HandlerList listeners : OF_WHAT_FALLS_OUT) {
                if (listeners.getRegisteredListeners().length != 0) {
                    return true;
                }
            }
        }
        return false;
    }

    public static boolean isBreak(final HandlerList first, final HandlerList second) {
        return isBreak(first) || isStep(second);
    }

    /** What is called while a dispenser places, lights, cuts or waters something, besides what falls out and what flies: its item is still in its slot then. */
    private static final HandlerList[] OF_A_DISPENSER = {
        org.bukkit.event.block.BlockDispenseEvent.getHandlerList(), io.papermc.paper.event.block.BlockPreDispenseEvent.getHandlerList(), // the one for armor is in the first list
        org.bukkit.event.block.BlockPhysicsEvent.getHandlerList(), org.bukkit.event.block.BlockIgniteEvent.getHandlerList(), org.bukkit.event.block.TNTPrimeEvent.getHandlerList(),
        com.destroystokyo.paper.event.block.TNTPrimeEvent.getHandlerList(), org.bukkit.event.block.BlockFertilizeEvent.getHandlerList(), org.bukkit.event.world.StructureGrowEvent.getHandlerList(),
        org.bukkit.event.block.BlockShearEntityEvent.getHandlerList(), org.bukkit.event.entity.EntityDropItemEvent.getHandlerList(), org.bukkit.event.vehicle.VehicleCreateEvent.getHandlerList(),
        com.destroystokyo.paper.event.block.BlockDestroyEvent.getHandlerList(), io.papermc.paper.event.block.BlockBreakBlockEvent.getHandlerList(), org.bukkit.event.block.BlockReceiveGameEvent.getHandlerList()
    };

    /** Whether the main thread has to do as a whole what a dispenser does. A shulker box that it has placed would otherwise be there twice, with all that is in it, if a listener for somebody else breaks the dispenser. */
    public static boolean isDispense() {
        return isBreak() || Lane.isCall() && isAnyHeard(OF_A_DISPENSER);
    }

    /** What is called while a block is written: for those beside it, and for whoever hears of it. */
    private static final HandlerList[] OF_A_CHANGE = {
        org.bukkit.event.block.BlockPhysicsEvent.getHandlerList(), org.bukkit.event.world.GenericGameEvent.getHandlerList(), org.bukkit.event.block.BlockReceiveGameEvent.getHandlerList()
    };

    /**
     * Whether the main thread has to do a step as a whole that writes a block before it writes what belongs to it, because somebody listens to that: a silverfish is in the stone before it has left the world, and if it
     * died in between it would be there twice. In front of the lambda.
     */
    public static boolean isChange() {
        return Lane.isCall() && isAnyHeard(OF_A_CHANGE);
    }

    public static boolean isChange(final HandlerList event) {
        return isStep(event) || isChange();
    }

    /**
     * A mob lets fall what it holds. The item comes into the world first, with its events, and leaves the hand afterwards. If a listener for somebody else has killed the mob or taken the item while the thread waited, nothing
     * is left to do: it has fallen already.
     */
    public static void drop(final LivingEntity mob, final net.minecraft.world.entity.EquipmentSlot hand, final ItemStack held, final Runnable step) {
        if (!isBreak(org.bukkit.event.entity.EntityDropItemEvent.getHandlerList())) {
            step.run();
            return;
        }
        final boolean alive = mob.isAlive();
        Lane.call(() -> {
            if (!mob.isRemoved() && mob.isAlive() == alive && mob.getItemBySlot(hand) == held && !held.isEmpty()) {
                step.run();
            }
        });
    }

    /** The same for TNT that begins to burn. */
    public static boolean isPrime() {
        return isBreak(org.bukkit.event.block.TNTPrimeEvent.getHandlerList(), com.destroystokyo.paper.event.block.TNTPrimeEvent.getHandlerList());
    }

    /**
     * On the main thread.
     *
     * @param step runs unless somebody has broken the block or put another one there while the area waited
     */
    public static boolean atBlock(final Level level, final BlockPos pos, final Block block, final BooleanSupplier step) {
        return Lane.ask(() -> level.getBlockState(pos).is(block) && step.getAsBoolean());
    }

    /**
     * Whom an event is about that is put down now, if it is a thing or a mob in the world: if a listener for somebody else removes it before its turn comes, nothing happens to it any more. A chest cart
     * would break twice otherwise. Not for players, unless they regain health: what they have done counts also if they leave. And not if it is about somebody who gets off: cancelled that means that he stays.
     */
    @Nullable
    static Entity subject(final Event event) {
        if (!(event instanceof Cancellable) || event instanceof org.bukkit.event.vehicle.VehicleExitEvent || event instanceof org.bukkit.event.entity.EntityDismountEvent) {
            return null;
        }
        final org.bukkit.entity.Entity about = event instanceof final EntityEvent of ? of.getEntity() : event instanceof final VehicleEvent of ? of.getVehicle() : event instanceof final HangingEvent of ? of.getEntity() : null;
        final Entity entity = about instanceof final CraftEntity made ? made.getHandle() : null;
        // who has died in between gets no health any more: he would be alive behind his death, and could not come back
        return entity == null || entity instanceof Player && !(event instanceof org.bukkit.event.entity.EntityRegainHealthEvent) || !entity.valid || entity.isRemoved() ? null : entity;
    }

    /** Whether no listener has cancelled this event, but the place that it is about has changed while the area waited. For those who have to look at it once more, because nobody else will: a piston that does not move stands still. */
    public static boolean isRefused(final Event event) {
        final Here here = Lane.isCall() ? Here.orNull() : null;
        if (here == null || here.refused != event) {
            return false;
        }
        here.refused = null;
        return true;
    }

    /** A place that an event is about, and what the area thread has seen there; what a piston moves, a tree, a sponge or a portal writes beside it. */
    record Ground(Level level, BlockPos pos, BlockState state, List<Ground> moved) {

        /** Main thread, when the turn of the event has come: whether somebody else has changed it while the area waited. */
        boolean isOther() {
            if (this.level.getBlockState(this.pos) != this.state) {
                return true;
            }
            for (int i = 0; i < this.moved.size(); ++i) {
                if (this.moved.get(i).isOther()) {
                    return true;
                }
            }
            return false;
        }

        /** What this event announces does not happen. See {@link #isRefused}. */
        void refuse(final Event event) {
            if (event instanceof final org.bukkit.event.block.BlockRedstoneEvent current) { // it can not be cancelled, and who calls it writes only if he gets what he has asked for
                current.setNewCurrent(current.getOldCurrent());
            } else {
                ((Cancellable)event).setCancelled(true);
            }
        }
    }

    /**
     * The place of an event that announces a block and is followed by writing it: a crop that grows, coral that dies, an ore that goes out, what a mob takes or puts down, what somebody stands on or in. If a listener for somebody else has taken
     * the old block before the turn of the event comes, it would be written back, and be there twice; if he has put another one there, that would be lost. After the event nobody comes in between, see {@link Lane}.
     * Only those where nothing is lost if they do not happen. Blocks that break, and that fall and land, are steps of their own. Daylight detectors, targets and sculk sensors that calm down
     * write themselves whatever the current is: they look at the place once more.
     */
    static @Nullable Ground ground(final Event event) {
        final org.bukkit.block.Block about;
        List<org.bukkit.block.Block> moved = List.of();
        List<org.bukkit.block.BlockState> written = List.of();
        if (event instanceof final org.bukkit.event.block.BlockEvent of) { // what forms and what spreads are growing too
            about = event instanceof org.bukkit.event.block.BlockGrowEvent || event instanceof org.bukkit.event.block.BlockFadeEvent || event instanceof org.bukkit.event.block.BlockRedstoneEvent
                || event instanceof org.bukkit.event.block.BlockIgniteEvent || event instanceof org.bukkit.event.block.BlockBurnEvent || event instanceof org.bukkit.event.block.BlockPistonEvent
                || event instanceof org.bukkit.event.block.MoistureChangeEvent || event instanceof org.bukkit.event.block.FluidLevelChangeEvent || event instanceof org.bukkit.event.block.CauldronLevelChangeEvent || event instanceof org.bukkit.event.block.SpongeAbsorbEvent
                || event instanceof org.bukkit.event.block.BlockFertilizeEvent || event instanceof org.bukkit.event.block.LeavesDecayEvent || event instanceof io.papermc.paper.event.block.VaultChangeStateEvent ? of.getBlock() : null;
            if (event instanceof final org.bukkit.event.block.BlockPistonExtendEvent piston) {
                moved = piston.getBlocks();
            } else if (event instanceof final org.bukkit.event.block.BlockPistonRetractEvent piston) {
                moved = piston.getBlocks();
            } else if (event instanceof final org.bukkit.event.block.SpongeAbsorbEvent sponge) {
                written = sponge.getBlocks();
            } else if (event instanceof final org.bukkit.event.block.BlockFertilizeEvent fertilized) {
                written = fertilized.getBlocks();
            } else if (event instanceof final org.bukkit.event.block.BlockSpreadEvent spread) {
                moved = List.of(spread.getSource()); // nothing grows from what has gone
            }
        } else if (event instanceof final org.bukkit.event.entity.EntityChangeBlockEvent of) {
            about = of.getBlock();
        } else if (event instanceof final org.bukkit.event.entity.EntityEnterBlockEvent of) {
            about = of.getBlock();
        } else if (event instanceof final org.bukkit.event.entity.EntityInteractEvent of) { // who stands on a plate, an egg, a field
            about = of.getBlock();
        } else if (event instanceof final io.papermc.paper.event.entity.EntityInsideBlockEvent of) {
            about = of.getBlock();
        } else if (event instanceof final org.bukkit.event.world.StructureGrowEvent of) {
            about = of.getLocation().getBlock();
            written = of.getBlocks();
        } else if (event instanceof final org.bukkit.event.world.PortalCreateEvent of && !of.getBlocks().isEmpty()) {
            about = of.getBlocks().get(0).getBlock();
            written = of.getBlocks();
        } else {
            about = null;
        }
        if (!(about instanceof final CraftBlock block) || !(block.getLevel() instanceof final Level level)) {
            return null;
        }
        final org.bukkit.block.BlockFace to = event instanceof final org.bukkit.event.block.BlockPistonEvent piston && (!moved.isEmpty() || piston instanceof org.bukkit.event.block.BlockPistonExtendEvent) ? piston.getDirection() : null;
        final List<Ground> also = to == null && moved.isEmpty() && written.isEmpty() ? List.of() : new ArrayList<>(2 * moved.size() + written.size() + 1);
        if (event instanceof org.bukkit.event.block.BlockPistonExtendEvent) {
            goes(also, level, block.getPosition(), to); // the head
        }
        for (int i = 0; i < moved.size(); ++i) {
            final BlockPos pos = ((CraftBlock)moved.get(i)).getPosition();
            final BlockState state = level.getBlockState(pos);
            if (!(event instanceof org.bukkit.event.block.BlockPistonEvent) || state.getPistonPushReaction() != PushReaction.DESTROY) { // those are looked at once more when they break
                also.add(new Ground(level, pos, state, List.of()));
                if (to != null) {
                    goes(also, level, pos, to);
                }
            }
        }
        for (int i = 0; i < written.size(); ++i) { // the leaves of a tree, the water around a sponge, a portal: a chest that somebody else has put there meanwhile would be lost
            final BlockPos pos = ((org.bukkit.craftbukkit.block.CraftBlockState)written.get(i)).getPosition();
            also.add(new Ground(level, pos, level.getBlockState(pos), List.of()));
        }
        return new Ground(level, block.getPosition(), level.getBlockState(block.getPosition()), also);
    }

    /** What a piston moves is written where it goes to, whatever stands there by then. What breaks there is looked at once more when it breaks. */
    private static void goes(final List<Ground> also, final Level level, final BlockPos from, final org.bukkit.block.BlockFace to) {
        final BlockPos pos = from.offset(to.getModX(), to.getModY(), to.getModZ());
        final BlockState state = level.getBlockState(pos);
        if (state.getPistonPushReaction() != PushReaction.DESTROY) {
            also.add(new Ground(level, pos, state, List.of()));
        }
    }

    private static boolean isGone(final Container container) {
        return switch (container) {
            case final BlockEntity block -> block.isRemoved();
            case final Entity entity -> entity.isRemoved();
            case final CompoundContainer both -> isGone(both.container1) || isGone(both.container2);
            case final net.minecraft.world.level.block.ComposterBlock.InputContainer composter -> composter.weft$isGone();
            case final net.minecraft.world.level.block.ComposterBlock.OutputContainer composter -> composter.weft$isGone(); // somebody else has taken the bone meal
            default -> false;
        };
    }
}
