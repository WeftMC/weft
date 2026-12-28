package weft.turn;

import com.mojang.logging.LogUtils;
import java.lang.classfile.ClassFile;
import java.lang.constant.ClassDesc;
import java.lang.constant.ConstantDescs;
import java.lang.constant.MethodTypeDesc;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.invoke.VarHandle;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityReference;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.behavior.EntityTracker;
import net.minecraft.world.entity.ai.goal.GoalSelector;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemorySlot;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

/**
 * The entities that an entity refers to: a target, an owner, a leader, a partner, a leash. Half of all mobs that turns look at are found that way and not by a
 * search. A reference counts whether the next turn is going to use it or not. What a final field
 * refers to is left out: the mob to which a goal belongs.
 */
public final class Links {

    private static final Logger LOGGER = LogUtils.getLogger();

    /** The fields that can refer to an entity, class by class. The compiler can not follow reflection, and a turn has no time for it. */
    private static final ClassValue<Fields[]> FIELDS = new ClassValue<>() {
        @Override
        protected Fields[] computeValue(final Class<?> type) {
            return fieldsOf(type);
        }
    };

    /**
     * Those fields of one class that can refer to an entity, without those of the classes above it. The code that reads them is made for the class and is let into its nest, as if it stood there: most of the
     * fields are private. Until 1.21.11 this was done by {@code sun.misc.Unsafe}, which Java 25 warns of and later versions do not have.
     */
    public abstract static class Fields {

        /** Whether one of them refers to somebody, see {@link Links#isSomebody}. */
        public abstract boolean referToSomebody(Object holder, Mob mob);

        /** Everybody to whom they refer. */
        public abstract void addTo(Object holder, List<Entity> into);
    }

    /** For a class that lets nobody into its nest, or does not know this one. */
    private static final class Handles extends Fields {

        private final VarHandle[] handles;

        Handles(final VarHandle[] handles) {
            this.handles = handles;
        }

        @Override
        public boolean referToSomebody(final Object holder, final Mob mob) {
            boolean found = false;
            for (final VarHandle handle : this.handles) {
                found |= isSomebody((Object)handle.get(holder), mob);
            }
            return found;
        }

        @Override
        public void addTo(final Object holder, final List<Entity> into) {
            for (final VarHandle handle : this.handles) {
                addKnown((Object)handle.get(holder), into);
            }
        }
    }

    private Links() {
    }

    /** All of them: its own fields, the goals and the memories of a mob. Can contain the same one twice, removed ones and itself. */
    public static void of(final Entity entity, final List<Entity> into) {
        ofFields(entity, into);
        if (entity instanceof final Mob mob) {
            ofGoals(mob.getGoalSelector(), into);
            ofGoals(mob.targetSelector, into);
        }
        if (entity instanceof final LivingEntity living && living.getBrain().weft$isUsed()) {
            ofMemories(living.getBrain(), into);
        }
    }

    private static final weft.Switch FLAT = weft.Switch.of("links.flat", true);

    /** The fields of an entity or a goal that can refer to an entity. Mostly none, and never an empty one. */
    public static Fields[] fields(final Object object) {
        return FIELDS.get(object.getClass());
    }

    /**
     * Whether a mob refers to somebody else who is still there and is not a player: the same as to look at all that {@link #of} finds. Every turn of many mobs ends with this question, and the answer is
     * mostly no.
     */
    public static boolean refersToSomebody(final Mob mob, final List<Entity> scratch) {
        if (!FLAT.on() || !(mob.getGoalSelector().weft$set() instanceof final weft.entity.GoalSet goals) || !(mob.targetSelector.weft$set() instanceof final weft.entity.GoalSet targets)) {
            return somebody(mob, scratch);
        }
        final Object[] inGoals = goals.holders();
        final Object[] inTargets = targets.holders();
        if (inGoals == null || inTargets == null) {
            return somebody(mob, scratch);
        }
        boolean found = false;
        for (final Fields fields : FIELDS.get(mob.getClass())) {
            found |= fields.referToSomebody(mob, mob);
        }
        found = found || isSomebody(inGoals, goals.fields(), mob) || isSomebody(inTargets, targets.fields(), mob);
        if (!found && mob.getBrain().weft$isUsed()) {
            ofMemories(mob.getBrain(), scratch);
            for (int i = 0; i < scratch.size() && !found; ++i) {
                found = isSomebody(scratch.get(i), mob);
            }
            scratch.clear();
        }
        if (weft.Weft.VERIFY) {
            weft.Verify.check("links.flat", found == somebody(mob, scratch), mob::toString);
        }
        return found;
    }

