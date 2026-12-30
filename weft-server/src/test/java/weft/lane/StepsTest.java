package weft.lane;

import io.papermc.paper.configuration.GlobalConfiguration;
import io.papermc.paper.event.entity.EntityInsideBlockEvent;
import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.vehicle.boat.Boat;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.bukkit.Location;
import org.bukkit.TreeType;
import org.bukkit.World;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.BlockData;
import org.bukkit.craftbukkit.block.CraftBlock;
import org.bukkit.craftbukkit.block.CraftBlockState;
import org.bukkit.craftbukkit.entity.CraftBoat;
import org.bukkit.craftbukkit.entity.CraftEnderDragon;
import org.bukkit.craftbukkit.entity.CraftLivingEntity;
import org.bukkit.craftbukkit.entity.CraftPlayer;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.event.block.BlockFadeEvent;
import org.bukkit.event.block.BlockFertilizeEvent;
import org.bukkit.event.block.BlockFormEvent;
import org.bukkit.event.block.BlockGrowEvent;
import org.bukkit.event.block.BlockPhysicsEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockRedstoneEvent;
import org.bukkit.event.block.BlockSpreadEvent;
import org.bukkit.event.block.FluidLevelChangeEvent;
import org.bukkit.event.block.MoistureChangeEvent;
import org.bukkit.event.block.SpongeAbsorbEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityDismountEvent;
import org.bukkit.event.entity.EntityInteractEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.EntityRegainHealthEvent;
import org.bukkit.event.vehicle.VehicleDestroyEvent;
import org.bukkit.event.vehicle.VehicleExitEvent;
import org.bukkit.event.world.PortalCreateEvent;
import org.bukkit.event.world.StructureGrowEvent;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import weft.entity.Unsafely;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StepsTest {

    /** An event whose thing has gone while it waited is over before it is called, and counts as cancelled. If somebody gets off that would mean that he stays on what has gone. */
    @Test
    void whoGetsOffIsAskedEvenIfTheVehicleHasGone() throws ReflectiveOperationException {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        final Boat boat = Unsafely.allocate(Boat.class);
        boat.valid = true;
        final CraftBoat vehicle = Mockito.mock(CraftBoat.class);
        Mockito.when(vehicle.getHandle()).thenReturn(boat);
        final CraftLivingEntity rider = Mockito.mock(CraftLivingEntity.class);
        assertSame(boat, Steps.subject(new VehicleDestroyEvent(vehicle, null, null)));
        assertNull(Steps.subject(new VehicleExitEvent(vehicle, rider)));
        assertNull(Steps.subject(new EntityDismountEvent(vehicle, vehicle)));
    }

    /** Whoever has died while the event of his health waited gets none: he would be alive behind his death, and his button to come back would do nothing. What else a player has done counts also if he has gone. */
    @Test
    void whoHasDiedMeanwhileGetsNoHealth() throws ReflectiveOperationException {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        final ServerPlayer player = Unsafely.allocate(ServerPlayer.class);
        player.valid = true;
        final CraftPlayer who = Mockito.mock(CraftPlayer.class);
        Mockito.when(who.getHandle()).thenReturn(player);
        assertSame(player, Steps.subject(new EntityRegainHealthEvent(who, 1.0, EntityRegainHealthEvent.RegainReason.SATIATED)));
        assertNull(Steps.subject(new EntityPickupItemEvent(who, Mockito.mock(org.bukkit.entity.Item.class), 0)));
    }

    /** The same for the dragon and its crystals. */
    @Test
    void theDragonIsNotHealedBehindItsDeath() throws ReflectiveOperationException {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        final EnderDragon dragon = Unsafely.allocate(EnderDragon.class);
        dragon.valid = true;
        final CraftEnderDragon what = Mockito.mock(CraftEnderDragon.class);
        Mockito.when(what.getHandle()).thenReturn(dragon);
        assertSame(dragon, Steps.subject(new EntityRegainHealthEvent(what, 1.0, EntityRegainHealthEvent.RegainReason.ENDER_CRYSTAL)));
        dragon.valid = false;
        assertNull(Steps.subject(new EntityRegainHealthEvent(what, 1.0, EntityRegainHealthEvent.RegainReason.ENDER_CRYSTAL)));
    }

    /** A comparator beside a chest, or behind a block beside it, is told of what is moved: only there the server thread does a move as a whole for those who listen to block physics. */
    @Test
    void aComparatorBesideAChestIsFound() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        final Level level = Mockito.mock(Level.class);
        final Map<BlockPos, BlockState> blocks = new HashMap<>();
        Mockito.when(level.getBlockState(Mockito.any())).thenAnswer(asked -> blocks.getOrDefault(asked.<BlockPos>getArgument(0), Blocks.AIR.defaultBlockState()));
        Mockito.when(level.hasChunkAt(Mockito.any(BlockPos.class))).thenReturn(true);
        final BlockState comparator = Blocks.COMPARATOR.defaultBlockState();
        assertFalse(Steps.isAtComparator(level, BlockPos.ZERO));
        for (final Direction direction : Direction.values()) {
            blocks.put(BlockPos.ZERO.relative(direction), comparator);
            assertEquals(direction.getAxis().isHorizontal(), Steps.isAtComparator(level, BlockPos.ZERO), direction::toString);
            blocks.clear();
            blocks.put(BlockPos.ZERO.relative(direction, 2), comparator);
            assertFalse(Steps.isAtComparator(level, BlockPos.ZERO), "nothing between them");
            blocks.put(BlockPos.ZERO.relative(direction), Blocks.STONE.defaultBlockState());
            assertEquals(direction.getAxis().isHorizontal(), Steps.isAtComparator(level, BlockPos.ZERO), direction::toString);
            blocks.put(BlockPos.ZERO.relative(direction), Blocks.GLASS.defaultBlockState());
            assertFalse(Steps.isAtComparator(level, BlockPos.ZERO), "glass conducts nothing");
            blocks.clear();
        }
        blocks.put(BlockPos.ZERO.east(), comparator);
        Mockito.when(level.hasChunkAt(Mockito.any(BlockPos.class))).thenReturn(false);
        assertFalse(Steps.isAtComparator(level, BlockPos.ZERO), "land that is not there is not loaded for it");
    }

    /** What is announced for a block does not happen if somebody else has taken the block before the turn of the event comes: the old one would be written back. */
    @Test
    void whatIsAnnouncedForABlockThatHasGoneDoesNotHappen() throws ReflectiveOperationException {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        final Level level = Mockito.mock(Level.class);
        final CraftBlock block = CraftBlock.at(level, BlockPos.ZERO);
        for (final Event event : List.of(new BlockGrowEvent(block, null), new BlockFormEvent(block, null), new BlockSpreadEvent(block, block, null), new BlockFadeEvent(block, null), new org.bukkit.event.block.LeavesDecayEvent(block), new MoistureChangeEvent(block, null),
            new SpongeAbsorbEvent(block, List.of()), new FluidLevelChangeEvent(block, Mockito.mock(BlockData.class)), new EntityChangeBlockEvent(Mockito.mock(org.bukkit.entity.Entity.class), block, Mockito.mock(BlockData.class)),
            new EntityInteractEvent(Mockito.mock(org.bukkit.entity.Entity.class), block), new EntityInsideBlockEvent(Mockito.mock(org.bukkit.entity.Entity.class), block), new BlockRedstoneEvent(block, 0, 15))) {
            Mockito.when(level.getBlockState(BlockPos.ZERO)).thenReturn(Blocks.GOLD_BLOCK.defaultBlockState());
            final Steps.Ground ground = Steps.ground(event);
            assertFalse(ground.isOther(), event::getEventName);
            Mockito.when(level.getBlockState(BlockPos.ZERO)).thenReturn(Blocks.AIR.defaultBlockState());
            assertTrue(ground.isOther(), event::getEventName);
            ground.refuse(event);
            assertTrue(event instanceof final BlockRedstoneEvent current ? current.getNewCurrent() == 0 : ((Cancellable)event).isCancelled(), event::getEventName);
        }
        final GlobalConfiguration before = GlobalConfiguration.get(); // a block that is pushed asks it whether bedrock can break
        final GlobalConfiguration configuration = new GlobalConfiguration();
        configuration.unsupportedSettings = configuration.new UnsupportedSettings();
        final Field instance = GlobalConfiguration.class.getDeclaredField("instance");
        instance.setAccessible(true);
        instance.set(null, configuration);
        // what a piston moves was looked at before its event as well: gold that has been taken would be there again one block further
        final BlockPos front = BlockPos.ZERO.east();
        final BlockState gold = Blocks.GOLD_BLOCK.defaultBlockState();
        final BlockState nothing = Blocks.AIR.defaultBlockState();
        Mockito.when(level.getBlockState(front)).thenReturn(gold);
        Mockito.when(level.getBlockState(front.east())).thenReturn(nothing);
        final Steps.Ground pushes = Steps.ground(new BlockPistonExtendEvent(block, List.of(CraftBlock.at(level, front)), BlockFace.EAST));
        assertFalse(pushes.isOther());
        Mockito.when(level.getBlockState(front)).thenReturn(Blocks.AIR.defaultBlockState());
        assertTrue(pushes.isOther());
        // and where it goes to: a chest that somebody else has put there meanwhile would be written over
        Mockito.when(level.getBlockState(front)).thenReturn(gold);
        assertFalse(pushes.isOther());
        Mockito.when(level.getBlockState(front.east())).thenReturn(Blocks.CHEST.defaultBlockState());
        assertTrue(pushes.isOther());
        final BlockPos head = BlockPos.ZERO.west();
        Mockito.when(level.getBlockState(head)).thenReturn(nothing);
        final Steps.Ground extendsOnly = Steps.ground(new BlockPistonExtendEvent(block, List.of(), BlockFace.WEST)); // the head goes there
        assertFalse(extendsOnly.isOther());
        Mockito.when(level.getBlockState(head)).thenReturn(Blocks.CHEST.defaultBlockState());
        assertTrue(extendsOnly.isOther());
        Mockito.when(level.getBlockState(head)).thenReturn(nothing);
        final BlockPos far = head.west(); // the piston looks to the west and pulls to the east
        Mockito.when(level.getBlockState(far)).thenReturn(gold);
        final Steps.Ground pulls = Steps.ground(new BlockPistonRetractEvent(block, List.of(CraftBlock.at(level, far)), BlockFace.EAST));
        assertFalse(pulls.isOther());
        Mockito.when(level.getBlockState(head)).thenReturn(Blocks.CHEST.defaultBlockState());
        assertTrue(pulls.isOther());
        assertFalse(Steps.ground(new BlockPistonRetractEvent(block, List.of(), BlockFace.WEST)).isOther(), "it writes nothing in front of it");
        instance.set(null, before);
        // what a tree or a sponge writes beside its own place
        final CraftBlockState leaves = Mockito.mock(CraftBlockState.class);
        Mockito.when(leaves.getPosition()).thenReturn(front);
        final World world = Mockito.mock(World.class);
        final Location trunk = new Location(world, 0, 0, 0);
        Mockito.when(world.getBlockAt(trunk)).thenReturn(block);
        Mockito.when(leaves.getBlock()).thenReturn(CraftBlock.at(level, front));
        for (final Event event : List.of(new StructureGrowEvent(trunk, TreeType.TREE, false, null, List.of(leaves)), new SpongeAbsorbEvent(block, List.of(leaves)), new BlockFertilizeEvent(block, null, List.of(leaves)),
            new PortalCreateEvent(List.of(leaves), world, null, PortalCreateEvent.CreateReason.FIRE))) {
            Mockito.when(level.getBlockState(front)).thenReturn(Blocks.AIR.defaultBlockState());
            final Steps.Ground writes = Steps.ground(event);
            assertFalse(writes.isOther(), event::getEventName);
            Mockito.when(level.getBlockState(front)).thenReturn(Blocks.CHEST.defaultBlockState());
            assertTrue(writes.isOther(), event::getEventName);
            writes.refuse(event);
            assertTrue(((Cancellable)event).isCancelled(), event::getEventName);
        }
        assertNull(Steps.ground(new PortalCreateEvent(List.of(), world, null, PortalCreateEvent.CreateReason.FIRE)));
        // from where something spreads: also a flower that a piston would break
        Mockito.when(level.getBlockState(front)).thenReturn(Blocks.CHORUS_FLOWER.defaultBlockState());
        final Steps.Ground spreads = Steps.ground(new BlockSpreadEvent(block, CraftBlock.at(level, front), null));
        assertFalse(spreads.isOther());
        Mockito.when(level.getBlockState(front)).thenReturn(Blocks.AIR.defaultBlockState());
        assertTrue(spreads.isOther());
        assertNull(Steps.ground(new BlockPhysicsEvent(block, Mockito.mock(BlockData.class))), "that writes nothing by itself");
        assertNull(Steps.ground(new BlockDropItemEvent(block, null, null, List.of())), "the items would be lost");
    }
}
