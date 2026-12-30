package weft.net;

import ca.spottedleaf.moonrise.common.list.ReferenceList;
import ca.spottedleaf.moonrise.patches.chunk_system.level.entity.server.ServerEntityLookup;
import java.util.ArrayList;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;
import weft.Picture;
import weft.Switch;
import weft.area.Area;
import weft.area.Areas;
import weft.area.Cause;
import weft.area.Crew;
import weft.area.Here;
import weft.area.Watcher;
import weft.area.Work;
import weft.state.Shared;
import weft.state.TurnState;
import weft.team.BlocksNear;
import weft.team.Route;
import weft.team.Team;

/**
 * The entity tracker's loops for a level, by several threads. For an entity the tracker reads the entity and the players, and writes only what belongs to that entity's tracker.
 * So the threads take the entities of the list in strips, and what they send goes out in the order of the list ({@link TapeStrips}).
 *
 * <p>There are two of them in a tick, each a pass of its own: who sees whom ({@code ChunkMap.tick}), before the entities have their turns, and what has changed about them
 * ({@code ChunkMap.sendEntityChanges}), after the block entities.</p>
 *
 * <p><b>What stays with the main thread</b>, at its place in that order: entities for which code of a plugin could run, or that reach further than their own tracker. Those are
 * trackers and entities of a plugin's class, maps in frames, passengers who have got off, players with a new velocity while somebody listens to that, and entities that somebody
 * begins or stops to see while somebody listens to that or while their equipment has changed since their last turn. A thread finds that out before it changes anything.</p>
 *
 * <p><b>Beside the chunks.</b> Random ticks and spawning come before the tracker and hardly ever touch an entity that is already there. So the other threads begin with the tracker when
 * the main thread begins with the chunks ({@link #begin}). What they send waits until it is the tracker's turn ({@link #end}), and whoever has come into the world meanwhile is
 * looked at then, as he is at the end of the list. Before code of a plugin runs, before the main thread works for the chunk system, and before it writes an entity that was there
 * ({@link Watcher}), all threads finish with the entities ({@link #finish}). What such code does to one of them is sent in the next tick, as for those that wait for the main thread.</p>
 *
 * <p><b>Beside the block entities</b> ({@link #beginChanges}, {@code crowd.blocks}). In the same way the others begin with the second loop while the main thread is at the block entities of a crowded
 * area. Those change entities more often, so whoever is where one of them can do something ({@link BlocksNear}) is left out and looked at when they are over, by all threads again ({@link Hole}).</p>
 */
public final class TrackerPass extends Work implements Watcher {

    private static final Switch SWITCH = Switch.of("team.tracker", true);
    /** With fewer entities the threads are not worth waking. */
    public static final int LEAST = Integer.getInteger("weft.team.leastTracked", 192);
    private static final int STRIP = 16;
    private static final Switch BESIDE = Switch.of("team.trackerBeside", true);
    /** The block entities of a crowded area run on the server thread while the others send what has changed about entities that are nowhere near one. */
    private static final Switch BESIDE_BLOCKS = Switch.of("crowd.blocks", true);
    /** And what the turns of the entities have sent is taken to the players then too, instead of at the end of that pass. */
    private static final Switch BESIDE_SENDS = Switch.of("crowd.entitysends", true);

    /** Written by the main thread before the others begin, and when they are done. */
    private static boolean running;
    private static Eye[] eyes = {};
    // for the log
    private static long passes;
    private static long entitiesSeen;
    private static long later;
    private static long besides;
    private static long besideBlocks;
    private static long near;
    private static long finished;
    private static String lastFinish = "";

    /** The one that runs beside something else, from {@link #begin} or {@link #beginChanges} to {@link #end}. */
    @Nullable
    private static TrackerPass beside;

    /** What a thread needs for itself. */
    public static final class Eye {

        final int slot;
        final IdleScan scan = new IdleScan();
        /** Set when the entity has to wait for the main thread. Nothing was changed. */
        public boolean waits;
        int left;
        /** The box of the entity, as {@link BlocksNear#meets} wants it. */
        private final double[] box = new double[6];

