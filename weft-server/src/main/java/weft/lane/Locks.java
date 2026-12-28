package weft.lane;

import ca.spottedleaf.concurrentutil.lock.ReentrantAreaLock;
import java.lang.management.ManagementFactory;
import java.lang.management.MonitorInfo;
import java.lang.management.ThreadInfo;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import org.jspecify.annotations.Nullable;
import weft.area.Cause;
import weft.area.Here;

/**
 * Counts the locks that a tick thread holds, in {@link Here#locks}. At a {@link Lane#call call} it must be none: the main thread could need the
 * lock, or bring an area to rest that waits for it.
 *
 * <p>The locks of the chunk system are taken through this class. A lock that somebody adds and that is held while anything else of the server runs has to use {@link
 * #taken} and {@link #released} too. Short {@code synchronized} blocks that call nothing do not need it; {@code -Dweft.areas.verify} looks for others.</p>
 *
 * <p><b>The order of the locks.</b> Whoever holds one of these may only wait for one further down. Each of them belongs to one level.</p>
 * <ol>
 * <li>Waiting for another thread at all: a {@link weft.area.Gate}, a {@link Lane#call call}, the end of a turn. With none of the locks below.</li>
 * <li>The areas of the chunk system: tickets, then scheduling (ChunkHolderManager.ticketLockArea, ChunkTaskScheduler.schedulingLockArea), as in Paper.</li>
 * <li>The tables of the level: the monitor of EntityLookup, for {@link weft.spawn.MobLedger}, the lists of players and entities, RegionCounts, and the TickTable of a level that is not divided. An area's
 * TickTable has a monitor of its own at this place; nobody has both.</li>
 * <li>All others. They are short, for one thing of their own, and none of them asks for one of those above: PlayerIndex, NavIndex, Roster, the lists of {@code weft.team.Team}, Raid, Scoreboard, maps, poi, the
 * captures of a level, random numbers, the notes of {@link weft.state.Waypoints}. Two of them take another one: a Tape takes that of its class, a chunk that is made into a packet (ChunkShare, ChunkAudience)
 * those of its sections.</li>
 * </ol>
 * <p>With {@code -Dweft.verify=true} the gates look now and then whether any monitor of the server is held. The rest of the order is not checked by the server, it is what the code does.</p>
 */
public final class Locks {

    private static final Map<Object, AtomicInteger> CHECKED = new ConcurrentHashMap<>();

    private Locks() {
    }

    public static void taken() {
        final Here here = Here.orNull();
        if (here != null) {
            ++here.locks;
        }
    }

    public static void released() {
        final Here here = Here.orNull();
        if (here != null) {
            --here.locks;
        }
    }

    public static ReentrantAreaLock.Node lock(final ReentrantAreaLock lock, final int x, final int z) {
        final ReentrantAreaLock.Node node = lock.lock(x, z);
        taken();
        return node;
    }

    public static ReentrantAreaLock.Node lock(final ReentrantAreaLock lock, final int x, final int z, final int radius) {
        final ReentrantAreaLock.Node node = lock.lock(x, z, radius);
        taken();
        return node;
    }

    public static ReentrantAreaLock.Node lock(final ReentrantAreaLock lock, final int fromX, final int fromZ, final int toX, final int toZ) {
        final ReentrantAreaLock.Node node = lock.lock(fromX, fromZ, toX, toZ);
        taken();
        return node;
    }

    public static void unlock(final ReentrantAreaLock lock, final ReentrantAreaLock.Node node) {
        released();
        lock.unlock(node);
    }

    /** At a gate a turn may have to wait until earlier ones are done, and those could want what it holds. Only with {@code -Dweft.areas.verify}. */
    public static void atGate(final Cause cause) {
        if (cause == Cause.WAKE_UP) {
            return; // nobody waits there: the budget has a lock of its own and is taken in the order of arrival
        }
        final Here here = Here.orNull();
        if (here == null) {
            return; // no thread of the tick, a worker that builds chunks for instance: gates let it pass, it never waits there
        }
        if (here.area == null && !here.ofAreaThread && !here.ofKindThread) {
            return; // the server thread outside of every area, for instance at the front of a tick: it waits only for an area, see beforeWaiting
        }
        final String monitor = monitorOfServer(cause);
        if (monitor != null) {
            Lane.report("the gate for " + cause + " is asked with a monitor held: " + monitor);
        }
    }

    /** The server thread is about to wait until an area rests, and a turn there could want what it holds. Only with {@code -Dweft.areas.verify}. */
    static void beforeWaiting() {
        final String monitor = monitorOfServer("rest");
        if (monitor != null) {
            Lane.report("the server thread waits for an area with a monitor held: " + monitor);
        }
    }

    /** A monitor that the calling thread holds and that was taken by code of the server or of Weft, or null. Slow: asks only now and then for each kind of question. */
    @Nullable
    static String monitorOfServer(final Object question) {
        final int count = CHECKED.computeIfAbsent(question, unused -> new AtomicInteger()).incrementAndGet();
        if (count > 100 && count % 100 != 0) {
            return null;
        }
        final ThreadInfo info = ManagementFactory.getThreadMXBean().getThreadInfo(new long[] {Thread.currentThread().threadId()}, true, false)[0];
        final StackTraceElement[] stack = info.getStackTrace();
        for (final MonitorInfo monitor : info.getLockedMonitors()) {
            int depth = Math.max(0, monitor.getLockedStackDepth());
            while (depth < stack.length && (stack[depth].getClassName().startsWith("java.") || stack[depth].getClassName().startsWith("com.google.common."))) {
                ++depth; // a map of Java that locks one of its bins: who has called it?
            }
            if (depth < stack.length && stack[depth].getClassName().equals(net.minecraft.world.inventory.AbstractContainerMenu.class.getName()) && monitor.getClassName().startsWith("com.google.common.base.Suppliers")) {
                continue; // broadcastChanges makes one for each copy of an item: no other thread knows it
            }
            if (depth < stack.length && isOfServer(stack[depth].getClassName())) { // plugins have loaders of their own. No area ever waits for what they hold
                return monitor.getClassName() + " taken in " + stack[depth];
            }
        }
        return null;
    }

    /** The name of the loader would not say it: only a jar of quick-jar.sh has the one that is called "app", Paperclip's has no name. */
    private static boolean isOfServer(final String name) {
        try {
            Class.forName(name, false, Locks.class.getClassLoader());
            return true;
        } catch (final ClassNotFoundException | LinkageError none) {
            return false;
        }
    }
}
