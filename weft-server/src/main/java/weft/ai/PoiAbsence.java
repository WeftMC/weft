package weft.ai;

import ca.spottedleaf.moonrise.common.util.CoordinateUtils;
import ca.spottedleaf.moonrise.patches.chunk_system.level.poi.PoiChunk;
import ca.spottedleaf.moonrise.patches.chunk_system.scheduling.ChunkHolderManager;
import ca.spottedleaf.moonrise.patches.poi_lookup.PoiAccess;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiRecord;
import net.minecraft.world.entity.ai.village.poi.PoiSection;
import net.minecraft.world.entity.ai.village.poi.PoiType;
import net.minecraft.world.level.ChunkPos;
import weft.Verify;
import weft.Weft;
import weft.area.Gate;
import weft.entity.ClassInfo;

/**
 * Remembers around which chunks no point of interest of a kind is free, so that a villager without a bed, bell or job does
 * not walk through a thousand sections every second to find nothing again.
 *
 * <p>{@code AcquirePoi} and {@code SetClosestHomeAsWalkTarget} search 48 blocks around the villager. That is 3 chunks, so the
 * 7 x 7 chunks they can look at depend only on the villager's chunk, and all villagers there share the answer. It is asked again
 * after any change to the points of interest around ({@link #changed}), or to tags. Any tick thread may ask and report.</p>
 *
 * <p>The searches of Paper read chunks that are not loaded from the disk, and let them go again. What such a chunk holds does not
 * change until it is loaded for good, so an answer stays right while the chunks come and go; a chunk that really comes to the
 * world tells what it brings ({@code PoiManager.checkConsistencyWithBlocks}).</p>
 */
public final class PoiAbsence {

    private static final int RANGE = 48;
    private static final int CHUNKS = RANGE >> 4;
    /** A plugin can change the maps of a {@code PoiSection} without telling. After this many ticks the answer is found again. */
    private static final int MAX_AGE = 400;
    private static final int MAX_ENTRIES = 4096;
    private static final VarHandle CHANGES = MethodHandles.arrayElementVarHandle(int[].class);

    /** There is one, or it has to be found out: search as before. */
    public static final int LOOK = 0;
    /** A search would find nothing. */
    public static final int NOTHING = 1;
    /** With areas: chunks are read beside the tick, ask again in the next. */
    public static final int LATER = 2;

    private record Entry(int changes, int tagGeneration, long time, boolean none) {
    }

    private record Question(Predicate<?> type, PoiManager.Occupancy occupancy) {

        @Override
        public boolean equals(final Object other) {
            return other instanceof final Question question && this.type == question.type && this.occupancy == question.occupancy;
        }

        @Override
        public int hashCode() {
            return System.identityHashCode(this.type) * 31 + this.occupancy.ordinal();
        }
    }

    private final PoiManager manager;
    private final Map<Question, Long2ObjectOpenHashMap<Entry>> entries = new HashMap<>();
    private int size;
    /** How often something changed, per region of 8 x 8 chunks; regions far apart share a counter. */
    private final int[] changes = new int[1024];

    public PoiAbsence(final PoiManager manager) {
        this.manager = manager;
    }

    private static int region(final int regionX, final int regionZ) {
        return (regionX & 31) << 5 | regionZ & 31;
    }

    /** A point of interest came, went, or was taken or released. */
    public void changed(final int chunkX, final int chunkZ) {
        CHANGES.getAndAdd(this.changes, region(chunkX >> 3, chunkZ >> 3), 1); // regions of two areas can share a counter
    }

    /** The counters only grow, so an equal sum means that none of them changed. */
    private int changesAround(final int chunkX, final int chunkZ) {
        int sum = 0;
        for (int x = chunkX - CHUNKS >> 3; x <= chunkX + CHUNKS >> 3; ++x) {
            for (int z = chunkZ - CHUNKS >> 3; z <= chunkZ + CHUNKS >> 3; ++z) {
                sum += this.changes[region(x, z)];
            }
        }
        return sum;
    }

    /** For a search within 48 blocks, whose result does not matter if it finds nothing. The predicate has to be the same object each time. */
    public static int ask(final PoiManager manager, final Predicate<Holder<PoiType>> type, final PoiManager.Occupancy occupancy, final BlockPos center, final long time) {
        final PoiAbsence absence = AiSwitches.POI_ABSENCE.on() ? manager.weft$absence : null;
        if (absence == null || !ClassInfo.of(type.getClass()).serverClass()) {
            return manager.weft$loads.comesLater(center, RANGE) ? LATER : LOOK;
        }
        return absence.ask(type, occupancy, center, time);
    }

