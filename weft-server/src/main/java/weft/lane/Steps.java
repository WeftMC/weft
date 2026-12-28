package weft.lane;

import java.util.function.BooleanSupplier;
import javax.annotation.Nullable;
import net.minecraft.world.CompoundContainer;
import net.minecraft.world.Container;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.bukkit.craftbukkit.entity.CraftEntity;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.bukkit.event.entity.EntityEvent;
import org.bukkit.event.hanging.HangingEvent;
import org.bukkit.event.vehicle.VehicleEvent;
import weft.area.Here;

/**
 * Steps that have items in their hands while listeners run: a hopper takes one out, calls the event, and writes afterwards what is left. In Paper only the listeners of this event can come
 * between. With areas a listener for somebody else could, while the thread waits for its turn at the main thread, and empty a chest whose items are then written back. So the main thread does such a
 * step as a whole, from before the event until after it. It costs the area the same one call. The same is true of a hit, see {@link #hit}, and of what a player does with his hands, see {@link #isHands}.
 */
public final class Steps {

    private Steps() {
    }

    /** Whether the main thread has to do it, because somebody listens. In front of the lambda. */
    public static boolean isStep(final HandlerList listeners) {
        return Lane.isCall() && listeners.getRegisteredListeners().length != 0;
    }

    public static boolean isStep(final HandlerList first, final HandlerList second) {
        return Lane.isCall() && (first.getRegisteredListeners().length != 0 || second.getRegisteredListeners().length != 0);
    }

    /** What is called between the first question of a hit and the death. Lists, because each event has its own and an area thread asks for all of them at every hit. */
    private static final HandlerList[] OF_A_HIT = {
        org.bukkit.event.entity.EntityDamageEvent.getHandlerList(), // the ones by an entity or a block are in the same list
        io.papermc.paper.event.entity.EntityKnockbackEvent.getHandlerList(), org.bukkit.event.entity.EntityKnockbackEvent.getHandlerList(), org.bukkit.event.entity.EntityResurrectEvent.getHandlerList(),
        org.bukkit.event.entity.EntityExhaustionEvent.getHandlerList(), org.bukkit.event.player.PlayerItemDamageEvent.getHandlerList(), org.bukkit.event.player.PlayerItemBreakEvent.getHandlerList(),
        org.bukkit.event.player.PlayerStatisticIncrementEvent.getHandlerList(), io.papermc.paper.event.player.PlayerShieldDisableEvent.getHandlerList(), org.bukkit.event.world.GenericGameEvent.getHandlerList(),
        com.destroystokyo.paper.event.player.PlayerAttackEntityCooldownResetEvent.getHandlerList() // in front of the writing of the health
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
        org.bukkit.event.player.PlayerInteractAtEntityEvent.getHandlerList(), org.bukkit.event.player.PlayerBedEnterEvent.getHandlerList(),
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
        com.destroystokyo.paper.event.entity.CreeperIgniteEvent.getHandlerList(), io.papermc.paper.event.block.BeaconActivatedEvent.getHandlerList(),
        io.papermc.paper.event.block.BeaconDeactivatedEvent.getHandlerList(), org.bukkit.event.entity.EnderDragonChangePhaseEvent.getHandlerList(),
        org.bukkit.event.server.MapInitializeEvent.getHandlerList(), org.bukkit.event.world.ChunkLoadEvent.getHandlerList(), org.bukkit.event.world.ChunkPopulateEvent.getHandlerList(),
        org.bukkit.event.world.EntitiesLoadEvent.getHandlerList()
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
     * On the main thread.
     *
     * @param step runs unless one of the containers has gone while the area waited
     */
    public static boolean move(final Container from, final Container to, final BooleanSupplier step) {
        return Lane.ask(() -> !isGone(from) && !isGone(to) && step.getAsBoolean());
    }

    /** The same for the item of one slot, which has to be there still. */
    public static boolean move(final Container from, final int slot, final ItemStack item, final Container to, final BooleanSupplier step) {
        return move(from, to, () -> from.getItem(slot) == item && !item.isEmpty() && step.getAsBoolean());
    }

    /**
     * A hit, from the question whether somebody can be hurt to his death: what it asks first (is he alive, has he been hit just now, what does he wear) has to be true still when his health is written.
     * It costs the area the one call that the event needs anyway, and those of his exhaustion and his death are part of it. All that it touches has gates: without listeners an area thread does the same itself.
     */
    public static boolean hit(final DamageSource source, final BooleanSupplier step) {
        final boolean[] result = new boolean[1];
        Lane.call(Here.now(), () -> result[0] = step.getAsBoolean(), source);
        return result[0];
    }

    /**
     * Whom an event is about that is put down now, if it is a thing or a mob in the world: if a listener for somebody else removes it before its turn comes, nothing happens to it any more. A chest cart
     * would break twice otherwise. Not for players: what they have done counts also if they leave. And not if it is about somebody who gets off: cancelled that means that he stays.
     */
    @Nullable
    static Entity subject(final Event event) {
        if (!(event instanceof Cancellable) || event instanceof org.bukkit.event.vehicle.VehicleExitEvent || event instanceof org.bukkit.event.entity.EntityDismountEvent) {
            return null;
        }
        final org.bukkit.entity.Entity about = event instanceof final EntityEvent of ? of.getEntity() : event instanceof final VehicleEvent of ? of.getVehicle() : event instanceof final HangingEvent of ? of.getEntity() : null;
        final Entity entity = about instanceof final CraftEntity made ? made.getHandle() : null;
        return entity == null || entity instanceof Player || !entity.valid || entity.isRemoved() ? null : entity;
    }

    private static boolean isGone(final Container container) {
        return switch (container) {
            case final BlockEntity block -> block.isRemoved();
            case final Entity entity -> entity.isRemoved();
            case final CompoundContainer both -> isGone(both.container1) || isGone(both.container2);
            default -> false;
        };
    }
}
