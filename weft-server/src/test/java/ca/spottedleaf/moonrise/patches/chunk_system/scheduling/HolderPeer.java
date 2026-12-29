package ca.spottedleaf.moonrise.patches.chunk_system.scheduling;

import ca.spottedleaf.concurrentutil.executor.PrioritisedExecutor;
import ca.spottedleaf.concurrentutil.executor.thread.BalancedPrioritisedThreadPool;
import ca.spottedleaf.concurrentutil.lock.ReentrantAreaLock;
import ca.spottedleaf.moonrise.common.misc.LazyRunnable;
import ca.spottedleaf.moonrise.patches.chunk_system.io.MoonriseRegionFileIO;
import ca.spottedleaf.moonrise.patches.chunk_system.level.entity.ChunkEntitySlices;
import ca.spottedleaf.moonrise.patches.chunk_system.level.poi.PoiChunk;
import ca.spottedleaf.moonrise.patches.starlight.light.SWMRNibbleArray;
import it.unimi.dsi.fastutil.shorts.ShortList;
import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.chunk.storage.RegionFileStorage;
import net.minecraft.world.level.chunk.storage.SerializableChunkData;
import org.mockito.Mockito;
import org.mockito.stubbing.Answer;
import weft.area.AreaMap;
import weft.entity.Unsafely;
import weft.save.SaveFlow;

/** A chunk holder of the server with a chest, entities and points of interest, and a list of what goes to its files. Nothing is written. */
public final class HolderPeer {

    /** What was given to the writers, in this order: the part, and whether its content was there. */
    public final List<String> written = new CopyOnWriteArrayList<>();
    public final ServerLevel level;
    public final LevelChunk chunk;
    /** Runs when a part is read: "chunk", "poi", "entities". What it says is whether the part can be read. */
    public volatile Reader reader = part -> { };
    /** Runs when the points have been read and before anything else happens. */
    public volatile Runnable behindPoints = () -> { };
    private final NewChunkHolder holder;
    private final ReentrantAreaLock lock = new ReentrantAreaLock(4);
    private final ThreadLocal<String> read = new ThreadLocal<>();
    private volatile boolean unsaved = true, dirty = true;
    /** The parts that the unload has emptied. */
    private final Set<String> emptied = ConcurrentHashMap.newKeySet();

    /** Somebody who waits in the middle of a part. */
    public interface Reader {
        void reads(String part);
    }

    public HolderPeer(final AreaMap map) throws ReflectiveOperationException {
        final PoiManager points = Mockito.mock(PoiManager.class, answer(call -> {
            if (call.getMethod().getName().equals("moonrise$onUnload")) {
                this.emptied.add("poi");
            }
            return null;
        }));
        final ServerLevel level = this.level = Mockito.mock(ServerLevel.class, answer(call -> switch (call.getMethod().getName()) {
            case "getMinSectionY" -> 0;
            case "getMaxSectionY" -> -1;
            case "moonrise$getChunkDataController" -> this.files(MoonriseRegionFileIO.RegionFileType.CHUNK_DATA);
            case "moonrise$getPoiChunkDataController" -> this.files(MoonriseRegionFileIO.RegionFileType.POI_DATA);
            case "moonrise$getEntityChunkDataController" -> this.files(MoonriseRegionFileIO.RegionFileType.ENTITY_DATA);
            case "unload" -> {
                this.emptied.add("chunk");
                yield null;
            }
            case "getPoiManager" -> points;
            default -> call.getMethod().getReturnType().getName().matches("(net\\.minecraft|ca\\.spottedleaf)\\..*") ? Mockito.RETURNS_DEEP_STUBS.answer(call) : null;
        }));
        Unsafely.set(ServerLevel.class, "weft$areas", level, map);
        final SWMRNibbleArray[] light = {new SWMRNibbleArray(), new SWMRNibbleArray()};
        this.chunk = Mockito.mock(LevelChunk.class, answer(call -> switch (call.getMethod().getName()) {
            case "isUnsaved" -> this.unsaved;
            case "tryMarkSaved" -> {
                final boolean was = this.unsaved;
                this.unsaved = false;
                yield was;
            }
            case "canBeSerialized" -> true;
            case "getPos" -> new ChunkPos(3, -2);
            case "getSections" -> new LevelChunkSection[0];
            case "starlight$getBlockNibbles", "starlight$getSkyNibbles" -> light;
            case "getBlockEntitiesPos" -> Set.of(new BlockPos(52, 70, -30));
            case "getBlockEntityNbtForSaving" -> this.read("chunk");
            case "getPersistedStatus" -> ChunkStatus.FULL;
            case "getHeightmaps", "getAllStarts", "getAllReferences" -> call.getMethod().getReturnType() == Map.class ? Map.of() : Set.of();
            case "getTicksForSerialization" -> new ChunkAccess.PackedTicks(List.of(), List.of());
            case "getPostProcessing" -> new ShortList[0];
            case "getUpgradeData" -> UpgradeData.EMPTY;
            default -> null;
        }));
        this.chunk.weft$timeInFile = weft.save.Unchanged.ASK_FLAG;
        Unsafely.set(ChunkAccess.class, "persistentDataContainer", this.chunk, new org.bukkit.craftbukkit.persistence.DirtyCraftPersistentDataContainer(new org.bukkit.craftbukkit.persistence.CraftPersistentDataTypeRegistry()));
        final ChunkEntitySlices entities = Mockito.mock(ChunkEntitySlices.class, answer(call -> switch (call.getMethod().getName()) {
            case "save", "weft$saveLast" -> this.read("entities");
            case "weft$size" -> 1;
            case "unload" -> {
                this.emptied.add("entities");
                yield false;
            }
            default -> null;
        }));
        final PoiChunk poi = Mockito.mock(PoiChunk.class, answer(call -> switch (call.getMethod().getName()) {
            case "save" -> {
                final CompoundTag tag = this.read("poi");
                this.behindPoints.run();
                yield tag;
            }
            case "isDirty" -> this.dirty;
            case "isLoaded" -> true;
            case "setDirty" -> {
                this.dirty = call.getArgument(0);
                yield null;
            }
            default -> null;
        }));
        final ChunkTaskScheduler scheduler = Unsafely.allocate(ChunkTaskScheduler.class);
        Unsafely.set(ChunkTaskScheduler.class, "schedulingLockArea", scheduler, this.lock);
        Unsafely.set(ChunkTaskScheduler.class, "saveExecutor", scheduler, Mockito.mock(BalancedPrioritisedThreadPool.OrderedStreamGroup.Queue.class, answer(call -> {
            if (!call.getMethod().getName().equals("createTask")) {
                return null;
            }
            final Runnable run = call.getArgument(0);
            return Mockito.mock(PrioritisedExecutor.PrioritisedTask.class, answer(task -> {
                if (task.getMethod().getName().equals("queue")) {
                    final SaveFlow.Pack pack = pack(run);
                    this.written.add("chunk " + (((SerializableChunkData)Unsafely.get(SaveFlow.Pack.class, "chunk", pack)).blockEntities().isEmpty() ? "empty" : "whole"));
                    return true;
                }
                return null;
            }));
        })));
        this.holder = Unsafely.allocate(NewChunkHolder.class);
        Unsafely.set(NewChunkHolder.class, "world", this.holder, level);
        Unsafely.set(NewChunkHolder.class, "chunkX", this.holder, 3);
        Unsafely.set(NewChunkHolder.class, "chunkZ", this.holder, -2);
        Unsafely.set(NewChunkHolder.class, "scheduler", this.holder, scheduler);
        Unsafely.set(NewChunkHolder.class, "currentChunk", this.holder, this.chunk);
        Unsafely.set(NewChunkHolder.class, "entityChunk", this.holder, entities);
        Unsafely.set(NewChunkHolder.class, "poiChunk", this.holder, poi);
        Unsafely.set(NewChunkHolder.class, "chunkCompletions", this.holder, Array.newInstance(NewChunkHolder.class.getDeclaredField("chunkCompletions").getType().getComponentType(), 0));
    }

