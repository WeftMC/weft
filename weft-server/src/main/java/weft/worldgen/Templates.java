package weft.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import org.jspecify.annotations.Nullable;
import weft.Switch;
import weft.Verify;
import weft.Weft;

/**
 * Which blocks of a building lie in the chunk being built. A building is placed once per chunk it reaches into. Since 26.3 the game itself leaves out the blocks in other
 * chunks before anything is asked about them, unless a processor wants the whole piece, but it still makes two positions for each of them. This needs none.
 */
public final class Templates {

    public static final Switch SWITCH = Switch.of("gen.templates", true);

    private final StructurePlaceSettings settings;
    private final BlockPos position;
    private final BoundingBox box;
    private final BlockPos origin;
    // turning and mirroring move x and z by the same step for every block, and leave y alone
    private final int xAlongX;
    private final int zAlongX;
    private final int xAlongZ;
    private final int zAlongZ;

    private Templates(final StructurePlaceSettings settings, final BlockPos position, final BoundingBox box) {
        this.settings = settings;
        this.position = position;
        this.box = box;
        this.origin = this.place(BlockPos.ZERO);
        final BlockPos alongX = this.place(new BlockPos(1, 0, 0));
        final BlockPos alongZ = this.place(new BlockPos(0, 0, 1));
        this.xAlongX = alongX.getX() - this.origin.getX();
        this.zAlongX = alongX.getZ() - this.origin.getZ();
        this.xAlongZ = alongZ.getX() - this.origin.getX();
        this.zAlongZ = alongZ.getZ() - this.origin.getZ();
    }

    /** For {@link StructureTemplate#processBlockInfos}, if only the blocks in the box count. Null if this is turned off. */
    public static @Nullable Templates of(final StructurePlaceSettings settings, final BlockPos position, final BoundingBox box) {
        return SWITCH.on() ? new Templates(settings, position, box) : null;
    }

    private BlockPos place(final BlockPos block) {
        return StructureTemplate.calculateRelativePosition(this.settings, block).offset(this.position);
    }

    /** Whether the block of the template gets into the box. */
    public boolean has(final BlockPos block) {
        final int x = this.origin.getX() + block.getX() * this.xAlongX + block.getZ() * this.xAlongZ;
        final int y = this.origin.getY() + block.getY();
        final int z = this.origin.getZ() + block.getX() * this.zAlongX + block.getZ() * this.zAlongZ;
        final BoundingBox box = this.box;
        final boolean inside = x >= box.minX() && x <= box.maxX() && z >= box.minZ() && z <= box.maxZ() && y >= box.minY() && y <= box.maxY();
        if (Weft.VERIFY) {
            Verify.check("gen.templates blocks", inside == box.isInside(this.place(block)), () -> block + " at " + this.position + " in " + box);
        }
        return inside;
    }
}
