package weft.save;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonIOException;
import com.google.gson.JsonObject;
import com.mojang.logging.LogUtils;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Spliterators;
import net.minecraft.SharedConstants;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.stats.Stat;
import net.minecraft.stats.StatType;
import net.minecraft.util.FileUtil;

/** The statistics of a player as they were, in the order of their map: the text comes out as in {@code ServerStatsCounter.toJson}. */
public record PlayerStatistics(Path file, Stat<?>[] keys, int[] values, int count) implements PlayerFiles.Write {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create(); // as in ServerStatsCounter

    /** On the thread that may read the player. */
    public static PlayerStatistics of(final Path file, final Object2IntMap<Stat<?>> stats) {
        synchronized (stats) { // the map is one of Object2IntMaps.synchronize, whose iterators are not
            final int size = stats.size();
            final Stat<?>[] keys = new Stat<?>[size];
            final int[] values = new int[size];
            int count = 0;
            // Paper's codec takes a stream, and that goes through the table the other way round than an iterator: it decides about the order of keys that share a place in the maps of toJson
            for (final Iterator<Object2IntMap.Entry<Stat<?>>> entries = Spliterators.iterator(stats.object2IntEntrySet().spliterator()); entries.hasNext(); ) {
                final Object2IntMap.Entry<Stat<?>> entry = entries.next();
                keys[count] = entry.getKey();
                values[count++] = entry.getIntValue();
            }
            return new PlayerStatistics(file, keys, values, count);
        }
    }

    @Override
    public Path path() {
        return this.file;
    }

    @Override
    public void write() {
        try {
            FileUtil.createDirectoriesSafe(this.file.getParent());
            try (Writer out = Files.newBufferedWriter(this.file, StandardCharsets.UTF_8)) {
                write(this.toJson(), out);
            }
        } catch (final JsonIOException | IOException e) {
            LogUtils.getLogger().error("Couldn't save stats to {}", this.file, e);
        }
    }

    private static void write(final JsonElement json, final Writer out) throws IOException {
        GSON.toJson(json, GSON.newJsonWriter(out));
    }

    /** What {@code ServerStatsCounter.save} writes, only to compare it. */
    public static void write(final JsonElement json, final OutputStream out) throws IOException {
        final Writer text = new OutputStreamWriter(out, StandardCharsets.UTF_8);
        write(json, text);
        text.flush();
    }

    JsonObject toJson() {
        // the maps that Paper makes for its codec: they give the order
        final Map<StatType<?>, Map<Stat<?>, Integer>> types = new HashMap<>();
        for (int i = 0; i < this.count; ++i) {
            types.computeIfAbsent(this.keys[i].getType(), type -> new HashMap<>()).put(this.keys[i], this.values[i]);
        }
        final JsonObject stats = new JsonObject();
        for (final Map.Entry<StatType<?>, Map<Stat<?>, Integer>> type : types.entrySet()) {
            final JsonObject ofType = new JsonObject();
            for (final Map.Entry<Stat<?>, Integer> stat : type.getValue().entrySet()) {
                ofType.addProperty(key(stat.getKey()).toString(), stat.getValue());
            }
            stats.add(BuiltInRegistries.STAT_TYPE.getKey(type.getKey()).toString(), ofType);
        }
        final JsonObject all = new JsonObject();
        all.add("stats", stats);
        all.addProperty("DataVersion", SharedConstants.getCurrentVersion().dataVersion().version());
        return all;
    }

    private static <T> Identifier key(final Stat<T> stat) {
        return stat.getType().getRegistry().getKey(stat.getValue());
    }
}
