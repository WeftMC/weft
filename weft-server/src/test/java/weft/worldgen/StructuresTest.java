package weft.worldgen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Random;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.placement.AbstractSpreadingStructurePlacement.FrequencyReductionMethod;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.apache.commons.lang3.mutable.MutableObject;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import weft.worldgen.climate.FreeSpace;
import weft.worldgen.climate.Spread;

/** Places of structures against the generators of the game, and the space for their pieces against its shapes. */
class StructuresTest {

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static int coordinate(final Random random) {
        return switch (random.nextInt(4)) {
            case 0 -> random.nextInt(100) - 50;
            case 1 -> random.nextInt(3_750_000) - 1_875_000;
            case 2 -> random.nextInt();
            default -> new int[] {0, -1, 1, 1_875_000, -1_875_000, Integer.MAX_VALUE, Integer.MIN_VALUE}[random.nextInt(7)];
        };
    }

    @Test
    void theSamePlaces() {
        final Random random = new Random(6L + Long.getLong("weft.test.seed", 0L));
        for (int n = 0; n < 300_000; ++n) {
            final long seed = n % 5 == 0 ? random.nextInt(10) - 5 : random.nextLong();
            final int x = coordinate(random);
            final int z = coordinate(random);
            final int salt = random.nextInt(3) == 0 ? random.nextInt(4) : random.nextInt();
            final int spacing = 1 + random.nextInt(random.nextBoolean() ? 4 : 4096);
            final int separation = random.nextInt(spacing);
            final RandomSpreadType type = RandomSpreadType.values()[random.nextInt(2)];
            final WorldgenRandom paper = new WorldgenRandom(new LegacyRandomSource(0L));
            final int gridX = Math.floorDiv(x, spacing);
            final int gridZ = Math.floorDiv(z, spacing);
            paper.setLargeFeatureWithSalt(seed, gridX, gridZ, salt);
            final int inX = type.evaluate(paper, spacing - separation);
            final int inZ = type.evaluate(paper, spacing - separation);
            assertEquals(new ChunkPos(gridX * spacing + inX, gridZ * spacing + inZ), Spread.place(seed, x, z, salt, spacing, separation, type));
        }
    }

    @Test
    void theSameChances() {
        final Random random = new Random(7L + Long.getLong("weft.test.seed", 0L));
        int yes = 0;
        for (int n = 0; n < 400_000; ++n) {
            final long seed = n % 5 == 0 ? random.nextInt(10) - 5 : random.nextLong();
            final int x = coordinate(random);
            final int z = coordinate(random);
            final int salt = random.nextInt();
            final float chance = switch (random.nextInt(4)) {
                case 0 -> 0.004F;
                case 1 -> 0.2F;
                case 2 -> random.nextInt(2);
                default -> random.nextFloat();
            };
            final Integer override = random.nextInt(3) == 0 ? random.nextInt() : null;
            final FrequencyReductionMethod method = FrequencyReductionMethod.values()[n % 4];
            final WorldgenRandom paper = new WorldgenRandom(new LegacyRandomSource(0L));
            final boolean right = switch (method) { // as in AbstractSpreadingStructurePlacement
                case DEFAULT -> {
                    paper.setLargeFeatureWithSalt(seed, salt, x, z);
                    yield paper.nextFloat() < chance;
                }
                case LEGACY_TYPE_1 -> {
                    final int cx = x >> 4;
                    final int cz = z >> 4;
                    paper.setSeed(cx ^ cz << 4 ^ seed);
                    paper.nextInt();
                    yield paper.nextInt((int)(1.0F / chance)) == 0;
                }
                case LEGACY_TYPE_2 -> {
                    paper.setLargeFeatureWithSalt(seed, x, z, override != null ? override : 10387320);
                    yield paper.nextFloat() < chance;
                }
                case LEGACY_TYPE_3 -> {
                    if (override == null) {
                        paper.setLargeFeatureSeed(seed, x, z);
                    } else {
                        paper.setLargeFeatureWithSalt(seed, x, z, override);
                    }
                    yield paper.nextDouble() < chance;
                }
            };
            assertEquals(right, Spread.starts(method, seed, salt, x, z, chance, override));
            yes += right ? 1 : 0;
        }
        assertTrue(yes > 20_000);
    }

    @Test
    void theSameFreeSpace() {
        final Random random = new Random(8L + Long.getLong("weft.test.seed", 0L));
        int fits = 0;
        int asked = 0;
        for (int n = 0; n < 150; ++n) {
            final int x = random.nextInt(3) == 0 ? 29_999_900 : random.nextInt(1000) - 500;
            final int z = random.nextInt(3) == 0 ? -29_999_900 : random.nextInt(1000) - 500;
            final int y = random.nextInt(200) - 100;
            final int reach = 5 + random.nextInt(40);
            final int up = random.nextInt(20) == 0 ? 0 : random.nextInt(30);
            final AABB outer = new AABB(x - reach, y - up, z - reach, x + reach + 1, y + up, z + reach + 1);
            final BoundingBox first = box(random, x, y, z, 6);
            final MutableObject<VoxelShape> space = FreeSpace.around(outer, first);
            VoxelShape shape = Shapes.join(Shapes.create(outer), Shapes.create(AABB.of(first)), BooleanOp.ONLY_FIRST);
            if (!(space instanceof final FreeSpace own)) {
                assertTrue(!FreeSpace.SWITCH.enabled());
                return;
            }
            for (int i = 0; i < 120; ++i) {
                final BoundingBox box = box(random, x, y, z, reach + 4);
                final boolean right = !Shapes.joinIsNotEmpty(shape, Shapes.create(AABB.of(box).deflate(0.25)), BooleanOp.ONLY_SECOND);
                assertEquals(right, own.fits(box));
                assertTrue(own.fitsAside(box) || !right);
                ++asked;
                if (right) {
                    ++fits;
                    own.take(box);
                    shape = Shapes.joinUnoptimized(shape, Shapes.create(AABB.of(box)), BooleanOp.ONLY_FIRST);
                }
            }
        }
        assertTrue(fits > asked / 30, fits + " of " + asked);
    }

    private static BoundingBox box(final Random random, final int x, final int y, final int z, final int away) {
        final int minX = x + random.nextInt(2 * away) - away;
        final int minY = y + random.nextInt(24) - 12;
        final int minZ = z + random.nextInt(2 * away) - away;
        return new BoundingBox(minX, minY, minZ, minX + random.nextInt(9), minY + random.nextInt(9), minZ + random.nextInt(9));
    }
}
