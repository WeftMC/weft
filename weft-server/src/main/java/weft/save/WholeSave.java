package weft.save;

import java.util.concurrent.atomic.LongAdder;
import java.util.function.Supplier;
import net.minecraft.world.level.chunk.LevelChunk;
import org.jspecify.annotations.Nullable;
import weft.Switch;
import weft.Verify;
import weft.Weft;
import weft.area.Here;

/**
 * A save by the thread of an area is done in one go. What is read of a chunk or a player and the write of it belong together: if the thread stood still in between, because something belongs to another area or
 * somebody listens, the server thread could save the same chunk, unload and empty it meanwhile, and what is left of it would be written over the good one: chests without content, no entities.
 *
 * <p>So whoever saves does not wait. Where he would have to ({@link weft.lane.Lane}, the one place where the thread of an area waits for the server thread) the save ends, and nothing of the part that was being
 * read is written or marked as saved. The server thread does it then from the beginning, and looks first whether it is still there.</p>
 *
 * <p><b>Why nobody comes in between any more.</b> A chunk is unloaded, gets another status, and land goes to another area only on the server thread and after it has reached the area of that land. An area comes to
 * rest between two saves, never in one. The unload takes the parts of a chunk out of its holder before it asks for the area; it saves and empties them after that, so what is written until then is as good as its own
 * write, and older. {@code NewChunkHolder} looks at that once more at each write.</p>
 */
public final class WholeSave {

    /** Off: who has to wait in a save goes on with it afterwards, whatever has happened. */
    private static final Switch SWITCH = Switch.of("saves.whole", true);

    /** For {@link Here#saving}. */
    private static final byte NO = 0, SAVES = 1, ENDED = 2;

    private static final LongAdder AGAIN = new LongAdder();

    /** No exception, because whoever saves many things catches the exceptions of each and goes on with the next one. */
    private static final class Waits extends Error {
        static final Waits INSTANCE = new Waits();

        private Waits() {
            super("a save by the thread of an area does not wait for the server thread", null, false, false);
        }
    }

    private WholeSave() {
    }

    public static boolean isOn() {
        return SWITCH.on();
    }

    /** Whether the thread of an area may begin with this chunk of its land at all. One that is not FULL any more still says the area that it had then, and to read its block entities would be to wait for that one. */
    public static boolean mayBegin(final LevelChunk chunk) {
        return !SWITCH.on() || Here.ownsChunk(chunk);
    }

    /**
     * Runs the save. On the server thread, and for threads that tick nothing, just that: nobody unloads anything while it saves.
     *
     * @return false if it had to end before all was written. The caller has the server thread do it, see {@link weft.lane.Lane#call(Runnable)}
     */
    public static boolean run(final Runnable save) {
        final Here here = Here.orNull();
        if (here == null || !here.ofAreaThread || here.saving != NO || !SWITCH.on()) {
            save.run();
            return true;
        }
        if (Weft.VERIFY) {
            Verify.check("saves without a team", here.area != null && here.area.team == null, () -> here + " in " + here.area);
        }
        here.saving = SAVES;
        try {
            save.run();
            return here.saving == SAVES;
        } catch (final Throwable thrown) {
            if (here.saving == SAVES) {
                throw thrown;
            }
            return false;
        } finally {
            if (here.saving == ENDED) {
                AGAIN.increment();
            }
            here.saving = NO;
        }
    }

    /** The thread of an area is about to wait for the server thread. Does not return if it saves something. */
    public static void beforeWaiting(final Here here) {
        if (here.saving != NO) {
            here.saving = ENDED;
            throw Waits.INSTANCE;
        }
    }

    /**
     * Before something is not only read in a save but made there, and somebody is asked about it, as the trades of a villager. Does not return if the thread of an area saves: the server thread makes it in the save that it does then.
     * To be called before anything of it is changed, because nobody takes that back.
     */
    public static void beforeMaking() {
        final Here here = Here.orNull();
        if (here != null) {
            beforeWaiting(here);
        }
    }

    /** With -Dweft.verify=true, where it is made: nobody has come here in the save of an area. */
    public static void makes(final Supplier<String> what) {
        final Here here = Here.orNull();
        Verify.check("trades made in the save of an area", here == null || here.saving == NO, what);
    }

    /** Before something is written, or marked as saved: does not return if the save has ended already and somebody has caught that. */
    public static void beforeWriting() {
        final Here here = Here.orNull();
        if (here != null && here.saving == ENDED) {
            throw Waits.INSTANCE;
        }
    }

    /** First in a {@code catch} for everything around something that is saved: the end of the save is no error of what was read. */
    public static void passOn(final Throwable thrown) {
        if (thrown == Waits.INSTANCE) {
            throw Waits.INSTANCE;
        }
        beforeWriting();
    }

    /** For {@code NewChunkHolder}: a part of a chunk is about to be written that is not in its holder any more. Written only if the unload has not begun with it. */
    public static boolean isWhole(final boolean isWhole, final @Nullable Supplier<String> what) {
        if (Weft.VERIFY) {
            Verify.check("chunks written after their unload", isWhole, what);
        }
        return isWhole || !SWITCH.on();
    }

    /** How many saves the server thread had to do from the beginning. */
    public static long again() {
        return AGAIN.sum();
    }
}