        private Eye(final int slot) {
            this.slot = slot;
        }
    }

    private final Area area;
    private final ChunkMap map;
    private final ViewTracker view;
    /** Whether this is the second loop, else who sees whom. */
    private final boolean changes;
    private final Entity[] entities;
    private final int size;
    private final int strips;
    private final int threads;
    private final boolean idle = IdleTracking.SWITCH.on();
    private final AtomicInteger next = new AtomicInteger();
    private final AtomicInteger inside = new AtomicInteger();
    private volatile boolean closed;
    @Nullable
    private volatile Throwable failure;

    // beside the chunks. Main thread
    private final ArrayList<Entity> added = new ArrayList<>();
    private boolean done;
    @Nullable
    private Watcher watch;
    private final AtomicBoolean woken = new AtomicBoolean(true);

    // beside the block entities
    /** Null if there is nobody who is left out. */
    @Nullable
    private BlocksNear blocks;
    /** Those of the list between two others that were near a block entity. */
    private record Hole(int from, int to, int place) {
    }
    private final ConcurrentLinkedQueue<Hole> holes = new ConcurrentLinkedQueue<>();
    private final AtomicInteger places = new AtomicInteger();
    /** For {@code Entity.weft$leftBy}. */
    private final int number = ++numbers == 0 ? ++numbers : numbers;
    private static int numbers;
    /** Not null when it is their turn. */
    private Hole @Nullable [] open;

    private TrackerPass(final Area area, final ChunkMap map, final ViewTracker view, final boolean changes, final Entity[] entities, final int size, final int threads) {
        this.area = area;
        this.map = map;
        this.view = view;
        this.changes = changes;
        this.entities = entities;
        this.size = size;
        this.strips = (size + STRIP - 1) / STRIP;
        this.threads = threads;
        this.places.set(this.strips + 1);
    }

    /** Of the calling thread, or null if one thread runs the tracker. */
    @Nullable
    public static Eye eye() {
        return running ? Here.now().eye : null;
    }

    private static boolean isWorthwhile() {
        return SWITCH.on() && weft.team.Team.isUsed() && Tape.SWITCH.on() && Crew.parallelism() > 1 && !Crew.isBusy() && Crew.isOwner();
    }

    /** The tracker runs soon: wakes the threads, which takes longer than a thread needs for its first strip. */
    public static void soon(final ServerLevel level) {
        if (!BESIDE.on() && isWorthwhile() && level.players().size() > 1 && ((ServerEntityLookup)level.moonrise$getEntityLookup()).trackerEntities.size() >= LEAST) {
            Crew.hold(Crew.teamSize() - 1);
        }
    }

    private static boolean isShared(final Area area, final int size, final boolean changes) {
        return size >= LEAST && (!area.ownsLists() || area.crowded && area.route.shares(changes ? Route.CHANGES : Route.TRACKER)) && Here.now().area == area && isWorthwhile();
    }

    /** Whether several threads can run the tracker of this area in this tick, or of the whole level. Main thread, which runs the area. */
    private static boolean isPossible(final Area area, final int size, final boolean changes) {
        if (!isShared(area, size, changes)) {
            return false;
        }
        for (final ServerPlayer player : area.ownsLists() ? area.players() : area.level.players()) { // code of a plugin that takes the packets
            if (player.connection == null || player.connection.getClass() != ServerGamePacketListenerImpl.class && player.moonrise$getChunkLoader() != null) {
                return false;
            }
        }
        return true;
    }

    /** @return null if nobody was looked at, and the caller has to do it */
    @Nullable
    private static TrackerPass open(final Area area, final boolean changes, final Entity[] entities, final int size, final int more) {
        final ViewTracker view = area.view();
        if (!changes && !view.isServerOnly()) { // in the second loop nobody is asked whom he sees
            return null;
        }
        final int threads = Crew.teamSize();
        final TrackerPass pass = new TrackerPass(area, area.level.getChunkSource().chunkMap, view, changes, entities, size, threads);
        if (!TapeStrips.open(area.level, threads, pass.strips + 1 + more)) { // and one for what the main thread does afterwards
            return null;
        }
        if (eyes.length < threads) {
            final Eye[] all = new Eye[threads];
            for (int i = 0; i < threads; ++i) {
                all[i] = i < eyes.length ? eyes[i] : new Eye(i);
            }
            eyes = all;
        }
        pass.share(true);
        ++passes;
        entitiesSeen += size;
        return pass;
    }

