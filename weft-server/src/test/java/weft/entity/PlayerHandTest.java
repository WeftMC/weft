package weft.entity;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;

import net.minecraft.SharedConstants;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

/** Whether a player uses what he holds. */
class PlayerHandTest {

    /**
     * GrimAC writes it on a thread of the network while the server thread writes it too. There are two writes, the value and the copy of {@link DataMirror}, and if the other two come between them the copy is wrong
     * from then on: the same value once more changes nothing. So for a player the value itself has to count.
     */
    @Test
    void aWrongCopyDoesNotKeepHimAtIt() throws Exception {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        final SynchedEntityData data = Mockito.mock(SynchedEntityData.class);
        final ServerPlayer player = Unsafely.allocate(ServerPlayer.class);
        Unsafely.set(Entity.class, "entityData", player, data);

        Mockito.when(data.get(any(EntityDataAccessor.class))).thenReturn((byte)1);
        assertTrue(player.isUsingItem(), "the value says he does, and the copy was never written");

        player.weft$dataChanged(useFlags().id(), (byte)1);
        Mockito.when(data.get(any(EntityDataAccessor.class))).thenReturn((byte)0);
        assertFalse(player.isUsingItem(), "the value says he does not, and the copy still says he does");
    }

    private static EntityDataAccessor<?> useFlags() throws NoSuchFieldException, IllegalAccessException {
        final var field = net.minecraft.world.entity.LivingEntity.class.getDeclaredField("DATA_LIVING_ENTITY_FLAGS");
        field.setAccessible(true);
        return (EntityDataAccessor<?>)field.get(null);
    }
}
