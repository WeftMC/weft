package weft.compat;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.UnaryOperator;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Handle;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.commons.ClassRemapper;
import org.objectweb.asm.commons.Remapper;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.MethodNode;

/**
 * Puts methods of a template into a class of a plugin.
 *
 * <p>The server cannot name the classes of a plugin. So the methods are written against stand-ins that have the same
 * names below a package of ours: {@code weft.skript.code.ch.njol.X} stands for {@code ch.njol.X}. A stand-in is never
 * loaded; only its class file is read, and the package is cut off from every name in it. Members without annotation say
 * what the class of the plugin has already.</p>
 *
 * <p>If releases of the plugin differ, there can be several packages of stand-ins, one for what all of them share and others for what some have instead. For a class
 * that is in more than one, the members with annotation are put together: the more special one counts if both have it, and {@link Leave} takes one away.</p>
 */
public final class ClassTemplate {

    /** Takes the place of the plugin's method, which stays callable under its name with "weft$" in front. */
    @Retention(RetentionPolicy.CLASS)
    @Target(ElementType.METHOD)
    public @interface Replace {
    }

    /** Is added to the class of the plugin. */
    @Retention(RetentionPolicy.CLASS)
    @Target({ElementType.METHOD, ElementType.FIELD})
    public @interface Add {
    }

    /** In a more special stand-in: what the common one has under this name does not get into the class. At the class: nothing of the common one does. */
    @Retention(RetentionPolicy.CLASS)
    @Target({ElementType.TYPE, ElementType.METHOD, ElementType.FIELD})
    public @interface Leave {
    }

    private static final String LEAVE = Type.getDescriptor(Leave.class);
    private static final String REPLACE = Type.getDescriptor(Replace.class);
    private static final String ADD = Type.getDescriptor(Add.class);
    public static final String PREFIX = "weft$";
    private static final String LAMBDA = "weft$$";

    private ClassTemplate() {
    }

    /**
     * @param prefix  the package of the stand-ins, with slashes and one at the end
     * @param renamed methods of this class that have another name in this version of the plugin, by the name in the template
     * @return the class file of the plugin with the methods of the template
     */
    public static byte[] apply(final byte[] pluginClass, final byte[] template, final String prefix, final Map<String, String> renamed) {
        return apply(pluginClass, List.of(template), List.of(prefix), renamed);
    }

    /**
     * The same with several stand-ins of one class.
     *
     * @param templates the most special first
     * @param prefixes  all packages of stand-ins
     */
    public static byte[] apply(final byte[] pluginClass, final List<byte[]> templates, final List<String> prefixes, final Map<String, String> renamed) {
        final ClassNode from = merged(templates, name -> original(name, prefixes), renamed);
        final ClassNode to = new ClassNode();
        new ClassReader(pluginClass).accept(to, 0);
        if (!to.name.equals(from.name)) {
            throw new IllegalStateException(from.name + " is not " + to.name);
        }

        final Set<String> addedFields = new HashSet<>();
        for (final FieldNode field : from.fields) {
            if (has(field.invisibleAnnotations, ADD)) {
                field.invisibleAnnotations = null;
                field.access |= Opcodes.ACC_SYNTHETIC;
                to.fields.add(field);
                addedFields.add(field.name);
            }
        }
        for (final MethodNode method : from.methods) {
            final boolean replaces = has(method.invisibleAnnotations, REPLACE);
            if (replaces) {
                final MethodNode original = find(to, method.name, method.desc);
                if (original == null) {
                    throw new IllegalStateException("no method " + to.name + '.' + method.name + method.desc);
                }
                method.access = original.access;
                method.signature = original.signature;
                method.exceptions = original.exceptions;
                method.visibleAnnotations = original.visibleAnnotations;
                method.visibleParameterAnnotations = original.visibleParameterAnnotations;
                method.invisibleAnnotations = null;
                method.invisibleParameterAnnotations = null;
                original.name = PREFIX + original.name;
                original.visibleAnnotations = null;
                // not visible to subclasses, or one that overrides the method would be found under this name as well
                original.access = original.access & ~(Opcodes.ACC_PUBLIC | Opcodes.ACC_PROTECTED) | Opcodes.ACC_PRIVATE | Opcodes.ACC_SYNTHETIC;
                to.methods.add(method);
            } else if (has(method.invisibleAnnotations, ADD) || method.name.startsWith(LAMBDA)) {
                if (find(to, method.name, method.desc) != null) {
                    throw new IllegalStateException("already there: " + to.name + '.' + method.name + method.desc);
                }
                method.invisibleAnnotations = null;
                method.access |= Opcodes.ACC_SYNTHETIC;
                to.methods.add(method);
            } else if (method.name.equals("<clinit>")) {
                initialise(to, method, addedFields);
            }
        }
        final ClassWriter writer = new ClassWriter(0);
        to.accept(writer);
        return writer.toByteArray();
    }

