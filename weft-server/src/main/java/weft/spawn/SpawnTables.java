package weft.spawn;

import com.google.common.collect.ImmutableMap;
import it.unimi.dsi.fastutil.objects.Reference2IntOpenHashMap;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.attribute.EnvironmentAttributeMap;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.attribute.EnvironmentAttributeSystem;
import net.minecraft.world.attribute.modifier.AttributeModifier;
import net.minecraft.world.attribute.modifier.MobSpawnSettingsModifier;
import net.minecraft.util.random.Weighted;
import net.minecraft.util.random.WeightedList;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.SpawnPlacementType;
import net.minecraft.world.entity.SpawnPlacementTypes;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.MobSpawnSettings;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSpawnOverride;
import net.minecraft.world.level.levelgen.structure.structures.NetherFortressStructure;
import org.bukkit.craftbukkit.generator.CustomChunkGenerator;
import weft.Switch;
import weft.Verify;
import weft.Weft;
import weft.ai.StateFacts;
import weft.entity.ClassInfo;

/**
 * What each mob category can spawn anywhere in one level, collected from all biomes and structures: plugins can put any
 * registered biome into any world. Used to skip spawn attempts that cannot succeed.
 *
 * <p>Plugins edit the spawn lists, the spawn rules and the configuration while the server runs. {@link #update()} compares
 * everything that the tables were made from and makes them again after a change. That takes about a microsecond.</p>
 *
 * <p>The mobs of a biome are an environment attribute: the dimension has a value, the biome replaces it or adds to it, and a timeline or
 * a plugin's own attributes could change that again with the time. Here is the value of each biome, computed once. If time has a
 * part in it, nothing is known.</p>
 */
public final class SpawnTables {

    public static final int GROUND = 1;
    public static final int WATER = 2;
    public static final int LAVA = 4;
    /** Some type of the category can spawn inside any block, or a plugin decides about the block. */
    public static final int ANYWHERE = 8;

    /** One more bit next to those of the categories: some type has a spawn cost in the biome. */
    static final int COSTS = 1 << 16;
    /** Water may freeze somewhere in the biome. */
    public static final int FREEZES = 1 << 17;
    /** There are fish, and Paper does not roll for them first, see {@link SpawnWalk#NO_FISH}. */
    static final int MANY_FISH = 1 << 18;

    private static final MobCategory[] CATEGORIES = MobCategory.values();
    /** They have the rules WaterAnimal.checkSurfaceWaterAnimalSpawnRules or AgeableWaterCreature.checkSurfaceAgeableWaterCreatureSpawnRules. */
    private static final Set<EntityType<?>> SURFACE_WATER_ANIMALS = Set.of(EntityTypes.COD, EntityTypes.SALMON, EntityTypes.PUFFERFISH, EntityTypes.SQUID, EntityTypes.DOLPHIN);

    /**
     * @param tables   where the table comes from
     * @param maxSteps the longest walk of a pack, at least the 4 steps before a type is chosen
     * @param places   the kinds of blocks in which the types can spawn, 0 if there is no type
     * @param minY     no type can spawn below this height
     * @param maxY     no type can spawn above this height
     * @param range    if no type can spawn as far away from the players as attempts start, else null
     */
    public record Table(SpawnTables tables, int maxSteps, int places, int minY, int maxY, @Nullable SpawnRange range) {
    }

    private final ServerLevel level;
    /** Made with the level, from the dimension as it was then. If somebody exchanges it, nobody knows what the new one says. */
    private final EnvironmentAttributeSystem attributes;
    private EnvironmentAttributeSystem seenAttributes;
    /** What the dimension says, which a biome changes. */
    private final MobSpawnSettings dimensionSettings;
    private final boolean dependsOnTime;
    private Map<Biome, MobSpawnSettings> settings = Map.of(); // by identity
    private boolean settingsKnown;
    private final Registry<Biome> biomes;
    private final Registry<Structure> structures;

