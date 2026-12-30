package weft.worldgen.climate;

import java.util.Arrays;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.block.JigsawBlock;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.apache.commons.lang3.mutable.MutableObject;
import weft.Switch;
import weft.Verify;
import weft.Weft;

/**
 * The room that is left for more pieces of a village or a trial chamber. Paper keeps it as one shape, a grid with a plane for each side of each piece, and compares and rebuilds the whole
 * grid for each piece that it tries. Here it is a box and the boxes that were taken out of it.
 *
 * <p>All boxes have whole numbers. A piece is tried a quarter of a block smaller on each side, so it fits if it is in the outer box and shares no block with a box that was taken.</p>
 */
public final class FreeSpace extends MutableObject<VoxelShape> {

    public static final Switch SWITCH = Structures.SWITCH;

    private boolean started;
    private double minX, minY, minZ, maxX, maxY, maxZ;
    private int[] taken = new int[6 * 8];
    private int count;

    private FreeSpace() {
    }

    /** Nothing yet: {@link #start} comes before the first question. */
    public static MutableObject<VoxelShape> create() {
        return SWITCH.on() ? new FreeSpace() : new MutableObject<>();
    }

    /** The space of a whole structure without its first piece. */
    public static MutableObject<VoxelShape> around(final AABB outer, final BoundingBox first) {
        if (SWITCH.on() && whole(outer)) {
            final FreeSpace space = new FreeSpace();
            space.start(outer);
            space.take(first);
            return space;
        }
        return new MutableObject<>(Shapes.join(Shapes.create(outer), Shapes.create(AABB.of(first)), BooleanOp.ONLY_FIRST));
    }

    private static boolean whole(final AABB box) {
        return box.minX == Math.rint(box.minX) && box.minY == Math.rint(box.minY) && box.minZ == Math.rint(box.minZ)
            && box.maxX == Math.rint(box.maxX) && box.maxY == Math.rint(box.maxY) && box.maxZ == Math.rint(box.maxZ);
    }

    public boolean started() {
        return this.started;
    }

    public void start(final AABB outer) {
        this.started = true;
        this.minX = outer.minX;
        this.minY = outer.minY;
        this.minZ = outer.minZ;
        this.maxX = outer.maxX;
        this.maxY = outer.maxY;
        this.maxZ = outer.maxZ;
        if (Weft.VERIFY) {
            this.setValue(Shapes.create(outer));
        }
    }

    /** False if the box is out of the outer box at every height. */
    public boolean fitsAside(final BoundingBox box) {
        return box.minX() >= this.minX && box.maxX() + 1.0 <= this.maxX && box.minZ() >= this.minZ && box.maxZ() + 1.0 <= this.maxZ;
    }

    public boolean fits(final BoundingBox box) {
        final boolean fits = this.fitsAside(box) && box.minY() >= this.minY && box.maxY() + 1.0 <= this.maxY && this.isFree(box);
        if (Weft.VERIFY) {
            Verify.check("gen.freespace", fits == !Shapes.joinIsNotEmpty(this.get(), Shapes.create(AABB.of(box).deflate(0.25)), BooleanOp.ONLY_SECOND), () -> box + " among " + this.count);
        }
        return fits;
    }

    private boolean isFree(final BoundingBox box) {
        final int[] taken = this.taken;
        for (int at = this.count * 6 - 6; at >= 0; at -= 6) { // the last ones are the nearest
            if (box.maxX() >= taken[at] && box.minX() <= taken[at + 3] && box.maxZ() >= taken[at + 2] && box.minZ() <= taken[at + 5] && box.maxY() >= taken[at + 1] && box.minY() <= taken[at + 4]) {
                return false;
            }
        }
        return true;
    }

    public void take(final BoundingBox box) {
        int at = this.count++ * 6;
        if (at == this.taken.length) {
            this.taken = Arrays.copyOf(this.taken, at * 2);
        }
        this.taken[at++] = box.minX();
        this.taken[at++] = box.minY();
        this.taken[at++] = box.minZ();
        this.taken[at++] = box.maxX();
        this.taken[at++] = box.maxY();
        this.taken[at] = box.maxZ();
        if (Weft.VERIFY) {
            this.setValue(Shapes.joinUnoptimized(this.get(), Shapes.create(AABB.of(box)), BooleanOp.ONLY_FIRST));
        }
    }

    /** Whether one of these can be attached at all. If not, Paper only measures pools and tries nothing. */
    public static boolean canAttach(final StructureTemplate.JigsawBlockInfo source, final Iterable<StructureTemplate.JigsawBlockInfo> targets) {
        for (final StructureTemplate.JigsawBlockInfo target : targets) {
            if (JigsawBlock.canAttach(source, target)) {
                return true;
            }
        }
        return false;
    }
}