    /** Whether something gets into the class. */
    public static boolean changes(final List<byte[]> templates, final List<String> prefixes) {
        final ClassNode all = merged(templates, name -> original(name, prefixes), Map.of());
        return all.fields.stream().anyMatch(field -> has(field.invisibleAnnotations, ADD))
            || all.methods.stream().anyMatch(method -> has(method.invisibleAnnotations, ADD) || has(method.invisibleAnnotations, REPLACE));
    }

    /** What the most special stand-in says, and of the others the members with annotation that it does not have. */
    public static ClassNode merged(final List<byte[]> templates, final UnaryOperator<String> names, final Map<String, String> renamed) {
        final ClassNode out = read(templates.get(0), names, renamed, templates.size() == 1 ? LAMBDA : LAMBDA + "0$");
        for (int i = 1; i < templates.size() && !has(out.invisibleAnnotations, LEAVE); ++i) {
            final ClassNode next = read(templates.get(i), names, renamed, LAMBDA + i + '$');
            if (!next.name.equals(out.name)) {
                throw new IllegalStateException(next.name + " is not " + out.name);
            }
            final Set<String> taken = new HashSet<>();
            out.fields.stream().filter(field -> isMarked(field.invisibleAnnotations)).forEach(field -> taken.add(field.name));
            out.methods.stream().filter(method -> isMarked(method.invisibleAnnotations)).forEach(method -> taken.add(method.name + method.desc));
            next.fields.stream().filter(field -> isMarked(field.invisibleAnnotations) && !taken.contains(field.name)).forEach(out.fields::add);
            next.methods.stream().filter(method -> isMarked(method.invisibleAnnotations) && !taken.contains(method.name + method.desc)
                || method.name.startsWith(LAMBDA) || method.name.equals("<clinit>")).forEach(out.methods::add);
            out.invisibleAnnotations = next.invisibleAnnotations;
        }
        if (templates.size() > 1) {
            // those of methods that are not taken may name what is not there
            final Set<String> named = new HashSet<>();
            final List<MethodNode> todo = new ArrayList<>(out.methods);
            todo.removeIf(method -> method.name.startsWith(LAMBDA));
            while (!todo.isEmpty()) {
                for (final AbstractInsnNode instruction : todo.remove(todo.size() - 1).instructions) {
                    if (instruction instanceof final InvokeDynamicInsnNode dynamic) {
                        for (final Object argument : dynamic.bsmArgs) {
                            if (argument instanceof final Handle handle && handle.getOwner().equals(out.name) && handle.getName().startsWith(LAMBDA) && named.add(handle.getName())) {
                                out.methods.stream().filter(method -> method.name.equals(handle.getName())).forEach(todo::add);
                            }
                        }
                    }
                }
            }
            out.methods.removeIf(method -> method.name.startsWith(LAMBDA) && !named.contains(method.name));
        }
        return out;
    }

