package weft.worldgen;

import ca.spottedleaf.concurrentutil.executor.PrioritisedExecutor;
import ca.spottedleaf.concurrentutil.executor.PrioritisedExecutor.PrioritisedTask;
import ca.spottedleaf.concurrentutil.executor.PrioritisedExecutor.PriorityState;
import ca.spottedleaf.concurrentutil.util.IntPairUtil;
import ca.spottedleaf.concurrentutil.util.Priority;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.Arrays;
import java.util.Iterator;
import java.util.TreeSet;
import java.util.function.UnaryOperator;
import org.jspecify.annotations.Nullable;
import weft.Switch;

/**
 * Tasks that write into an area of chunks, no two of them into the same chunk at the same time.
 *
 * <p>Paper ({@code AreaDependentQueue}) has a queue for each chunk, and a task runs when it is the first in all of its queues. In a row of neighbours each then waits for the one beside it although every
 * third could run, and with the near chunks first a whole view waits in rings around its player. Here the first tasks that touch nothing of what runs are taken: areas are taken when a task starts and
 * not when it is queued. Which of two neighbours comes first is open in any case.</p>
 *
 * <p>All fields and those of the tasks belong to the monitor of this. Whoever writes into a chunk has given back its area there before the next one takes it, so that one sees what was written.</p>
 */
public final class FreeAreas {

    public static final Switch SWITCH = Switch.of("gen.freeorder", true);

    /** Tasks looked at. */
    private static final int LOOK = 128;
    /** That many of the first ones, if they can not run yet, keep later ones off their chunks, so that they are not passed over for ever. */
    private static final int KEPT = 4;
    /** That many are with the threads at the same time: they do not run dry, and the order of those that wait stays open. */
    private final int most = Math.max(16, 2 * Runtime.getRuntime().availableProcessors());

    private final PrioritisedExecutor executor;
    private final TreeSet<Task> waiting = new TreeSet<>();
    /** Of every chunk that is taken the task that has it. */
    private final Long2ObjectOpenHashMap<Task> taken = new Long2ObjectOpenHashMap<>(256);
    /** By priority: how many are with the threads. */
    private final int[] pushed = new int[Priority.TOTAL_SCHEDULABLE_PRIORITIES];
    private final Task[] kept = new Task[KEPT];
    private long ids;

    public FreeAreas(final PrioritisedExecutor executor) {
        this.executor = executor;
    }

    public PrioritisedTask createTask(final int minX, final int minY, final int maxX, final int maxY, final Runnable run, final Priority priority, final long order, final long stream) {
        if (!Priority.isValidPriority(priority)) {
            throw new IllegalArgumentException("Invalid priority " + priority);
        }
        return new Task(minX, minY, maxX, maxY, run, priority, order, stream);
    }

    /** Gives the threads what may run now. */
    private void push() {
        while (true) {
            final PrioritisedTask next;
            synchronized (this) {
                final Task task = this.next();
                if (task == null) {
                    return;
                }
                task.take();
                next = task.inner;
            }
            next.queue(); // does nothing if somebody has cancelled it in between
        }
    }

    /** The first one that may run. It does not wait any more then. */
    @Nullable
    private Task next() {
        int looked = 0;
        int keptBack = 0;
        int before = 0; // with the threads, of the same priority or a higher one
        int counted = 0;
        Task found = null;
        for (final Iterator<Task> iterator = this.waiting.iterator(); iterator.hasNext(); ) {
            final Task task = iterator.next();
            while (counted <= task.priority.priority) {
                before += this.pushed[counted++];
            }
            if (before >= this.most || ++looked > LOOK) {
                break;
            }
            if (this.isKept(task, keptBack) || !this.isFree(task)) {
                if (keptBack < KEPT) {
                    this.kept[keptBack++] = task;
                }
                continue;
            }
            iterator.remove();
            found = task;
            break;
        }
        Arrays.fill(this.kept, null);
        if (found != null) {
            this.giveWay(found);
        }
        return found;
    }

    private boolean isKept(final Task task, final int count) {
        for (int i = 0; i < count; ++i) {
            final Task other = this.kept[i];
            if (task.minX <= other.maxX && task.maxX >= other.minX && task.minY <= other.maxY && task.maxY >= other.minY) {
                return true;
            }
        }
        return false;
    }