    // What the tables were made from. The objects are compared by identity, see visitInputs.
    private final List<Holder<Biome>> biomeHolders = new ArrayList<>();
    private final List<Holder<Structure>> structureHolders = new ArrayList<>();
    private final Set<WeightedList<MobSpawnSettings.SpawnerData>> lists = Collections.newSetFromMap(new IdentityHashMap<>());
    private final Set<EntityType<?>> types = Collections.newSetFromMap(new IdentityHashMap<>());
    private WeightedList<?>[] listArray;
    private EntityType<?>[] typeArray;
    private List<Holder<Biome>> biomesWithFish = List.of();
    private Object[] inputs;
    private int seaLevel;
    private int stateGeneration; // SpawnStarts has copies of what depends on it
    private int animalMinY;
    private int animalMaxY;
    private int nautilusMinY;
    private int nautilusMaxY;

    private final Table[] tables = new Table[CATEGORIES.length];
    private final Set<EntityType<?>> typesWithCost = Collections.newSetFromMap(new IdentityHashMap<>());
    private final Reference2IntOpenHashMap<Object> categories = new Reference2IntOpenHashMap<>(); // of biomes and structures
    private int version;
    private boolean listsKnown;
    private boolean costsKnown;

    private static final Switch ROUND = Switch.of("spawntables.round", true);
    /** So many ticks takes a round over all inputs. */
    private static final int TURNS = 16;
    private int turn;
    private int next; // of inputs, during a check
    private boolean same;

    public SpawnTables(final ServerLevel level) {
        this.level = level;
        this.biomes = level.registryAccess().lookupOrThrow(Registries.BIOME);
        this.structures = level.registryAccess().lookupOrThrow(Registries.STRUCTURE);
        this.attributes = level.environmentAttributes();
        this.dimensionSettings = level.dimensionType().attributes().applyModifier(EnvironmentAttributes.NATURAL_MOB_SPAWNS, EnvironmentAttributes.NATURAL_MOB_SPAWNS.defaultValue());
        this.dependsOnTime = level.dimensionType().timelines().stream().anyMatch(timeline -> timeline.value().attributes().contains(EnvironmentAttributes.NATURAL_MOB_SPAWNS));
        this.build();
    }

    /** Another number after each change of the tables. */
    int version() {
        return this.version;
    }

    boolean areListsKnown() {
        return this.listsKnown;
    }

    /** A bit per category for which the biome has mobs. Only if the lists are known. */
    int categoriesIn(final Holder<Biome> biome) {
        return this.categories.getInt(biome.value());
    }

    /** A bit per category for which the structure brings its own mobs. Only if the lists are known. */
    int categoriesIn(final Structure structure) {
        return this.categories.getInt(structure);
    }

    /** What the category can spawn, or null if a plugin decides that in a way that cannot be looked into. */
    public Table of(final MobCategory category) {
        return this.listsKnown ? this.tables[category.ordinal()] : null;
    }

    /** False proves that the type has no spawn cost in any biome. */
    public boolean mayHaveSpawnCost(final EntityType<?> type) {
        return !this.costsKnown || this.typesWithCost.contains(type);
    }

    /**
     * EnvironmentAttributes.NATURAL_MOB_SPAWNS where this biome is. Only if the lists or the costs are known.
     */
    MobSpawnSettings settings(final Holder<Biome> biome) {
        final MobSpawnSettings settings = this.settings.get(biome.value());
        return settings != null ? settings : this.compute(biome.value()); // else it is not registered
    }

    /** What the value of that attribute at the block says about the type, or null. */
    MobSpawnSettings.@Nullable MobSpawnCost costAt(final EntityType<?> type, final BlockPos pos) {
        if (!this.mayHaveSpawnCost(type)) {
            return null;
        }
        final MobSpawnSettings settings = this.settingsKnown ? this.settings(this.level.getBiome(pos)) : this.level.environmentAttributes().getValue(EnvironmentAttributes.NATURAL_MOB_SPAWNS, pos);
        return settings.getMobSpawnCost(type);
    }

    /** As the layers of EnvironmentAttributeSystem do, without those that depend on time. */
    private MobSpawnSettings compute(final Biome biome) {
        return EnvironmentAttributes.NATURAL_MOB_SPAWNS.sanitizeValue(biome.getAttributes().applyModifier(EnvironmentAttributes.NATURAL_MOB_SPAWNS, this.dimensionSettings));
    }

    /** What the biome itself brings, or null. */
    private static EnvironmentAttributeMap.@Nullable Entry<MobSpawnSettings, ?> entry(final Biome biome) {
        return biome.getAttributes().get(EnvironmentAttributes.NATURAL_MOB_SPAWNS);
    }