    private static boolean somebody(final Mob mob, final List<Entity> scratch) {
        of(mob, scratch);
        boolean found = false;
        for (int i = 0; i < scratch.size() && !found; ++i) {
            found = isSomebody(scratch.get(i), mob);
        }
        scratch.clear();
        return found;
    }

    private static boolean isSomebody(final Object[] holders, final Fields[] fields, final Mob mob) {
        for (int i = 0; i < holders.length; ++i) {
            if (fields[i].referToSomebody(holders[i], mob)) {
                return true;
            }
        }
        return false;
    }

    /** What a field refers to: an entity, or a reference that has found its entity. One that knows only the id has to ask the level for it, and there is a gate. */
    @Nullable
    public static Entity known(@Nullable final Object field) {
        return field instanceof final Entity entity ? entity : field instanceof final EntityReference<?> reference && reference.weft$known() instanceof final Entity entity ? entity : null;
    }

    /** For {@link Fields}: whether this is somebody else who is still there and is not a player. */
    public static boolean isSomebody(@Nullable final Object other, final Mob mob) {
        final Entity entity = known(other);
        return entity != null && entity != mob && !(entity instanceof Player) && !entity.isRemoved();
    }

    /** What the fields of an entity or a goal refer to. */
    public static void ofFields(final Object object, final List<Entity> into) {
        for (final Fields fields : FIELDS.get(object.getClass())) {
            fields.addTo(object, into);
        }
    }

    /** For {@link Fields}. */
    public static void addKnown(@Nullable final Object field, final List<Entity> into) {
        final Entity other = known(field);
        if (other != null) {
            into.add(other);
        }
    }

    public static void ofGoals(final GoalSelector selector, final List<Entity> into) {
        for (final WrappedGoal goal : selector.weft$set()) {
            ofFields(goal.getGoal(), into);
        }
    }

    /**
     * What the brain remembers. {@code NearestVisibleLivingEntities} is long and mostly not used, its readers call {@link weft.area.Gate#looksAt}. So does whoever reads
     * the list of everybody around, unless a search has just filled it. Lists of players are left out.
     */
    public static void ofMemories(final Brain<?> brain, final List<Entity> into) {
        for (final var memory : brain.weft$memories().entrySet()) {
            final Object value = memory.getValue().value();
            if (value != null && memory.getKey() != MemoryModuleType.NEAREST_LIVING_ENTITIES) {
                ofValue(value, into, 0);
            }
        }
    }

    /** Everybody that a mob sees, as its last look around has found them. */
    public static void ofSeen(final Brain<?> brain, final List<Entity> into) {
        final MemorySlot<?> seen = brain.weft$memories().get(MemoryModuleType.NEAREST_LIVING_ENTITIES);
        if (seen != null && seen.value() instanceof final List<?> entities) {
            for (int i = 0, size = entities.size(); i < size; ++i) {
                into.add((Entity)entities.get(i));
            }
        }
    }

    private static void ofValue(final Object value, final List<Entity> into, final int depth) {
        if (value instanceof final Entity entity) {
            into.add(entity);
        } else if (value instanceof final EntityTracker tracker) {
            into.add(tracker.getEntity());
        } else if (value instanceof final WalkTarget walk) {
            ofValue(walk.getTarget(), into, depth);
        } else if (value instanceof final DamageSource source) {
            if (source.getEntity() != null) into.add(source.getEntity());
            if (source.getDirectEntity() != null) into.add(source.getDirectEntity());
        } else if (depth == 0 && value instanceof final Collection<?> collection) {
            for (final Object element : collection) {
                if (!(element instanceof Entity) || element instanceof Player) {
                    return; // all of one kind
                }
                into.add((Entity)element);
            }
        }
    }

