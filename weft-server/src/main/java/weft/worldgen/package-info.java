/**
 * The generation of new chunks. {@link weft.worldgen.Steps} belongs to a world, {@link weft.worldgen.Terrain} to a chunk; the steps are made by three parts that know each other only by
 * the classes of this package: {@code compile} (noise), {@code ground} (surface, carvers), {@code climate} (biomes, octaves, structures).
 */
@org.jspecify.annotations.NullMarked
package weft.worldgen;