    /** One of three objects from which the settings of a biome are made. */
    private static @Nullable Object source(final Biome biome, final int part) {
        final EnvironmentAttributeMap.Entry<MobSpawnSettings, ?> entry = entry(biome);
        if (part == 0 || entry == null) {
            return entry;
        }
        return entry.argument() instanceof final MobSpawnSettings settings ? part == 1 ? settings.weft$spawners() : settings.weft$spawnCosts() : null;
    }

    /** Call this before using the tables, once per tick and after code that may have edited something. */
    public void update() {
        if (!this.isCurrent()) {
            this.build();
        }
    }

    private boolean isCurrent() {
        final int seaLevel = this.level.getSeaLevel();
        if (seaLevel != this.seaLevel || StateFacts.stateGeneration() != this.stateGeneration || this.animalMinY(seaLevel, 13) != this.animalMinY || this.animalMaxY(seaLevel, 0) != this.animalMaxY
            || this.animalMinY(seaLevel, 25) != this.nautilusMinY || this.animalMaxY(seaLevel, 5) != this.nautilusMaxY
            || this.level.environmentAttributes() != this.seenAttributes || this.biomes.size() != this.biomeHolders.size() || this.structures.size() != this.structureHolders.size()) {
            return false;
        }
        if (ROUND.on()) {
            final boolean same = this.isPartCurrent();
            if (Weft.VERIFY && same) {
                Verify.check("spawntables.round", this.isAllCurrent(), () -> "somebody has exchanged the spawns of a biome, a structure or a type");
            }
            return same;
        }
        return this.isAllCurrent();
    }

    private boolean isAllCurrent() {
        this.next = 0;
        this.same = true;
        this.visitInputs(input -> this.same &= this.inputs[this.next++] == input);
        return this.same;
    }

    /**
     * The generator and the tags in every tick, because both can change by themselves. Nothing in the server or in its API writes the others once it runs. So for a plugin that does it by
     * reflection there is only a slow round over them.
     */
    private boolean isPartCurrent() {
        final Object[] inputs = this.inputs;
        if (inputs[0] != this.level.getChunkSource().getGenerator()) {
            return false;
        }
        int next = inputs.length - this.biomesWithFish.size();
        final int fixed = next;
        for (final Holder<Biome> biome : this.biomesWithFish) {
            if (inputs[next++] != (Object)biome.is(BiomeTags.REDUCED_WATER_AMBIENT_SPAWNS)) {
                return false;
            }
        }
        this.turn = this.turn + 1 & TURNS - 1;
        for (int i = 1 + this.turn; i < fixed; i += TURNS) {
            if (inputs[i] != this.input(i - 1)) {
                return false;
            }
        }
        return true;
    }

    /** One of {@link #visitInputs}, counted from the first biome. */
    private Object input(int index) {
        final int biomes = 3 * this.biomeHolders.size();
        if (index < biomes) {
            return source(this.biomeHolders.get(index / 3).value(), index % 3);
        }
        index -= biomes;
        if (index < this.structureHolders.size()) {
            return this.structureHolders.get(index).value().spawnOverrides();
        }
        index -= this.structureHolders.size();
        return index < this.listArray.length ? this.listArray[index].unwrap() : SpawnPlacements.weft$rules(this.typeArray[index - this.listArray.length]);
    }

    // a config reload writes into the same objects, so these two are compared by value
    private int animalMinY(final int seaLevel, final int below) {
        return this.level.paperConfig().entities.spawning.wateranimalSpawnHeight.minimum.or(seaLevel - below);
    }

    private int animalMaxY(final int seaLevel, final int below) {
        return this.level.paperConfig().entities.spawning.wateranimalSpawnHeight.maximum.or(seaLevel - below);
    }

    /** Always visits the same number of objects as long as the holders, lists and types are the same. */
    private void visitInputs(final Consumer<Object> visitor) {
        visitor.accept(this.level.getChunkSource().getGenerator());
        for (final Holder<Biome> biome : this.biomeHolders) {
            for (int part = 0; part < 3; ++part) {
                visitor.accept(source(biome.value(), part));
            }
        }
        for (final Holder<Structure> structure : this.structureHolders) {
            visitor.accept(structure.value().spawnOverrides());
        }
        for (final WeightedList<?> list : this.listArray) {
            visitor.accept(list.unwrap());
        }
        for (final EntityType<?> type : this.typeArray) {
            visitor.accept(SpawnPlacements.weft$rules(type));
        }
        for (final Holder<Biome> biome : this.biomesWithFish) { // tags can be loaded again
            visitor.accept(biome.is(BiomeTags.REDUCED_WATER_AMBIENT_SPAWNS));
        }
    }

