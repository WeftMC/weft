package weft.lane;

import java.util.List;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.PushReaction;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.BlockData;
import org.bukkit.craftbukkit.block.CraftBlock;
import org.bukkit.craftbukkit.entity.CraftBoat;
import org.bukkit.craftbukkit.entity.CraftLivingEntity;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.event.block.BlockFadeEvent;
import org.bukkit.event.block.BlockFormEvent;
import org.bukkit.event.block.BlockGrowEvent;
import org.bukkit.event.block.BlockPhysicsEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockRedstoneEvent;
import org.bukkit.event.block.BlockSpreadEvent;
import org.bukkit.event.block.MoistureChangeEvent;
import org.bukkit.event.block.SpongeAbsorbEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityDismountEvent;
import org.bukkit.event.vehicle.VehicleDestroyEvent;
import org.bukkit.event.vehicle.VehicleExitEvent;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import weft.entity.Unsafely;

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
        assertSame(boat, Steps.subject(new VehicleDestroyEvent(vehicle, null)));
        assertNull(Steps.subject(new VehicleExitEvent(vehicle, rider)));
        assertNull(Steps.subject(new EntityDismountEvent(vehicle, vehicle)));
    }

    /** What is announced for a block does not happen if somebody else has taken the block before the turn of the event comes: the old one would be written back. */
    @Test
    void whatIsAnnouncedForABlockThatHasGoneDoesNotHappen() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        final Level level = Mockito.mock(Level.class);
        final CraftBlock block = CraftBlock.at(level, BlockPos.ZERO);
        for (final Event event : List.of(new BlockGrowEvent(block, null), new BlockFormEvent(block, null), new BlockSpreadEvent(block, block, null), new BlockFadeEvent(block, null), new MoistureChangeEvent(block, null),
            new SpongeAbsorbEvent(block, List.of()), new EntityChangeBlockEvent(Mockito.mock(org.bukkit.entity.Entity.class), block, Mockito.mock(BlockData.class)), new BlockRedstoneEvent(block, 0, 15))) {
            Mockito.when(level.getBlockState(BlockPos.ZERO)).thenReturn(Blocks.COPPER_BLOCK.defaultBlockState());
            final Steps.Ground ground = Steps.ground(event);
            assertFalse(ground.isOther(), event::getEventName);
            Mockito.when(level.getBlockState(BlockPos.ZERO)).thenReturn(Blocks.AIR.defaultBlockState());
            assertTrue(ground.isOther(), event::getEventName);
            ground.refuse(event);
            assertTrue(event instanceof final BlockRedstoneEvent current ? current.getNewCurrent() == 0 : ((Cancellable)event).isCancelled(), event::getEventName);
        }
        // what a piston moves was looked at before its event as well: gold that has been taken would be there again one block further
        final BlockPos front = BlockPos.ZERO.east();
        final BlockState gold = Mockito.mock(BlockState.class);
        Mockito.when(gold.getPistonPushReaction()).thenReturn(PushReaction.NORMAL);
        Mockito.when(level.getBlockState(front)).thenReturn(gold);
        final Steps.Ground pushes = Steps.ground(new BlockPistonExtendEvent(block, List.of(CraftBlock.at(level, front)), BlockFace.EAST));
        assertFalse(pushes.isOther());
        Mockito.when(level.getBlockState(front)).thenReturn(Blocks.AIR.defaultBlockState());
        assertTrue(pushes.isOther());
        assertNull(Steps.ground(new BlockPhysicsEvent(block, Mockito.mock(BlockData.class))), "that writes nothing by itself");
        assertNull(Steps.ground(new BlockDropItemEvent(block, null, null, List.of())), "the items would be lost");
    }
}
