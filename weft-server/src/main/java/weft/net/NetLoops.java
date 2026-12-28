package weft.net;

import io.netty.channel.ChannelHandler;
import io.netty.channel.ChannelPipeline;
import io.netty.channel.EventLoop;
import io.netty.channel.IoEventLoop;
import io.netty.channel.IoEventLoopGroup;
import io.netty.channel.IoHandlerFactory;
import io.netty.channel.MultiThreadIoEventLoopGroup;
import io.netty.channel.SingleThreadEventLoop;
import io.netty.channel.SingleThreadIoEventLoop;
import io.netty.util.concurrent.DefaultEventExecutorChooserFactory;
import io.netty.util.concurrent.EventExecutor;
import io.netty.util.concurrent.EventExecutorChooserFactory;
import io.netty.util.concurrent.RejectedExecutionHandlers;
import io.netty.util.concurrent.ThreadPerTaskExecutor;
import java.util.Arrays;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.concurrent.ThreadFactory;
import org.jspecify.annotations.Nullable;
import org.slf4j.LoggerFactory;
import weft.Switch;

/** The network threads of the server: how many there are, and that each of them reads the {@link Tape}. Who uses which: {@link LoopLoad}. */
public final class NetLoops {

    /** More threads than the 4 that Spigot sets if nobody has chosen a number. */
    private static final Switch MORE = Switch.of("nettyloops", true);
    private static final int SPIGOTS_DEFAULT = 4;
    private static final int PLAYERS_SET = Math.max(0, Integer.getInteger("weft.net.playersPerLoop", 0));
    private static final int PLAYERS = PLAYERS_SET == 0 ? 50 : PLAYERS_SET;
    /** If a plugin looks at every packet, as anti-cheats do, which costs more than sending it. */
    private static final int PLAYERS_WITH_PLUGINS = 25;
    private static volatile boolean foreign;

    /** Never changed once written. */
    private static volatile Map<EventLoop, TapeReader> readers = Map.of();
    private static volatile TapeReader[] all = new TapeReader[0];

    private NetLoops() {
    }

    private static int count() {
        final int given = Integer.getInteger("weft.net.loops", 0);
        if (given > 0) {
            return given;
        }
        final int set = Integer.getInteger("io.netty.eventLoopThreads", 0);
        if (set != SPIGOTS_DEFAULT || !MORE.enabled()) {
            return 0; // Netty decides, by the same property
        }
        return most();
    }

    /**
     * Fills the usual 4 event loops first. Spreading few players over more of them only costs: every one has to be woken up in
     * every tick, with cold caches. {@link LoopLoad} opens another one when there are many players or much to do.
     */
    private static final EventExecutorChooserFactory CHOOSER = loops -> {
        final boolean chosen = Integer.getInteger("weft.net.loops", 0) > 0 || Integer.getInteger("io.netty.eventLoopThreads", 0) != SPIGOTS_DEFAULT;
        for (final EventExecutor loop : loops) {
            if (!MORE.enabled() || !(loop instanceof SingleThreadEventLoop)) {
                return DefaultEventExecutorChooserFactory.INSTANCE.newChooser(loops);
            }
        }
        return new LoopLoad.Group(Arrays.copyOf(loops, loops.length, SingleThreadEventLoop[].class), chosen)::next;
    };

    /** Half of the processors: the server thread, its helpers and the garbage collector need theirs. */
    private static int most() {
        return Math.max(SPIGOTS_DEFAULT, Math.min(16, Runtime.getRuntime().availableProcessors() / 2));
    }

    /** On an event loop, when a connection is new: whether a plugin has put a handler there that sees every packet. */
    static void look(final ChannelPipeline pipeline) {
        if (foreign) {
            return;
        }
        for (final Map.Entry<String, ChannelHandler> entry : pipeline) {
            final ClassLoader loader = entry.getValue().getClass().getClassLoader();
            if (loader != NetLoops.class.getClassLoader() && loader != ChannelHandler.class.getClassLoader()
                && Handlers.seesWrites(entry.getValue()) && !Handlers.isIgnored(entry.getKey())) {
                foreign = true;
                return;
            }
        }
    }

    /** Any thread: a plugin has a handler that sees every packet. */
    static void seen() {
        if (!foreign) {
            foreign = true;
        }
    }

    static int playersPerThread() {
        return foreign && PLAYERS_SET == 0 ? PLAYERS_WITH_PLUGINS : PLAYERS;
    }

    public static MultiThreadIoEventLoopGroup create(final ThreadFactory threads, final IoHandlerFactory handlers) {
        final Loops group = new Loops(threads, handlers);
        for (final EventExecutor executor : group) {
            if (((Loop) executor).queue != null) {
                connect((Loop) executor);
            }
        }
        return group;
    }

    private static final class Loops extends MultiThreadIoEventLoopGroup {

        Loops(final ThreadFactory threads, final IoHandlerFactory handlers) {
            super(count(), new ThreadPerTaskExecutor(threads), handlers, CHOOSER);
        }

        /** Netty calls this in its constructor. */
        @Override
        protected IoEventLoop newChild(final Executor executor, final IoHandlerFactory handlers, final Object... args) {
            return Tape.SWITCH.enabled() ? new Loop(this, executor, handlers, new LoopQueue()) : new Loop(this, executor, handlers);
        }
    }

    /** Netty's event loop, whose tasks are in a queue that reads the tape. */
    static final class Loop extends SingleThreadIoEventLoop {

        @Nullable
        final LoopQueue queue;

        Loop(final IoEventLoopGroup group, final Executor executor, final IoHandlerFactory handlers) {
            super(group, executor, handlers);
            this.queue = null;
        }

        Loop(final IoEventLoopGroup group, final Executor executor, final IoHandlerFactory handlers, final LoopQueue queue) {
            super(group, executor, handlers, queue, newTaskQueue0(DEFAULT_MAX_PENDING_TASKS), RejectedExecutionHandlers.reject());
            this.queue = queue;
        }

        /** Netty counts them, but since 4.2 it answers -1 here. */
        @Override
        public int registeredChannels() {
            return this.getNumOfRegisteredChannels();
        }
    }

    /** The event loop is asked whether it really uses its queue. */
    private static void connect(final Loop loop) {
        loop.queue.reader.loop = loop;
        loop.execute(() -> {
            if (loop.queue.consumer == Thread.currentThread()) {
                add(loop, loop.queue.reader);
            } else {
                LoggerFactory.getLogger(NetLoops.class).warn("An event loop does not use its queue, its players get every packet on its own");
            }
        });
    }

    private static synchronized void add(final EventLoop loop, final TapeReader reader) {
        final Map<EventLoop, TapeReader> changed = new IdentityHashMap<>(readers);
        changed.put(loop, reader);
        readers = Collections.unmodifiableMap(changed);
        all = changed.values().toArray(new TapeReader[0]);
    }

    /** Server thread, for {@link weft.Timings}: processor time of the network threads in ns since the last call. */
    public static long cpuSinceLast() {
        return LoopLoad.cpuSinceLast();
    }

    /** For {@code /weft net}. */
    public static List<String> describe() {
        return LoopLoad.describe();
    }

    /** Null if the event loop is not one of the server. */
    @Nullable
    static TapeReader reader(final EventLoop loop) {
        return readers.get(loop);
    }

    // Weft start - heavy
    /** A packet goes to an event loop that is not Netty's, and nothing is known about it. */
    public static void sendsSingly() {
        LoopQueue.sendsSingly();
    }
    // Weft end - heavy

    static TapeReader[] readers() {
        return all;
    }

    static boolean hasReaders() {
        return all.length != 0;
    }
}