    private void build() {
        ++this.version;
        this.stateGeneration = StateFacts.stateGeneration(); // before the states are read
        this.seaLevel = this.level.getSeaLevel();
        this.animalMinY = this.animalMinY(this.seaLevel, 13);
        this.animalMaxY = this.animalMaxY(this.seaLevel, 0);
        this.nautilusMinY = this.animalMinY(this.seaLevel, 25);
        this.nautilusMaxY = this.animalMaxY(this.seaLevel, 5);
        this.biomeHolders.clear();
        this.biomes.listElements().forEach(this.biomeHolders::add);
        this.structureHolders.clear();
        this.structures.listElements().forEach(this.structureHolders::add);

        this.seenAttributes = this.level.environmentAttributes();
        this.settingsKnown = this.seenAttributes == this.attributes && !this.dependsOnTime;
        final Map<Biome, MobSpawnSettings> computed = new IdentityHashMap<>();
        for (final Holder<Biome> biome : this.biomeHolders) {
            final EnvironmentAttributeMap.Entry<MobSpawnSettings, ?> entry = entry(biome.value());
            // the server has one way to change the value, and its argument is in the inputs
            this.settingsKnown &= entry == null || entry.modifier() instanceof MobSpawnSettingsModifier || (Object)entry.modifier() == (Object)AttributeModifier.override();
            computed.put(biome.value(), this.compute(biome.value()));
        }
        this.settings = computed; // a new map, others may read the old one
        this.listsKnown = this.settingsKnown && usesServerLists(this.level.getChunkSource().getGenerator());
        this.costsKnown = this.settingsKnown;
        this.typesWithCost.clear();
        for (final MobSpawnSettings settings : computed.values()) {
            this.listsKnown &= isImmutable(settings.weft$spawners());
            this.costsKnown &= isImmutable(settings.weft$spawnCosts());
            this.typesWithCost.addAll(settings.weft$spawnCosts().keySet());
        }
        for (final Holder<Structure> structure : this.structureHolders) {
            this.listsKnown &= isImmutable(structure.value().spawnOverrides());
        }

        this.categories.clear();
        this.categories.defaultReturnValue(SpawnReach.ALL); // not registered, so anything is possible
        this.biomesWithFish = this.biomeHolders.stream().filter(biome -> !this.settings(biome).getMobsToSpawn(MobCategory.WATER_AMBIENT).isEmpty()).toList();
        for (final Holder<Biome> biome : this.biomeHolders) {
            final MobSpawnSettings settings = this.settings(biome);
            this.categories.put(biome.value(), categoriesWith(settings::getMobsToSpawn) | (this.costsKnown && settings.weft$spawnCosts().isEmpty() ? 0 : COSTS)
                | (biome.value().weft$mayFreeze(this.level.getMaxY(), this.seaLevel) ? FREEZES : 0)
                | (this.biomesWithFish.contains(biome) && !biome.is(BiomeTags.REDUCED_WATER_AMBIENT_SPAWNS) ? MANY_FISH : 0));
        }
        this.structureHolders.forEach(structure -> {
            final int categories = categoriesWith(category -> {
                final StructureSpawnOverride override = structure.value().spawnOverrides().get(category);
                return override == null ? WeightedList.of() : override.spawns();
            });
            this.categories.put(structure.value(), categories | ((categories >> MobCategory.WATER_AMBIENT.ordinal() & 1) != 0 ? MANY_FISH : 0));
        });

        this.lists.clear();
        this.types.clear();
        for (final MobCategory category : CATEGORIES) {
            this.tables[category.ordinal()] = this.table(category);
        }
        this.listArray = this.lists.toArray(new WeightedList<?>[0]);
        this.typeArray = this.types.toArray(new EntityType<?>[0]);
        final List<Object> inputs = new ArrayList<>();
        this.visitInputs(inputs::add);
        this.inputs = inputs.toArray();
    }

