package weft.save;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.stats.ServerStatsCounter;
import net.minecraft.stats.Stat;
import net.minecraft.stats.Stats;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PlayerStatisticsTest {

    @BeforeAll
    static void start() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    /** The clocks count beside the map of the statistics, and what is written at a save has to have them. */
    @Test
    void whatTheClocksHaveCountedIsInTheFile(@TempDir final Path folder) throws IOException {
        assumeTrue(ServerStatsCounter.weft$SWITCH.on());
        final File file = folder.resolve("player.json").toFile();
        final ServerStatsCounter counter = new ServerStatsCounter(null, file);
        final Stat<?> time = Stats.CUSTOM.get(Stats.PLAY_TIME);
        final Stat<?> jumps = Stats.CUSTOM.get(Stats.JUMP);
        counter.setValue(null, time, 100);
        counter.setValue(null, jumps, 7);
        for (int i = 0; i < 20; ++i) {
            assertTrue(counter.weft$advance(time, 1));
        }
        counter.weft$take().write();
        final JsonObject custom = JsonParser.parseString(Files.readString(file.toPath())).getAsJsonObject().getAsJsonObject("stats").getAsJsonObject("minecraft:custom");
        assertEquals(120, custom.get("minecraft:play_time").getAsInt());
        assertEquals(7, custom.get("minecraft:jump").getAsInt());
        assertEquals(120, counter.getValue(time));
        counter.setValue(null, time, 121); // the slow way again, then the clock goes on
        assertTrue(counter.weft$advance(time, 1));
        assertEquals(122, counter.getValue(time));
    }
}
