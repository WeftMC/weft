package weft.save;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import it.unimi.dsi.fastutil.objects.Object2IntMaps;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import net.minecraft.SharedConstants;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.Bootstrap;
import net.minecraft.stats.ServerStatsCounter;
import net.minecraft.stats.Stat;
import net.minecraft.stats.Stats;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The file of the statistics is the same to the last character as by Paper's codec, whatever a player has done and in which order. */
class PlayerStatisticsTest {

    @Test
    @SuppressWarnings("unchecked")
    void sameTextAsTheCodec() throws ReflectiveOperationException {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        final Field field = ServerStatsCounter.class.getDeclaredField("STATS_CODEC");
        field.setAccessible(true);
        final Codec<Map<Stat<?>, Integer>> codec = (Codec<Map<Stat<?>, Integer>>) field.get(null);
        final List<Stat<?>> all = new ArrayList<>();
        BuiltInRegistries.BLOCK.forEach(block -> all.add(Stats.BLOCK_MINED.get(block)));
        BuiltInRegistries.ITEM.forEach(item -> all.add(Stats.ITEM_USED.get(item)));
        BuiltInRegistries.ITEM.forEach(item -> all.add(Stats.ITEM_PICKED_UP.get(item)));
        BuiltInRegistries.ENTITY_TYPE.forEach(type -> all.add(Stats.ENTITY_KILLED.get(type)));
        BuiltInRegistries.CUSTOM_STAT.forEach(id -> all.add(Stats.CUSTOM.get(id)));
        for (int seed = 0; seed < 200; ++seed) {
            final Random random = new Random(seed);
            final Object2IntMap<Stat<?>> stats = Object2IntMaps.synchronize(new Object2IntOpenHashMap<>());
            for (int i = random.nextInt(1 + (seed & 3) * 400); i >= 0; --i) {
                stats.put(all.get(random.nextInt(all.size())), random.nextInt(1000));
            }
            final JsonElement paper = codec.encodeStart(JsonOps.INSTANCE, stats).getOrThrow();
            assertEquals(paper.toString(), PlayerStatistics.of(Path.of("none"), stats).toJson().get("stats").toString(), "seed " + seed);
        }
    }

    /** The clocks count beside the map of the statistics, and what is written at a save has to have them. */
    @Test
    void whatTheClocksHaveCountedIsInTheFile(@TempDir final Path folder) throws IOException {
        assumeTrue(ServerStatsCounter.weft$SWITCH.on());
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        io.papermc.paper.configuration.GlobalConfigTestingBase.setupGlobalConfigForTest(net.minecraft.core.RegistryAccess.EMPTY);
        final io.papermc.paper.configuration.GlobalConfiguration configuration = io.papermc.paper.configuration.GlobalConfiguration.get();
        if (configuration.stats == null) { // of another test
            configuration.stats = configuration.new Stats();
        }
        final Path file = folder.resolve("player.json");
        final ServerStatsCounter counter = new ServerStatsCounter(null, file);
        final Stat<?> time = Stats.CUSTOM.get(Stats.PLAY_TIME);
        final Stat<?> jumps = Stats.CUSTOM.get(Stats.JUMP);
        counter.setValue(null, time, 100);
        counter.setValue(null, jumps, 7);
        for (int i = 0; i < 20; ++i) {
            assertTrue(counter.weft$advance(time, 1));
        }
        counter.weft$take().write();
        final JsonObject custom = JsonParser.parseString(Files.readString(file)).getAsJsonObject().getAsJsonObject("stats").getAsJsonObject("minecraft:custom");
        assertEquals(120, custom.get("minecraft:play_time").getAsInt());
        assertEquals(7, custom.get("minecraft:jump").getAsInt());
        assertEquals(120, counter.getValue(time));
        counter.setValue(null, time, 121); // the slow way again, then the clock goes on
        assertTrue(counter.weft$advance(time, 1));
        assertEquals(122, counter.getValue(time));
    }
}