    private int ask(final Predicate<Holder<PoiType>> type, final PoiManager.Occupancy occupancy, final BlockPos center, final long time) {
        Gate.looksAtPoints();
        final int chunkX = center.getX() >> 4;
        final int chunkZ = center.getZ() >> 4;
        final long key = ChunkPos.pack(chunkX, chunkZ);
        final Question question = new Question(type, occupancy);
        int changes = this.changesAround(chunkX, chunkZ);
        final int generation = StateFacts.tagGeneration();
        final Entry known;
        synchronized (this.entries) {
            known = this.entries.computeIfAbsent(question, ignored -> new Long2ObjectOpenHashMap<>()).get(key);
        }
        final boolean none;
        if (known != null && known.changes == changes && known.tagGeneration == generation && time >= known.time && time - known.time < MAX_AGE) {
            if (!known.none && this.manager.weft$loads.comesLater(center, RANGE)) {
                return LATER;
            }
            none = known.none;
        } else {
            if (this.manager.weft$loads.comesLater(center, RANGE)) {
                return LATER;
            }
            int found = this.search(type, occupancy, chunkX, chunkZ); // without the lock, so others can ask meanwhile
            if (found == LATER) {
                this.load(center); // which can change what they hold, after an update of the game
                changes = this.changesAround(chunkX, chunkZ);
                found = this.search(type, occupancy, chunkX, chunkZ);
            }
            none = found == NOTHING;
            synchronized (this.entries) {
                final Long2ObjectOpenHashMap<Entry> chunks = this.entries.get(question);
                if (chunks.put(key, new Entry(changes, generation, time, none)) == null && ++this.size > MAX_ENTRIES) {
                    this.entries.values().forEach(Long2ObjectOpenHashMap::clear);
                    this.size = 0;
                }
            }
        }
        if (none && Weft.VERIFY) {
            this.verify(type, occupancy, center);
        }
        return none ? NOTHING : LOOK;
    }

    /** The first section of each chunk, which loads all of it. */
    private void load(final BlockPos center) {
        final int section = this.manager.moonrise$getWorld().getMinSectionY();
        for (int chunkZ = (center.getZ() >> 4) - CHUNKS; chunkZ <= (center.getZ() >> 4) + CHUNKS; ++chunkZ) {
            for (int chunkX = (center.getX() >> 4) - CHUNKS; chunkX <= (center.getX() >> 4) + CHUNKS; ++chunkX) {
                this.manager.weft$getOrLoad(CoordinateUtils.getChunkSectionKey(chunkX, section, chunkZ), center, RANGE);
            }
        }
    }

    /** {@link #LATER} if nothing was found and not all chunks were there. */
    private int search(final Predicate<Holder<PoiType>> type, final PoiManager.Occupancy occupancy, final int centerX, final int centerZ) {
        final ServerLevel level = this.manager.moonrise$getWorld();
        final ChunkHolderManager chunks = level.moonrise$getChunkTaskScheduler().chunkHolderManager;
        int missing = 0;
        for (int chunkZ = centerZ - CHUNKS; chunkZ <= centerZ + CHUNKS; ++chunkZ) {
            for (int chunkX = centerX - CHUNKS; chunkX <= centerX + CHUNKS; ++chunkX) {
                final PoiChunk chunk = chunks.getPoiChunkIfLoaded(chunkX, chunkZ, true);
                if (chunk == null) {
                    ++missing;
                    continue;
                }
                for (int section = level.getMinSectionY(); section <= level.getMaxSectionY(); ++section) {
                    if (has(chunk.getSection(section), type, occupancy)) {
                        return LOOK;
                    }
                }
            }
        }
        return missing == 0 ? NOTHING : LATER;
    }

    private static boolean has(final PoiSection section, final Predicate<Holder<PoiType>> type, final PoiManager.Occupancy occupancy) {
        if (section == null || section.byType.isEmpty()) {
            return false;
        }
        for (final Map.Entry<Holder<PoiType>, Set<PoiRecord>> records : section.byType.entrySet()) {
            if (type.test(records.getKey())) {
                for (final PoiRecord record : records.getValue()) {
                    if (occupancy.getTest().test(record)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private void verify(final Predicate<Holder<PoiType>> type, final PoiManager.Occupancy occupancy, final BlockPos center) {
        final int[] asked = new int[1];
        final ArrayList<com.mojang.datafixers.util.Pair<Holder<PoiType>, BlockPos>> found = new ArrayList<>();
        PoiAccess.findNearestPoiPositions(this.manager, type, pos -> {
            ++asked[0];
            return true;
        }, center, RANGE, Double.MAX_VALUE, occupancy, PoiAccess.LOAD_FOR_SEARCHING, 5, found);
        Verify.check("poi.absence", found.isEmpty() && asked[0] == 0, () -> found + " around " + center.toShortString());
    }
}