    private void share(final boolean shared) {
        if (this.changes) {
            this.view.setSharedAsIs(shared);
        } else {
            this.view.setShared(shared);
        }
        running = shared;
    }

    /** The main thread takes part until every entity was looked at. What was sent still waits. */
    private void join() {
        if (this.done) {
            return;
        }
        this.done = true;
        try {
            this.take(0);
        } finally {
            this.closed = true;
            final long start = Picture.start();
            while (this.inside.get() != 0) {
                Thread.onSpinWait();
            }
            Picture.end(Picture.Piece.LAST, 1, start);
            Crew.withdraw();
            this.share(false);
        }
    }

    private void throwFailure() {
        if (this.failure != null) {
            throw TrackerPass.<RuntimeException>unchecked(this.failure);
        }
    }

    /**
     * Main thread, which runs the area, after {@link ViewTracker#begin}.
     *
     * @param changes whether it is the second loop, else who sees whom
     * @return false if nobody was looked at, and the caller has to do it
     */
    public static boolean run(final Area area, final Entity[] entities, final int size, final boolean changes) {
        final TrackerPass pass = asked != area && isPossible(area, size, changes) ? open(area, changes, entities, size, 0) : null; // it was found that one thread is faster
        if (pass == null) {
            return false;
        }
        try {
            Crew.publish(pass, pass.threads - 1);
            pass.join();
        } finally {
            TapeStrips.close();
        }
        pass.throwFailure();
        return true;
    }

    // ---- beside the chunks

    /** Any thread, while the main thread waits, before {@link #begin}: what has changed about the players since the last tick. */
    public static void ahead(final Area area) {
        if (BESIDE.on() && ViewTracker.enabled() && area.view().wasServerOnly()) {
            area.view().beginAhead(area.level, area.ownsLists() ? area.players() : null);
        }
    }

    /** Before the chunks of the area tick: the other threads begin with the tracker. Main thread, which runs the area. */
    public static void begin(final Area area) {
        if (beside != null) { // after a failure
            end(beside.area);
        }
        final ReferenceList<Entity> entities = area.ownsLists() ? area.tracked() : ((ServerEntityLookup)area.level.moonrise$getEntityLookup()).trackerEntities;
        if (!BESIDE.on() || !isPossible(area, entities.size(), false) || area.watch != null && !ChunkSends.isWatcher(area.watch)) {
            return;
        }
        if (!Tape.MAIN.isTicking() || !area.view().wasServerOnly()) {
            return;
        }
        if (area.comparesEach()) {
            asked = area;
            if (!area.trackerWorth.wantsTeam()) {
                return;
            }
        }
        final long start = System.nanoTime();
        area.level.getChunkSource().chunkMap.weft$beginTracker(area);
        final TrackerPass pass = open(area, false, entities.getRawDataUnchecked(), entities.size(), 0);
        if (pass == null) {
            return;
        }
        ++besides;
        pass.goBeside();
        spent = System.nanoTime() - start;
    }

    private void goBeside() {
        beside = this;
        this.watch = this.area.watch;
        this.area.watch = this;
        Areas.askInPass(true);
        this.woken.set(false);
        Crew.publish(this, 1); // that one wakes the others
    }

    /** At the end of the turns of the entities: whether {@link #beginChanges} is likely to begin, so that what they have sent can wait for it, see {@link TapeStrips#keep}. */
    public static boolean canSendBeside(final Area area) {
        return BESIDE_SENDS.on() && canGoBesideBlocks(area, false); // asked again before they go
    }