    private static int categoriesWith(final Function<MobCategory, WeightedList<MobSpawnSettings.SpawnerData>> lists) {
        int categories = 0;
        for (final MobCategory category : CATEGORIES) {
            if (!lists.apply(category).isEmpty()) {
                categories |= 1 << category.ordinal();
            }
        }
        return categories;
    }

    private Table table(final MobCategory category) {
        final Set<WeightedList<MobSpawnSettings.SpawnerData>> lists = Collections.newSetFromMap(new IdentityHashMap<>());
        for (final Holder<Biome> biome : this.biomeHolders) {
            lists.add(this.settings(biome).getMobsToSpawn(category));
            // the value of a biome that adds to the dimension's has a copy of the list
            if (source(biome.value(), 1) instanceof final Map<?, ?> spawners && spawners.get(category) instanceof final WeightedList<?> list) {
                this.lists.add((WeightedList<MobSpawnSettings.SpawnerData>)list);
            }
        }
        this.lists.add(this.dimensionSettings.getMobsToSpawn(category));
        for (final Holder<Structure> structure : this.structureHolders) {
            final StructureSpawnOverride override = structure.value().spawnOverrides().get(category);
            if (override != null) {
                lists.add(override.spawns());
            }
        }
        if (category == MobCategory.MONSTER) {
            lists.add(NetherFortressStructure.FORTRESS_ENEMIES);
        }
        this.lists.addAll(lists);

        int maxSteps = 4;
        int places = 0;
        int minY = Integer.MAX_VALUE;
        int maxY = Integer.MIN_VALUE;
        double range = 0.0;
        for (final WeightedList<MobSpawnSettings.SpawnerData> list : lists) {
            for (final Weighted<MobSpawnSettings.SpawnerData> entry : list.unwrap()) {
                final MobSpawnSettings.SpawnerData data = entry.value();
                this.types.add(data.type());
                maxSteps = Math.max(maxSteps, data.count().maxInclusive());
                places |= place(SpawnPlacements.getPlacementType(data.type()));
                range = Math.max(range, data.type().canSpawnFarFromPlayer() ? Double.POSITIVE_INFINITY : data.type().getCategory().getDespawnDistance());
                // the rules in force may be a plugin's
                final boolean serverRules = SpawnPlacements.weft$hasServerRules(data.type());
                if (serverRules && SURFACE_WATER_ANIMALS.contains(data.type())) {
                    minY = Math.min(minY, this.animalMinY);
                    maxY = Math.max(maxY, this.animalMaxY);
                } else if (serverRules && data.type() == EntityTypes.NAUTILUS) { // AbstractNautilus.checkNautilusSpawnRules
                    minY = Math.min(minY, this.nautilusMinY);
                    maxY = Math.max(maxY, this.nautilusMaxY);
                } else if (serverRules && data.type() == EntityTypes.GLOW_SQUID) {
                    minY = Integer.MIN_VALUE;
                    maxY = Math.max(maxY, this.seaLevel - 33); // GlowSquid.checkGlowSquidSpawnRules
                } else {
                    minY = Integer.MIN_VALUE;
                    maxY = Integer.MAX_VALUE;
                }
            }
        }
        return new Table(this, maxSteps, places, minY, maxY, SpawnRange.of(maxSteps, range));
    }

    private static int place(final SpawnPlacementType type) {
        return type == SpawnPlacementTypes.ON_GROUND ? GROUND
            : type == SpawnPlacementTypes.IN_WATER ? WATER
            : type == SpawnPlacementTypes.IN_LAVA ? LAVA
            : ANYWHERE;
    }

    /** Whether the generator takes its lists from the biomes and structures, as the server's generators do. */
    private static boolean usesServerLists(final ChunkGenerator generator) {
        final Class<?>[] arguments = {Level.class, StructureManager.class, MobCategory.class, BlockPos.class};
        if (generator instanceof CustomChunkGenerator custom) { // the server's wrapper around a plugin's Bukkit generator
            return ClassInfo.declaredBy(generator.getClass(), CustomChunkGenerator.class, "getMobsAt", arguments) && usesServerLists(custom.getDelegate());
        }
        return ClassInfo.declaredBy(generator.getClass(), ChunkGenerator.class, "getMobsAt", arguments);
    }

    /** Then an unchanged map has unchanged contents. */
    private static boolean isImmutable(final Map<?, ?> map) {
        return map instanceof ImmutableMap || map.getClass() == Map.of().getClass();
    }
}
