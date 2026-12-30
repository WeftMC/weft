package weft.entity;

import java.util.Arrays;
import java.util.function.BooleanSupplier;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ambient.Bat;
import net.minecraft.world.entity.animal.allay.Allay;
import net.minecraft.world.entity.animal.bee.Bee;
import net.minecraft.world.entity.animal.happyghast.HappyGhast;
import net.minecraft.world.entity.animal.parrot.Parrot;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Ghast;
import net.minecraft.world.entity.monster.Phantom;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import weft.Verify;
import weft.Weft;

/**
 * What a fast path has to know about a class before it may skip a virtual call: plugins subclass server classes and
 * override their methods. {@code false} always means "use the original path". Entities keep theirs in
 * {@link Entity#weft$classInfo}.
 *
 * @param serverClass    the class is part of the server, see {@link #isVanilla}
 * @param plainDistance  {@code distanceToSqr(double, double, double)} is the one in {@link Entity}
 * @param plainPlayer    {@code plainDistance}, and {@code getVisibilityPercent} is the one in {@link LivingEntity}
 * @param plainInside    {@code onInsideBlock} is the one in {@link Entity}
 * @param pushable       {@code isCollidable} may be true: for living entities, boats and minecarts, not for bats and armor stands
 * @param plainMove      see {@link Rest#hasPlainMove}
 * @param plainTravel    see {@link Rest#hasPlainTravel}
 * @param fallsHard      {@code checkFallDamage} is not one that does nothing: it only counts how far a bat or a ghast has sunk
 * @param standsOnFluids {@code canStandOnFluid} is not the one in {@link LivingEntity}, which says no
 */
public record ClassInfo(boolean serverClass, boolean plainDistance, boolean plainPlayer, boolean plainInside, boolean pushable, boolean plainMove, boolean plainTravel,
                        boolean fallsHard, boolean standsOnFluids) {

    private static final ClassValue<ClassInfo> CACHE = new ClassValue<>() {
        @Override
        protected ClassInfo computeValue(final Class<?> type) {
            final boolean plainDistance = declaredBy(type, Entity.class, "distanceToSqr", double.class, double.class, double.class);
            return new ClassInfo(
                isVanilla(type),
                plainDistance,
                plainDistance && declaredBy(type, LivingEntity.class, "getVisibilityPercent", ServerLevel.class, Entity.class),
                declaredBy(type, Entity.class, "onInsideBlock", BlockState.class, BooleanSupplier.class),
                Stream.of(Entity.class, Bat.class, ArmorStand.class).noneMatch(never -> declaredBy(type, never, "isCollidable", boolean.class)),
                Rest.hasPlainMove(type),
                Rest.hasPlainTravel(type),
                Stream.of(Bat.class, Bee.class, Allay.class, Parrot.class, HappyGhast.class, Ghast.class, Phantom.class)
                    .noneMatch(never -> declaredBy(type, never, "checkFallDamage", boolean.class, BlockState.class, BlockPos.class)),
                LivingEntity.class.isAssignableFrom(type) && !declaredBy(type, LivingEntity.class, "canStandOnFluid", FluidState.class)
            );
        }
    };

    /** Any class, not only entities. Computed once per class. */
    public static ClassInfo of(final Class<?> type) {
        return CACHE.get(type);
    }

    /** Whether the class (also a lambda or an anonymous class) was loaded together with the server, not by a plugin. */
    public static boolean isVanilla(final Class<?> type) {
        return type.getClassLoader() == ClassInfo.class.getClassLoader();
    }

    /**
     * Whether calling {@code method(args)} on an instance of {@code type} runs the implementation in {@code owner}, a
     * superclass of {@code type} or {@code type} itself. Interface default methods are not found and give {@code false}.
     *
     * <p>This is reflection: ask once per class and keep the answer, in a {@link ClassValue} as here.</p>
     */
    public static boolean declaredBy(final Class<?> type, final Class<?> owner, final String method, final Class<?>... args) {
        if (Weft.VERIFY) {
            Verify.check("classinfo.method", declares(owner, method, args), () -> owner.getName() + " has no " + method + Arrays.toString(args));
        }
        for (Class<?> current = type; current != null; current = current.getSuperclass()) {
            try {
                current.getDeclaredMethod(method, args);
                return current == owner;
            } catch (final NoSuchMethodException ignored) {
                // inherited, look further up
            } catch (final LinkageError missingClass) {
                return false; // a plugin class that mentions a class which is not installed
            }
        }
        return false;
    }

    /** Whether there still is such a method: after an update of the game the name or an argument can be another one, and the answer would always be no. */
    private static boolean declares(final Class<?> owner, final String method, final Class<?>... args) {
        try {
            owner.getDeclaredMethod(method, args);
            return true;
        } catch (final NoSuchMethodException | LinkageError e) {
            return false;
        }
    }
}