    /** Whether all block entities of the area are of kinds that do nothing far away in this tick. */
    private static boolean canGoBesideBlocks(final Area area, final boolean looksAgain) {
        return BESIDE_BLOCKS.on() && area.crowded && area.ownsLists() && !area.comparesEach() && !area.tickers().isEmpty()
            && (looksAgain ? area.watch == null && isPossible(area, area.tracked().size(), true) : isShared(area, area.tracked().size(), true))
            && area.blocksNear(looksAgain).areAllNear(area.level.getGameTime());
    }

    /**
     * After the turns of the entities of a crowded area: the others begin to send what has changed about them. Main thread, which runs the area, and which runs the block entities next and then calls
     * {@link #end}. It only leaves out who is near a block entity, so everybody gets what he would get if this came after them.
     *
     * @return false if nothing has happened
     */
    public static boolean beginChanges(final Area area) {
        if (beside != null || !canGoBesideBlocks(area, true)) {
            return false;
        }
        final ReferenceList<Entity> entities = area.tracked();
        final int size = entities.size();
        // a list of its own: a hopper that takes up an item takes that out of the other one
        final TrackerPass pass = open(area, true, java.util.Arrays.copyOf(entities.getRawDataUnchecked(), size), size, size);
        if (pass == null) {
            return false;
        }
        pass.blocks = area.blocksNear(false);
        ++besideBlocks;
        pass.goBeside();
        return true;
    }

    /** Where plugins hear many turns the other threads are cold and little is left for them: there it is compared how long the server thread needs with them and without. Null if they could not help. */
    @Nullable
    private static Area asked;
    /** What {@link #begin} and {@link #finish} have taken of the server thread, and all of the first loop when that is over. */
    private static long spent;
    private static boolean byTeam;

    /** The server thread is done with the first loop for the area that it runs, and has needed so long since the chunks. The second one goes the same way. */
    public static void overHalf(final boolean byTeam, final long nanos) {
        TrackerPass.byTeam = byTeam;
        spent += nanos;
        if (byTeam) {
            asked = null; // else it would not run the second one
        }
    }

    /** It is done with both, and has needed so long for the second one. */
    public static void over(final Area area, final long nanos) {
        if (area.comparesEach() && (byTeam || asked == area)) {
            area.trackerWorth.compare(nanos + spent, byTeam, Crew.parallelism());
        }
        asked = null;
        byTeam = false;
        spent = 0L;
    }

    /** Whether {@link #begin} has begun with the tracker of this area, and {@link #end} has to be called. */
    public static boolean isBeside(final Area area) {
        return beside != null && beside.area == area;
    }

    /**
     * Code that nobody knows is about to run on the main thread, or something is about to be written that the tracker reads. Afterwards no other thread looks at an entity, and
     * nobody will in this tick but the main thread.
     */
    public static void finish(final String why) {
        final TrackerPass pass = beside;
        if (pass != null && !pass.done && Crew.isOwner()) {
            ++finished;
            lastFinish = why;
            final long start = System.nanoTime();
            pass.join();
            spent += System.nanoTime() - start;
        }
    }

    /** An entity has come into the list of the tracker. Its area is known before. */
    public static void added(final Entity entity) {
        final TrackerPass pass = beside;
        if (pass != null && pass.area.level == entity.level() && (!pass.area.ownsLists() || entity.weft$area.current() == pass.area)) {
            pass.added.add(entity);
        }
    }

