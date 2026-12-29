package weft.net;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import net.minecraft.SharedConstants;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.dedicated.DedicatedPlayerList;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.scores.PlayerTeam;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import weft.entity.Unsafely;

/** The thread of an area sends a sound to everybody near a place, and the server thread takes somebody out of the list of all players meanwhile: he has died, left, or gone to another world. */
class BroadcastTest {

    /** Whoever has asked how many there are finds one less. */
    private static final class OneLeaves extends CopyOnWriteArrayList<ServerPlayer> {

        @Override
        public int size() {
            final int size = super.size();
            if (size > 2) {
                super.remove(0);
            }
            return size;
        }
    }

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private interface Sends {
        void to(PlayerList list, Packet<?> packet, Component message);
    }

    @Test
    void somebodyLeavesTheListMeanwhile() throws Exception {
        final ServerPlayer dead = Mockito.mock(ServerPlayer.class);
        Mockito.when(dead.getTeam()).thenReturn(Mockito.mock(PlayerTeam.class));
        everybodyGets((list, packet, message) -> list.broadcast(null, 0.0, 0.0, 0.0, 16.0, Level.OVERWORLD, packet), false);
        everybodyGets((list, packet, message) -> list.broadcastAll(packet, (Player)null), false);
        everybodyGets((list, packet, message) -> list.broadcastSystemToAllExceptTeam(dead, message), true);
    }

    private static void everybodyGets(final Sends sends, final boolean isMessage) throws Exception {
        final ServerLevel level = Mockito.mock(ServerLevel.class);
        Mockito.when(level.dimension()).thenReturn(Level.OVERWORLD);
        final List<ServerPlayer> players = new OneLeaves();
        for (int i = 0; i < 3; ++i) {
            final ServerPlayer player = Mockito.mock(ServerPlayer.class);
            Mockito.when(player.level()).thenReturn(level);
            player.connection = Mockito.mock(ServerGamePacketListenerImpl.class);
            players.add(player);
        }
        final List<ServerPlayer> before = List.of(players.toArray(ServerPlayer[]::new));
        final PlayerList list = Unsafely.allocate(DedicatedPlayerList.class);
        Unsafely.set(PlayerList.class, "players", list, players);
        final Packet<?> packet = new ClientboundRemoveEntitiesPacket(1);
        final Component message = Component.literal("dead");
        sends.to(list, packet, message);
        for (final ServerPlayer player : before) {
            if (isMessage) {
                Mockito.verify(player).sendSystemMessage(message);
            } else {
                Mockito.verify(player.connection).send(packet);
            }
        }
    }
}