    /** Whether nobody has these chunks, or only tasks of a lower priority that no thread has begun with. */
    private boolean isFree(final Task task) {
        for (int y = task.minY; y <= task.maxY; ++y) {
            for (int x = task.minX; x <= task.maxX; ++x) {
                final Task other = this.taken.get(IntPairUtil.key(x, y));
                if (other != null && (other.state != State.PUSHED || !task.priority.isHigherPriority(other.priority))) {
                    return false;
                }
            }
        }
        return true;
    }

    /** Those of a lower priority wait again. */
    private void giveWay(final Task task) {
        for (int y = task.minY; y <= task.maxY; ++y) {
            for (int x = task.minX; x <= task.maxX; ++x) {
                final Task other = this.taken.get(IntPairUtil.key(x, y));
                if (other != null) {
                    other.inner.cancel(); // a thread may have it in its hands already: it finds that it is not its turn, see run
                    other.leave();
                    other.state = State.WAITING;
                    this.waiting.add(other);
                }
            }
        }
    }

    private enum State {
        /** Nobody has called {@link Task#queue} yet. */
        NEW,
        /** In {@link #waiting}. */
        WAITING,
        /** Has its chunks, and a thread will run it. */
        PUSHED,
        /** Has its chunks while it runs. */
        RUNNING,
        /** Has run, was cancelled or was run by somebody else. */
        OVER
    }

    private final class Task implements PrioritisedTask, Comparable<Task> {

        private final int minX;
        private final int minY;
        private final int maxX;
        private final int maxY;
        private final Runnable run;
        private final long id;
        private Priority priority;
        private long order;
        private long stream;
        private State state = State.NEW;
        /** For the threads, while it is {@link State#PUSHED}. Each time another one. */
        @Nullable
        private PrioritisedTask inner;
        /** The one it has when it is pushed, for the count. */
        private int pushedAs;

        private Task(final int minX, final int minY, final int maxX, final int maxY, final Runnable run, final Priority priority, final long order, final long stream) {
            this.minX = minX;
            this.minY = minY;
            this.maxX = maxX;
            this.maxY = maxY;
            this.run = run;
            this.priority = priority;
            this.order = order;
            this.stream = stream;
            synchronized (FreeAreas.this) {
                this.id = FreeAreas.this.ids++;
            }
        }

        @Override
        public int compareTo(final Task other) {
            final int byPriority = Integer.compare(this.priority.priority, other.priority.priority);
            if (byPriority != 0) {
                return byPriority;
            }
            final int byOrder = Long.compare(this.order, other.order);
            return byOrder != 0 ? byOrder : Long.compare(this.id, other.id);
        }

        // ---- with the monitor

        private void take() {
            this.state = State.PUSHED;
            this.pushedAs = this.priority.priority;
            ++FreeAreas.this.pushed[this.pushedAs];
            for (int y = this.minY; y <= this.maxY; ++y) {
                for (int x = this.minX; x <= this.maxX; ++x) {
                    if (FreeAreas.this.taken.put(IntPairUtil.key(x, y), this) != null) {
                        throw new IllegalStateException("two tasks for chunk " + x + ", " + y);
                    }
                }
            }
            final PrioritisedTask[] self = new PrioritisedTask[1];
            this.inner = self[0] = FreeAreas.this.executor.createTask(() -> this.run(self[0]), this.priority, this.order, this.stream);
        }

        private void leave() {
            --FreeAreas.this.pushed[this.pushedAs];
            for (int y = this.minY; y <= this.maxY; ++y) {
                for (int x = this.minX; x <= this.maxX; ++x) {
                    FreeAreas.this.taken.remove(IntPairUtil.key(x, y));
                }
            }
            this.inner = null;
        }

        // ---- by any thread

        /** @param as the task of the executor that this is */
        private void run(final PrioritisedTask as) {
            synchronized (FreeAreas.this) {
                if (this.state != State.PUSHED || this.inner != as) {
                    return; // it was taken back or cancelled at this moment
                }
                this.state = State.RUNNING;
            }
            try {
                this.run.run();
            } finally {
                synchronized (FreeAreas.this) {
                    this.state = State.OVER;
                    this.leave();
                }
                FreeAreas.this.push();
            }
        }

        @Override
        public PrioritisedExecutor getExecutor() {
            return FreeAreas.this.executor;
        }

        @Override
        public boolean queue() {
            synchronized (FreeAreas.this) {
                if (this.state != State.NEW) {
                    return false;
                }
                this.state = State.WAITING;
                FreeAreas.this.waiting.add(this);
            }
            FreeAreas.this.push();
            return true;
        }