    /** It is the tracker's turn: everything goes out in the order of the list, those who came last at the end. Main thread, which runs the area. */
    public static void end(final Area area) {
        final TrackerPass pass = beside;
        boolean keeps = false;
        try {
            final long start = System.nanoTime();
            final long x15h = weft.Timings.start(); ChangedBlocks.help(); weft.Timings.end(weft.Timings.Phase.X_BLOCKS_HELP, x15h); // the others are still at the entities
            final long blocks = System.nanoTime() - start;
            final long x15j = weft.Timings.start(); pass.join(); weft.Timings.end(weft.Timings.Phase.X_TRACKER_JOIN, x15j);
            pass.fill();
            final long rest = System.nanoTime();
            final long x15b = weft.Timings.start(); ChangedBlocks.end(); weft.Timings.end(weft.Timings.Phase.X_BLOCKS_END, x15b);
            spent -= blocks + System.nanoTime() - rest; // with one thread the tracker does not do that
            keeps = !pass.changes && KEEPS.on() && pass.failure == null && Team.sendsKept(area);
            if (keeps) {
                pass.endInStrip();
            }
        } finally {
            final long x15c = weft.Timings.start();
            pass.unwatch();
            if (!keeps || !TapeStrips.keep()) {
                TapeStrips.close(); // nothing if it was done before
            }
            weft.Timings.end(weft.Timings.Phase.X_TRACKER_STRIPS, x15c);
            beside = null;
        }
        pass.throwFailure();
        pass.lookAtOthers(); // nobody any more if they were looked at before
        TrackerBatch.finish();
    }

    /** What the threads have sent goes out when they are at the turns of the entities already, see {@link TapeStrips#keep}. */
    private static final Switch KEEPS = Switch.of("crowd.trackersends", true);

    /** Main thread, when everybody else is done: whoever has something to send comes behind all strips. */
    private void endInStrip() {
        final Here here = Here.now();
        final TapeStrip before = here.turn.strip;
        final TapeStrip tape = TapeStrips.of(0);
        here.turn.strip = tape;
        tape.begin(this.strips);
        try {
            this.lookAtOthers();
        } finally {
            TapeStrips.end(tape, this.strips);
            here.turn.strip = before;
        }
    }

    /** The block entities are over: those that were left out, by all threads. Main thread. */
    private void fill() {
        if (this.holes.isEmpty() || this.failure != null) {
            return;
        }
        this.open = this.holes.toArray(new Hole[0]);
        this.holes.clear();
        near += this.open.length;
        if (!TapeStrips.isStarted() && !TapeStrips.open(this.area.level, this.threads, this.strips + 1 + this.size)) { // it has gone out already, because somebody has left
            for (final Hole hole : this.open) {
                for (int i = hole.from; i < hole.to; ++i) {
                    this.later(this.entities[i]);
                }
            }
            return;
        }
        this.next.set(0);
        this.closed = this.done = false;
        this.share(true);
        Crew.publish(this, this.threads - 1);
        this.join();
    }

    /** Main thread: those that have come since the threads began. */
    private void lookAtOthers() {
        for (int i = 0; i < this.added.size(); ++i) {
            final Entity entity = this.added.get(i);
            final ChunkMap.TrackedEntity tracker = entity.moonrise$getTrackedEntity();
            if (tracker != null && entity.level() == this.area.level) {
                this.now(tracker, entity);
            }
        }
        this.added.clear();
    }

    /** See {@link ChunkSends#stop}. */
    static void stop() {
        final TrackerPass pass = beside;
        if (pass != null) {
            pass.join();
            beside = null;
            pass.unwatch();
        }
    }

    /** Whoever has watched the area before does not any more. */
    static void forget(final Watcher watcher) {
        if (beside != null && beside.watch == watcher) {
            beside.watch = null;
        }
    }

    private void close() {
        this.unwatch();
        TapeStrips.close(); // nothing if it was done before
    }

    private void unwatch() {
        if (this.area.watch == this) {
            this.area.watch = this.watch;
            Areas.askInPass(false);
        }
    }

    /** An entity that the tracker has looked at in this tick. */
    private boolean isOld(final Entity entity) {
        return entity.moonrise$getTrackedEntity() != null && !this.added.contains(entity);
    }

    /**
     * Main thread, before it writes the entity: whether that is one that the others leave out. If so they do from now on, wherever it is then.
     *
     * <p>Another thread can be asking the same about it at this moment. If that finds it near, all is well. If not, it has read the box after this has written it, and then it sees the mark as well.</p>
     */
    private boolean isLeftOut(final Entity entity) {
        if (this.blocks == null) {
            return false;
        }
        if (entity.weft$leftBy != this.number) {
            if (!this.isNear(entity, eyes[0])) {
                return false;
            }
            entity.weft$leftBy = this.number;
            java.lang.invoke.VarHandle.storeStoreFence();
        }
        return true;
    }