    private static ClassNode read(final byte[] template, final UnaryOperator<String> names, final Map<String, String> renamed, final String lambda) {
        final ClassNode from = new ClassNode();
        final ClassReader reader = new ClassReader(template);
        final String self = reader.getClassName();
        final Set<String> lambdas = new HashSet<>();
        reader.accept(new ClassVisitor(Opcodes.ASM9) {
            @Override
            public MethodVisitor visitMethod(final int access, final String name, final String descriptor, final String signature, final String[] exceptions) {
                if ((access & Opcodes.ACC_SYNTHETIC) != 0 && name.startsWith("lambda$")) {
                    lambdas.add(name);
                }
                return null;
            }
        }, ClassReader.SKIP_CODE);
        reader.accept(new ClassRemapper(from, new Remapper() {
            @Override
            public String map(final String name) {
                return names.apply(name);
            }

            @Override
            public String mapMethodName(final String owner, final String name, final String descriptor) {
                if (!owner.equals(self)) {
                    return name;
                }
                if (lambdas.contains(name)) {
                    return lambda + name;
                }
                final boolean original = name.startsWith(PREFIX);
                final String other = renamed.get(original ? name.substring(PREFIX.length()) : name);
                return other == null ? name : original ? PREFIX + other : other;
            }
        }), ClassReader.SKIP_DEBUG);
        return from;
    }

    private static boolean isMarked(final List<AnnotationNode> annotations) {
        return has(annotations, REPLACE) || has(annotations, ADD) || has(annotations, LEAVE);
    }

    /** The class of the plugin that a name stands for, or the name itself. */
    public static String original(final String name, final List<String> prefixes) {
        for (final String prefix : prefixes) {
            if (name.startsWith(prefix)) {
                return name.substring(prefix.length());
            }
        }
        return name;
    }

    /** The values of the added static fields are set first of all. Straight code only, so there are no frames to move. */
    private static void initialise(final ClassNode to, final MethodNode method, final Set<String> addedFields) {
        final InsnList code = new InsnList();
        for (AbstractInsnNode next, instruction = method.instructions.getFirst(); instruction != null; instruction = next) {
            next = instruction.getNext();
            final int opcode = instruction.getOpcode();
            if (opcode == Opcodes.RETURN && next == null) {
                break;
            }
            if (opcode < 0 || opcode >= Opcodes.IFEQ && opcode <= Opcodes.RETURN || opcode == Opcodes.IFNULL || opcode == Opcodes.IFNONNULL
                || instruction instanceof final FieldInsnNode field && opcode == Opcodes.PUTSTATIC && !(field.owner.equals(to.name) && addedFields.contains(field.name))) {
                throw new IllegalStateException("the template of " + to.name + " may only set added fields, with straight code");
            }
            method.instructions.remove(instruction);
            code.add(instruction);
        }
        MethodNode target = find(to, "<clinit>", "()V");
        if (target == null) {
            target = new MethodNode(Opcodes.ACC_STATIC, "<clinit>", "()V", null, null);
            target.instructions.add(new org.objectweb.asm.tree.InsnNode(Opcodes.RETURN));
            to.methods.add(target);
        }
        target.instructions.insert(code);
        target.maxStack = Math.max(target.maxStack, method.maxStack);
        target.maxLocals = Math.max(target.maxLocals, method.maxLocals);
    }

    private static MethodNode find(final ClassNode in, final String name, final String descriptor) {
        for (final MethodNode method : in.methods) {
            if (method.name.equals(name) && method.desc.equals(descriptor)) {
                return method;
            }
        }
        return null;
    }

    private static boolean has(final List<AnnotationNode> annotations, final String descriptor) {
        if (annotations != null) {
            for (final AnnotationNode annotation : annotations) {
                if (annotation.desc.equals(descriptor)) {
                    return true;
                }
            }
        }
        return false;
    }
}