        @Override
        public boolean isQueued() {
            synchronized (FreeAreas.this) {
                return this.state == State.WAITING || this.state == State.PUSHED;
            }
        }

        @Override
        public boolean cancel() {
            final PrioritisedTask inner;
            synchronized (FreeAreas.this) {
                switch (this.state) {
                    case NEW -> {
                        this.state = State.OVER;
                        return true;
                    }
                    case WAITING -> {
                        FreeAreas.this.waiting.remove(this);
                        this.state = State.OVER;
                        inner = null;
                    }
                    case PUSHED -> {
                        inner = this.inner;
                        this.state = State.OVER;
                        this.leave();
                    }
                    default -> {
                        return false;
                    }
                }
            }
            if (inner != null) {
                inner.cancel();
            }
            FreeAreas.this.push(); // it may have kept others off its chunks
            return true;
        }

        @Override
        public boolean execute() {
            if (!this.cancel()) {
                return false;
            }
            this.run.run();
            return true;
        }

        @Override
        public Priority getPriority() {
            synchronized (FreeAreas.this) {
                return this.isOpen() ? this.priority : Priority.COMPLETING;
            }
        }

        private boolean isOpen() {
            return this.state != State.RUNNING && this.state != State.OVER;
        }

        /**
         * Nothing if it runs or has run.
         *
         * @param to returns null, or the same, if nothing has to be changed
         */
        private boolean change(final UnaryOperator<PriorityState> to) {
            final boolean waits;
            synchronized (FreeAreas.this) {
                final PriorityState before = this.getPriorityState();
                final PriorityState after = before == null ? null : to.apply(before);
                if (after == null || after.equals(before)) {
                    return false;
                }
                if (!Priority.isValidPriority(after.priority())) {
                    throw new IllegalArgumentException("Invalid priority " + after.priority());
                }
                waits = this.state == State.WAITING;
                if (waits) {
                    FreeAreas.this.waiting.remove(this); // before it gets another place
                }
                this.priority = after.priority();
                this.order = after.subOrder();
                this.stream = after.stream();
                if (waits) {
                    FreeAreas.this.waiting.add(this);
                } else if (this.state == State.PUSHED) {
                    this.inner.setPrioritySubOrderStream(this.priority, this.order, this.stream);
                }
            }
            if (waits) {
                FreeAreas.this.push();
            }
            return true;
        }

        @Override
        public boolean setPriority(final Priority priority) {
            return this.change(now -> new PriorityState(priority, now.subOrder(), now.stream()));
        }

        @Override
        public boolean raisePriority(final Priority priority) {
            return this.change(now -> now.priority().isHigherOrEqualPriority(priority) ? null : new PriorityState(priority, now.subOrder(), now.stream()));
        }

        @Override
        public boolean lowerPriority(final Priority priority) {
            return this.change(now -> now.priority().isLowerOrEqualPriority(priority) ? null : new PriorityState(priority, now.subOrder(), now.stream()));
        }

        @Override
        public long getSubOrder() {
            final PriorityState now = this.getPriorityState();
            return now == null ? 0L : now.subOrder();
        }

        @Override
        public boolean setSubOrder(final long subOrder) {
            return this.change(now -> new PriorityState(now.priority(), subOrder, now.stream()));
        }

        @Override
        public boolean raiseSubOrder(final long subOrder) {
            return this.change(now -> now.subOrder() >= subOrder ? null : new PriorityState(now.priority(), subOrder, now.stream()));
        }

        @Override
        public boolean lowerSubOrder(final long subOrder) {
            return this.change(now -> now.subOrder() <= subOrder ? null : new PriorityState(now.priority(), subOrder, now.stream()));
        }

        @Override
        public long getStream() {
            final PriorityState now = this.getPriorityState();
            return now == null ? 0L : now.stream();
        }

        @Override
        public boolean setStream(final long stream) {
            return this.change(now -> new PriorityState(now.priority(), now.subOrder(), stream));
        }

        @Override
        public boolean setPrioritySubOrderStream(final Priority priority, final long subOrder, final long stream) {
            return this.change(now -> new PriorityState(priority, subOrder, stream));
        }

        @Override
        @Nullable
        public PriorityState getPriorityState() {
            synchronized (FreeAreas.this) {
                return this.isOpen() ? new PriorityState(this.priority, this.order, this.stream) : null;
            }
        }
    }
}
