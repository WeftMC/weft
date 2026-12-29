package weft.net;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** In which order what several threads have sent in the pieces of a loop goes out. */
public class TapeStripsTest {

    private final List<String> out = new ArrayList<>();
    private final TapeStrips strips = new TapeStrips();

    private void piece(final int slot, final int place, final Object... what) {
        final TapeStrip strip = this.strips.strip(slot);
        strip.begin(place);
        for (final Object one : what) {
            if (one == Boolean.TRUE) {
                ++this.strips.part;
            } else {
                strip.add((TapeStrip.Step) () -> this.out.add((String) one));
            }
        }
        this.strips.ends(strip, place);
    }

    @Test
    public void whoGoesToAnotherLevelComesBehindWhatWasSentBefore() {
        this.strips.makeRoom(2, 4);
        this.piece(0, 0, "a");
        this.piece(1, 3, "b", Boolean.TRUE, "respawn of b"); // a listener of a later piece takes b away
        this.piece(0, 1, "c", Boolean.TRUE, "respawn of c", "c shown to b"); // and one of an earlier piece takes c to him
        this.piece(1, 2, "d");
        this.strips.sendParts();
        assertEquals(List.of("a", "b", "c", "respawn of b", "respawn of c", "c shown to b", "d"), this.out);
    }

    @Test
    public void theOrderOfTheLoopStaysWithinAPart() {
        this.strips.makeRoom(3, 5);
        this.piece(2, 4, "e");
        this.piece(1, 1, "b", "b2");
        this.piece(0, 0, Boolean.TRUE, "x");
        this.piece(2, 3, "z");
        this.piece(1, 2, "y", Boolean.TRUE);
        this.strips.sendParts();
        assertEquals(List.of("b", "b2", "e", "x", "y", "z"), this.out);
    }
}