    private boolean isNear(final Entity entity, final Eye eye) {
        final AABB box = entity.getBoundingBox();
        eye.box[0] = box.minX;
        eye.box[1] = box.maxX;
        eye.box[2] = box.minZ;
        eye.box[3] = box.maxZ;
        eye.box[4] = box.minY;
        eye.box[5] = box.maxY;
        return this.blocks.meets(eye.box, 0);
    }

    @Override
    public void writes(final Here here, final Entity entity, final Cause cause) {
        if (!here.ofAreaThread && here.eye == null && !this.done && this.isOld(entity) && !this.isLeftOut(entity)) {
            finish(cause.name());
        }
    }

    @Override
    public void changesLists(final Here here, final Entity entity) {
        if (!here.ofAreaThread && here.eye == null && this.isOld(entity) && !this.isLeftOut(entity)) {
            finish("lists");
            ChunkSends.beforeTape();
            ChangedBlocks.end();
            TapeStrips.close(); // he may go now, and whoever has just begun to see him has to hear of that first
        }
    }

    @Override
    public void outside(final Here here, final Cause cause, @Nullable final BlockPos pos) {
        ChunkSends.outside(here, cause, pos);
    }

    @Override
    public void looksAt(final Here here, final Entity entity) {
    }

    @Override
    public void searches(final Here here, final Object type, final AABB box) {
    }

    @Override
    public void asked(final Here here, final AABB box) {
    }

    @Override
    public void looksAtPoints(final Here here) {
    }

    /** For the log: passes, entities, and how many of them had to wait for the main thread. */
    public static String report() {
        for (final Eye eye : eyes) {
            later += eye.left;
            eye.left = 0;
        }
        return "tracker: " + passes + " passes, " + entitiesSeen + " entities, " + later + " left to the main thread; beside the chunks " + besides + ", beside the block entities " + besideBlocks + " with " + near + " places near one"
            + "; " + ChangedBlocks.report() + "; finished early " + finished + (finished == 0L ? "" : ", last because of " + lastFinish);
    }

    @SuppressWarnings("unchecked")
    private static <T extends Throwable> T unchecked(final Throwable thrown) throws T {
        throw (T)thrown;
    }

    // ---- every thread

    @Override
    protected void work() {
        if (this.closed) {
            return;
        }
        if (!this.woken.getAndSet(true)) {
            Crew.spread(this.threads - 1);
        }
        final int slot = Crew.slot();
        while (!this.closed && slot < this.threads) {
            if (Crew.isAsideFor(slot)) { // the plan of the turns: one thread has to make it, and only this one will. The main thread does not wait for that here
                Crew.runAside();
            }
            this.inside.getAndIncrement();
            try {
                if (this.closed || this.takeBeside(slot)) {
                    return;
                }
            } finally {
                this.inside.getAndDecrement();
            }
        }
    }

    private boolean takeBeside(final int slot) {
        final Here here = Here.now();
        final TurnState state = TurnState.now();
        here.area = this.area;
        state.area = Shared.isShared() ? this.area.areaState() : null;
        try {
            return this.take(slot);
        } finally {
            here.area = null;
            state.area = null;
        }
    }

    /** @return false if this thread has something else to do first */
    private boolean take(final int slot) {
        final Here here = Here.now();
        final Eye eye = eyes[slot];
        final TapeStrip tape = TapeStrips.of(slot);
        final TapeStrip before = here.turn.strip; // the main thread can be anywhere, see finish
        here.eye = eye;
        here.turn.strip = tape;
        eye.scan.start(this.entities, this.size, this.changes ? null : this.view);
        final Hole[] holes = this.open;
        try {
            for (int strip; this.failure == null && (strip = this.next.getAndIncrement()) < (holes == null ? this.strips : holes.length); ) {
                final long start = Picture.start();
                final int place = holes == null ? strip : holes[strip].place;
                tape.begin(place);
                if (holes != null) {
                    this.send(holes[strip].from, holes[strip].to, eye);
                } else if (this.changes) {
                    this.sendStrip(strip * STRIP, Math.min(this.size, (strip + 1) * STRIP), eye);
                } else {
                    this.look(strip * STRIP, Math.min(this.size, (strip + 1) * STRIP), eye);
                }
                TapeStrips.end(tape, place);
                Picture.end(Picture.Piece.TRACK, strip, start);
                if (Crew.isAsideFor(slot)) {
                    return false;
                }
            }
        } catch (final Throwable thrown) {
            this.failure = thrown;
        } finally {
            eye.scan.finish();
            here.newViewers.clear();
            here.eye = null;
            here.turn.strip = before;
        }
        return true;
    }

