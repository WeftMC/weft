package weft.worldgen;

/** The values that a density function has at the blocks of one chunk, as {@code sampleVolume} over the chunk gives them (a single question may be rounded in another way). */
public interface BlockValues {

    /** False only if the value is 0 or less at every block of this part of a column, both heights included. True may be wrong, that only costs time. x and z from 0 to 15, y in the world. */
    boolean some(int x, int z, int fromY, int toY);

    float at(int x, int y, int z);
}