    private static Answer<Object> answer(final Answer<Object> own) {
        return call -> {
            final Object value = own.answer(call);
            return value != null ? value : Mockito.RETURNS_DEFAULTS.answer(call);
        };
    }

    private CompoundTag read(final String part) {
        this.reader.reads(part);
        final CompoundTag tag = new CompoundTag();
        final boolean isEmpty = this.emptied.contains(part);
        this.read.set(part + (isEmpty ? " empty" : " whole"));
        if (isEmpty) {
            return part.equals("chunk") ? null : tag;
        }
        tag.putString("Items", "gold");
        return tag;
    }

    private static SaveFlow.Pack pack(final Runnable run) throws ReflectiveOperationException {
        if (run instanceof LazyRunnable) {
            for (final Field field : LazyRunnable.class.getDeclaredFields()) {
                if (Runnable.class.isAssignableFrom(field.getType())) {
                    return (SaveFlow.Pack) Unsafely.get(LazyRunnable.class, field.getName(), run);
                }
            }
        }
        return (SaveFlow.Pack) run;
    }

    /** Whoever asks for these is about to give them something to write. */
    private MoonriseRegionFileIO.RegionDataController files(final MoonriseRegionFileIO.RegionFileType type) {
        if (type != MoonriseRegionFileIO.RegionFileType.CHUNK_DATA) { // that one says it itself
            this.written.add(this.read.get());
        }
        final PrioritisedExecutor executor = Mockito.mock(PrioritisedExecutor.class, Mockito.RETURNS_DEEP_STUBS);
        return new MoonriseRegionFileIO.RegionDataController(type, executor, executor) {
            @Override
            public RegionFileStorage getCache() {
                return null;
            }

            @Override
            public WriteData startWrite(final int chunkX, final int chunkZ, final CompoundTag compound) {
                return null;
            }

            @Override
            public void finishWrite(final int chunkX, final int chunkZ, final WriteData writeData) {
            }

            @Override
            public ReadData readData(final int chunkX, final int chunkZ) {
                return null;
            }

            @Override
            public CompoundTag finishRead(final int chunkX, final int chunkZ, final ReadData readData) {
                return null;
            }
        };
    }

    /** As a villager does it. */
    public void takePoint() {
        this.dirty = true;
    }

    public boolean hasPointsToSave() {
        return this.dirty;
    }

    /** What the autosave does with it. */
    public boolean saveLater() {
        return this.holder.weft$saveLater();
    }

    /** What {@code ChunkHolderManager.weft$processUnloads} does with it beside the areas. */
    public void unload(final Runnable reach) {
        final NewChunkHolder.UnloadState state;
        final ReentrantAreaLock.Node node = weft.lane.Locks.lock(this.lock, 3, -2);
        try {
            state = this.holder.unloadStage1();
        } finally {
            weft.lane.Locks.unlock(this.lock, node);
        }
        reach.run();
        this.holder.unloadStage2(state);
        this.holder.unloadStage3();
    }

    public static boolean waitFor(final BooleanSupplier done) {
        for (final long start = System.nanoTime(); !done.getAsBoolean(); Thread.onSpinWait()) {
            if (System.nanoTime() - start > 20_000_000_000L) {
                return false;
            }
        }
        return true;
    }
}
