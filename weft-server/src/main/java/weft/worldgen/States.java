package weft.worldgen;

import java.util.IdentityHashMap;
import java.util.Map;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The block states that the terrain of one world is made of, as numbers from 0 to 255; 0 is air. A number stays what it is as long as the world is loaded, so code that is made once
 * per world may keep it. All generation threads use the same object.
 */
public final class States {

    public static final int AIR = 0;
    /** The answer if there are too many states. Then the chunk goes Paper's way. */
    public static final int FULL = -1;

    private final BlockState[] states = new BlockState[256];
    private volatile Map<BlockState, Integer> numbers = Map.of(); // never changed, only replaced
    private volatile int count;

    public States() {
        this.id(Blocks.AIR.defaultBlockState());
    }

    /** The number of a state, a new one if it has none. */
    public int id(final BlockState state) {
        final Integer known = this.numbers.get(state);
        return known != null ? known : this.add(state);
    }

    private synchronized int add(final BlockState state) {
        final Integer known = this.numbers.get(state);
        if (known != null) {
            return known;
        }
        final int id = this.count;
        if (id == this.states.length) {
            return FULL;
        }
        this.states[id] = state;
        final Map<BlockState, Integer> more = new IdentityHashMap<>(this.numbers);
        more.put(state, id);
        this.numbers = more;
        this.count = id + 1; // after the state is there
        return id;
    }

    public BlockState state(final int id) {
        return this.states[id];
    }

    public int count() {
        return this.count;
    }

    /** For {@code LevelChunkSection.weft$fill}: not to be written to. */
    BlockState[] all() {
        return this.states;
    }
}