    private static Fields[] fieldsOf(final Class<?> type) {
        final List<Fields> all = new ArrayList<>();
        for (Class<?> current = type; current != null && current != Object.class; current = current.getSuperclass()) {
            final List<Field> fields = new ArrayList<>();
            for (final Field field : current.getDeclaredFields()) {
                if ((field.getModifiers() & (Modifier.STATIC | Modifier.FINAL)) == 0 && canBeEntity(field.getType())) {
                    fields.add(field);
                }
            }
            if (!fields.isEmpty()) {
                all.add(readerOf(current, fields));
            }
        }
        return all.toArray(new Fields[0]);
    }

    private static Fields readerOf(final Class<?> owner, final List<Field> fields) {
        try {
            final MethodHandles.Lookup lookup = MethodHandles.privateLookupIn(owner, MethodHandles.lookup());
            try {
                if (!owner.isHidden()) { // nobody can name it
                    final MethodHandles.Lookup made = lookup.defineHiddenClass(codeOf(owner, fields), true, MethodHandles.Lookup.ClassOption.NESTMATE);
                    return (Fields)made.findConstructor(made.lookupClass(), MethodType.methodType(void.class)).invoke();
                }
            } catch (final Throwable e) {
                LOGGER.debug("The fields of {} are read by handles", owner, e);
            }
            final VarHandle[] handles = new VarHandle[fields.size()];
            for (int i = 0; i < handles.length; ++i) {
                handles[i] = lookup.unreflectVarHandle(fields.get(i));
            }
            return new Handles(handles);
        } catch (final IllegalAccessException e) {
            throw new IllegalStateException("Can not see to whom a " + owner.getName() + " refers", e); // as before: a turn that misses somebody is worse than an error
        }
    }

    /** A class with the two methods of {@link Fields}, each a line for each field. */
    static byte[] codeOf(final Class<?> owner, final List<Field> fields) {
        final ClassDesc links = desc(Links.class);
        final ClassDesc base = desc(Fields.class);
        final ClassDesc holder = desc(owner);
        final ClassDesc mob = desc(Mob.class);
        final ClassDesc list = ConstantDescs.CD_List;
        return ClassFile.of().build(ClassDesc.of(owner.getName() + "$WeftLinks"), builder -> builder
            .withFlags(ClassFile.ACC_FINAL | ClassFile.ACC_SUPER | ClassFile.ACC_SYNTHETIC)
            .withSuperclass(base)
            .withMethodBody(ConstantDescs.INIT_NAME, ConstantDescs.MTD_void, ClassFile.ACC_PUBLIC, code -> code
                .aload(0).invokespecial(base, ConstantDescs.INIT_NAME, ConstantDescs.MTD_void).return_())
            .withMethodBody("referToSomebody", MethodTypeDesc.of(ConstantDescs.CD_boolean, ConstantDescs.CD_Object, mob), ClassFile.ACC_PUBLIC, code -> {
                code.iconst_0().istore(3);
                for (final Field field : fields) {
                    code.iload(3).aload(1).checkcast(holder).getfield(holder, field.getName(), desc(field.getType()))
                        .aload(2).invokestatic(links, "isSomebody", MethodTypeDesc.of(ConstantDescs.CD_boolean, ConstantDescs.CD_Object, mob))
                        .ior().istore(3);
                }
                code.iload(3).ireturn();
            })
            .withMethodBody("addTo", MethodTypeDesc.of(ConstantDescs.CD_void, ConstantDescs.CD_Object, list), ClassFile.ACC_PUBLIC, code -> {
                for (final Field field : fields) {
                    code.aload(1).checkcast(holder).getfield(holder, field.getName(), desc(field.getType()))
                        .aload(2).invokestatic(links, "addKnown", MethodTypeDesc.of(ConstantDescs.CD_void, ConstantDescs.CD_Object, list));
                }
                code.return_();
            }));
    }

    private static ClassDesc desc(final Class<?> type) {
        return type.describeConstable().orElseThrow();
    }

    private static boolean canBeEntity(final Class<?> type) {
        return Entity.class.isAssignableFrom(type) || type == EntityReference.class || type.isInterface() && type.getName().startsWith("net.minecraft.world.entity.");
    }
}