    /** Main thread. A listener that it has called for an entity before this one can have removed this one, or taken it to another level: then its old tracker has nothing to say. */
    private void later(final ChunkMap.TrackedEntity tracker, final Entity entity) {
        if (entity.moonrise$getTrackedEntity() == tracker && entity.moonrise$getChunkData() != null) {
            this.now(tracker, entity);
        }
    }

    private void later(final Entity entity) {
        final ChunkMap.TrackedEntity tracker = entity.moonrise$getTrackedEntity();
        if (tracker != null) {
            this.later(tracker, entity);
        }
    }

    private void now(final ChunkMap.TrackedEntity tracker, final Entity entity) {
        if (this.changes) {
            this.map.weft$sendChanges(tracker, entity, this.idle);
        } else {
            this.map.weft$track(tracker, entity);
        }
    }

    private void leave(final ChunkMap.TrackedEntity tracker, final Entity entity, final Eye eye) {
        eye.waits = false;
        ++eye.left;
        TapeStrip.take(() -> this.later(tracker, entity));
    }

    /** What has changed about these, one after the other. */
    private void send(final int from, final int to, final Eye eye) {
        for (int i = from; i < to; ++i) {
            final Entity entity = this.entities[i];
            final ChunkMap.TrackedEntity tracker = entity.moonrise$getTrackedEntity();
            if (tracker == null || this.idle && eye.scan.isIdle(tracker, entity)) {
                continue;
            }
            if (tracker.weft$needsServerThread(true)) {
                this.leave(tracker, entity, eye);
            } else {
                this.map.weft$sendChanges(tracker, entity, this.idle);
            }
        }
    }

    /** The same for a strip. Beside the block entities it leaves out who is near one of them: their packets come to the same place, see {@link TapeStrips#hole}. */
    private void sendStrip(final int from, final int to, final Eye eye) {
        if (this.idle) {
            eye.scan.prepare(from, to);
        }
        if (this.blocks == null) {
            this.send(from, to, eye);
            return;
        }
        for (int i = from; i < to; ) {
            final int first = i;
            final boolean waits = this.waits(this.entities[i], eye);
            do {
                ++i;
            } while (i < to && this.waits(this.entities[i], eye) == waits);
            if (waits) {
                final int place = this.places.getAndIncrement();
                this.holes.add(new Hole(first, i, place));
                TapeStrips.hole(place);
            } else {
                this.send(first, i, eye);
            }
        }
    }

    private boolean waits(final Entity entity, final Eye eye) {
        if (entity.weft$leftBy == this.number) {
            return true;
        }
        final boolean near = this.isNear(entity, eye);
        java.lang.invoke.VarHandle.loadLoadFence();
        return near || entity.weft$leftBy == this.number;
    }

    private void look(final int from, final int to, final Eye eye) {
        if (this.idle) {
            eye.scan.prepare(from, to);
        }
        for (int i = from; i < to; ++i) {
            final Entity entity = this.entities[i];
            final ChunkMap.TrackedEntity tracker = entity.moonrise$getTrackedEntity();
            if (tracker == null || this.idle && eye.scan.hasSameViewers(tracker, entity)) {
                continue;
            }
            if (tracker.weft$needsServerThread(false) || !this.map.weft$trackBeside(tracker, entity, eye)) {
                this.leave(tracker, entity, eye);
            }
        }
    }
}
