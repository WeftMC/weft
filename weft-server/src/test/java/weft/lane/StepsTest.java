package weft.lane;

import io.papermc.paper.configuration.GlobalConfiguration;
import io.papermc.paper.event.entity.EntityInsideBlockEvent;
import java.lang.reflect.Field;
import java.util.List;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.entity.vehicle.boat.Boat;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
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
import org.bukkit.event.block.FluidLevelChangeEvent;
import org.bukkit.event.block.MoistureChangeEvent;
import org.bukkit.event.block.SpongeAbsorbEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityDismountEvent;
import org.bukkit.event.entity.EntityInteractEvent;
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
        assertSame(boat, Steps.subject(new VehicleDestroyEvent(vehicle, null, null)));
        assertNull(Steps.subject(new VehicleExitEvent(vehicle, rider)));
        assertNull(Steps.subject(new EntityDismountEvent(vehicle, vehicle)));
    }

    /** What is announced for a block does not happen if somebody else has taken the block before the turn of the event comes: the old one would be written back. */
    @Test
    void whatIsAnnouncedForABlockThatHasGoneDoesNotHappen() throws ReflectiveOperationException {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        final Level level = Mockito.mock(Level.class);
        final CraftBlock block = CraftBlock.at(level, BlockPos.ZERO);
        for (final Event event : List.of(new BlockGrowEvent(block, null), new BlockFormEvent(block, null), new BlockSpreadEvent(block, block, null), new BlockFadeEvent(block, null), new MoistureChangeEvent(block, null),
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
        Mockito.when(level.getBlockState(front)).thenReturn(Blocks.GOLD_BLOCK.defaultBlockState());
        final Steps.Ground pushes = Steps.ground(new BlockPistonExtendEvent(block, List.of(CraftBlock.at(level, front)), BlockFace.EAST));
        assertFalse(pushes.isOther());
        Mockito.when(level.getBlockState(front)).thenReturn(Blocks.AIR.defaultBlockState());
        assertTrue(pushes.isOther());
        instance.set(null, before);
        assertNull(Steps.ground(new BlockPhysicsEvent(block, Mockito.mock(BlockData.class))), "that writes nothing by itself");
        assertNull(Steps.ground(new BlockDropItemEvent(block, null, null, List.of())), "the items would be lost");
    }
}
