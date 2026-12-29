package weft.skript;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Handle;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.commons.ClassRemapper;
import org.objectweb.asm.commons.Remapper;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.IntInsnNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import weft.compat.ClassSum;
import weft.compat.ClassTemplate;
import weft.skript.compile.Elements;
import weft.skript.compile.Known;
import weft.skript.line.Line;
import weft.skript.line.Releases;

/**
 * For whoever writes the replacements, never used by the server. Checks for releases of Skript that every name the replacements use is there, lets the JVM verify the changed
 * classes, and looks for what the compiler would miss: members that it reads by name, and elements that use local variables without saying so. For a release that a
 * {@link Line} names as read it writes the table, {@code <release>.sums}, if there is no problem.
 *
 * <p>{@code java -cp <server jar>:<libraries> weft.skript.PatchCheck <folder for the tables> <release> <Skript.jar> ...}</p>
 */
public final class PatchCheck {

    private static final String COMPILER = "weft/skript/compile/";

    private PatchCheck() {
    }

    public static void main(final String[] args) throws Exception {
        final Path self = Path.of(PatchCheck.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        final Map<String, byte[]> own = new TreeMap<>();
        try (JarFile server = new JarFile(self.toFile())) {
            for (final JarEntry entry : server.stream().toList()) {
                if (entry.getName().startsWith("weft/skript/") && entry.getName().endsWith(".class")) {
                    own.put(entry.getName().substring(0, entry.getName().length() - 6), server.getInputStream(entry).readAllBytes());
                }
            }
        }
        int problems = 0;
        for (int i = 1; i < args.length; i += 2) {
            final Line line = Releases.of(args[i]);
            if (line == null) {
                throw new IllegalArgumentException("no line for " + args[i]);
            }
            try (JarFile skript = new JarFile(args[i + 1])) {
                problems += check(own, line, args[i], skript, Path.of(args[0]));
            }
        }
        System.exit(problems == 0 ? 0 : 1);
    }

    private static int check(final Map<String, byte[]> own, final Line line, final String release, final JarFile skript, final Path folder) throws IOException {
        // the stand-ins of this line, by the name in Skript, its own first
        final Map<String, List<byte[]>> templates = new TreeMap<>();
        for (final String from : line.folders()) {
            own.forEach((name, bytes) -> {
                if (name.startsWith(from) && name.indexOf('/', from.length()) > 0) {
                    templates.computeIfAbsent(name.substring(from.length()), n -> new ArrayList<>()).add(bytes);
                }
            });
        }
        final TreeSet<String> changed = new TreeSet<>();
        templates.forEach((name, all) -> {
            if (ClassTemplate.changes(all, line.folders())) {
                changed.add(name);
            }
        });
        changed.removeAll(line.leavesOut());
        final TreeSet<String> relied = needed(templates, changed, line.folders());
        relied.addAll(line.paths());
        final List<String> problems = new ArrayList<>();
        final StringBuilder table = new StringBuilder("# Skript ").append(release).append(", made by PatchCheck: sum, + for a class that gets a replacement, name\n");
        for (final String name : relied) {
            final JarEntry entry = skript.getJarEntry(name + ".class");
            if (entry == null) {
                problems.add("no class " + name + (changed.contains(name) ? ", which is changed" : ""));
                continue;
            }
            table.append(ClassSum.of(skript.getInputStream(entry).readAllBytes())).append(changed.contains(name) ? " + " : " - ").append(name).append('\n');
        }
        final Map<String, byte[]> patched = new HashMap<>();
        for (final String name : changed) {
            if (skript.getJarEntry(name + ".class") != null) {
                try {
                    patched.put(name, ClassTemplate.apply(skript.getInputStream(skript.getJarEntry(name + ".class")).readAllBytes(), templates.get(name), line.folders(), line.renamed(release, name)));
                } catch (final IllegalStateException e) {
                    problems.add(e.getMessage());
                }
            }
        }
        problems.addAll(names(skript, relied, templates, patched, line.folders()));
        problems.addAll(verify(skript, patched));
        if (!line.idle().contains(SkriptPatches.COMPILED)) {
            problems.addAll(written(own, line, skript, patched));
            problems.addAll(readByName(own, line, skript, relied));
            problems.addAll(locals(line, skript));
        }
        problems.forEach(System.out::println);
        System.out.println("Skript " + release + ": " + relied.size() + " classes relied on, " + patched.size() + " changed, " + problems.size() + " problems"
            + (line.isRead(release) ? "" : ", no table: line " + line + " does not name it as read"));
        if (line.isRead(release) && problems.isEmpty()) {
            Files.writeString(folder.resolve(release + ".sums"), table);
        }
        return problems.size();
    }

    /** What the code of triggers calls, as far as it stands in the compiler as three constants in a row: class, name, descriptor. The rest shows {@code -Dweft.verify=true}. */
    private static List<String> written(final Map<String, byte[]> own, final Line line, final JarFile skript, final Map<String, byte[]> patched) throws IOException {
        final Map<String, ClassNode> read = new HashMap<>();
        final List<String> problems = new ArrayList<>();
        // the compiler meets no object of a class that this line has taken out, so it writes nothing about it
        final Set<String> not = new TreeSet<>();
        for (final Set<String> all : List.of(Known.CLASSES, Known.BEHIND)) {
            all.forEach(name -> not.add(name.replace('.', '/')));
        }
        not.removeAll(line.paths());
        for (final Map.Entry<String, byte[]> mine : own.entrySet()) {
            if (!mine.getKey().startsWith(COMPILER)) {
                continue;
            }
            final ClassNode node = new ClassNode();
            new ClassReader(mine.getValue()).accept(node, ClassReader.SKIP_FRAMES | ClassReader.SKIP_DEBUG);
            for (final MethodNode method : node.methods) {
                for (final AbstractInsnNode i : method.instructions) {
                    if (!(i instanceof final MethodInsnNode call) || !Set.of("visitMethodInsn", "visitFieldInsn", "invoke").contains(call.name)) {
                        continue;
                    }
                    AbstractInsnNode at = i.getPrevious();
                    final boolean isInterface = at.getOpcode() == Opcodes.ICONST_1;
                    if (call.name.equals("visitMethodInsn")) {
                        at = at.getPrevious();
                    }
                    final String[] names = new String[3];
                    for (int n = 2; n >= 0 && at instanceof final LdcInsnNode constant && constant.cst instanceof final String text; --n) {
                        names[n] = text;
                        at = at.getPrevious();
                    }
                    if (names[0] != null && (names[0].startsWith("ch/njol/") || names[0].startsWith("org/skriptlang/")) && !not.contains(names[0])) {
                        final int kind = at instanceof final IntInsnNode opcode ? opcode.operand : Opcodes.INVOKESTATIC;
                        final List<String> here = new ArrayList<>();
                        check(skript, patched, read, here, "ch/njol/skript/lang/Trigger.weft$code", names[0], names[1], names[2], kind == Opcodes.INVOKESTATIC || kind == Opcodes.GETSTATIC,
                            isInterface, !call.name.equals("visitFieldInsn"));
                        here.forEach(problem -> problems.add("the code of triggers (" + node.name + '.' + method.name + ")" + problem.substring(problem.indexOf(':'))));
                    }
                }
            }
        }
        return problems;
    }

    /** Fields and methods that the compiler asks for by name ({@code Tree.get(x, "name")}) and that no relied-on class has. */
    private static List<String> readByName(final Map<String, byte[]> own, final Line line, final JarFile skript, final Set<String> relied) throws IOException {
        final Set<String> there = new TreeSet<>();
        for (final String name : relied) {
            final ClassNode node = read(skript, Map.of(), new HashMap<>(), name);
            if (node != null) {
                node.fields.forEach(field -> there.add(field.name));
                node.methods.forEach(method -> there.add(method.name));
            }
        }
        there.addAll(line.notAsked());
        for (final Set<String> answered : List.of(line.lacks().keySet(), line.others().keySet())) {
            answered.forEach(name -> there.add(name.substring(name.indexOf('.') + 1)));
        }
        final List<String> problems = new ArrayList<>();
        final Set<String> asked = new TreeSet<>();
        for (final Map.Entry<String, byte[]> mine : own.entrySet()) {
            if (!mine.getKey().startsWith(COMPILER) || mine.getKey().equals(COMPILER + "Sidebar")) { // that one asks an addon
                continue;
            }
            final ClassNode node = new ClassNode();
            new ClassReader(mine.getValue()).accept(node, ClassReader.SKIP_FRAMES);
            for (final MethodNode method : node.methods) {
                String last = null;
                for (final AbstractInsnNode i : method.instructions) {
                    if (i instanceof final LdcInsnNode constant && constant.cst instanceof final String text && text.matches("\\w+")) {
                        last = text;
                    } else if (i instanceof final MethodInsnNode call && call.owner.equals(COMPILER + "Tree") && Set.of("get", "is", "call").contains(call.name) && last != null) {
                        if (!last.startsWith("weft$") && !there.contains(last) && asked.add(last)) {
                            problems.add("the compiler asks for " + last + ", which no class has: " + node.name + '.' + method.name);
                        }
                    }
                }
            }
        }
        return problems;
    }

    /** What may use local variables without an element of its own in the tree: all of it must be known to {@link Elements}. */
    private static List<String> locals(final Line line, final JarFile skript) throws IOException {
        final String variables = "ch/njol/skript/variables/";
        final Set<String> not = Set.of("ch/njol/skript/lang/Variable", "ch/njol/skript/lang/Trigger", "ch/njol/skript/lang/function/ScriptFunction", "ch/njol/skript/util/AsyncEffect");
        final Map<String, ClassNode> read = new HashMap<>();
        final List<String> problems = new ArrayList<>();
        for (final JarEntry entry : skript.stream().toList()) {
            final String file = entry.getName();
            if (!file.endsWith(".class") || !file.startsWith("ch/njol/skript/") && !file.startsWith("org/skriptlang/") || file.startsWith(variables) || file.startsWith("ch/njol/skript/command/")
                // since 2.17: it works before the trigger, and those of its parts that a trigger asks are named by the line
                || file.startsWith("org/skriptlang/skript/bukkit/command/custom/") || file.startsWith("ch/njol/skript/structures/") || file.startsWith("ch/njol/skript/test/")) {
                continue;
            }
            final String name = file.substring(0, file.length() - 6);
            final String outer = name.contains("$") ? name.substring(0, name.indexOf('$')) : name;
            final ClassNode node = read(skript, Map.of(), read, name);
            boolean uses = false;
            for (final MethodNode method : node.methods) {
                for (final AbstractInsnNode i : method.instructions) {
                    uses |= i instanceof final MethodInsnNode call && call.owner.equals(variables + "Variables") && call.desc.contains("Lorg/bukkit/event/Event;");
                }
            }
            if (uses && !not.contains(outer) && !Elements.usesLocals(outer.replace('/', '.'), line) && !problems.contains("uses local variables, and the compiler does not know: " + outer)) {
                problems.add("uses local variables, and the compiler does not know: " + outer);
            }
        }
        return problems;
    }

    /** The changed classes and all stand-ins that they name, directly or not. */
    private static TreeSet<String> needed(final Map<String, List<byte[]>> templates, final Set<String> changed, final List<String> folders) {
        final String mark = "stand-in:";
        final TreeSet<String> found = new TreeSet<>();
        final List<String> todo = new ArrayList<>(changed);
        while (!todo.isEmpty()) {
            final String name = todo.remove(todo.size() - 1);
            if (templates.containsKey(name) && found.add(name)) {
                final List<byte[]> all = changed.contains(name) ? templates.get(name) : templates.get(name).subList(0, 1);
                ClassTemplate.merged(all, other -> {
                    final String original = ClassTemplate.original(other, folders);
                    return original.equals(other) ? other : mark + original;
                }, Map.of()).accept(new ClassRemapper(new ClassNode(), new Remapper() {
                    @Override
                    public String map(final String other) {
                        if (other.startsWith(mark)) {
                            todo.add(other.substring(mark.length()));
                        }
                        return other;
                    }
                }));
            }
        }
        return found;
    }

    private static ClassNode read(final JarFile jar, final Map<String, byte[]> patched, final Map<String, ClassNode> read, final String name) throws IOException {
        ClassNode node = read.get(name);
        if (node == null) {
            byte[] bytes = patched.get(name);
            if (bytes == null) {
                final JarEntry entry = jar.getJarEntry(name + ".class");
                if (entry == null) {
                    return null;
                }
                bytes = jar.getInputStream(entry).readAllBytes();
            }
            node = new ClassNode();
            new ClassReader(bytes).accept(node, ClassReader.SKIP_FRAMES);
            read.put(name, node);
        }
        return node;
    }

    private static List<String> names(final JarFile jar, final Set<String> relied, final Map<String, List<byte[]>> templates, final Map<String, byte[]> patched, final List<String> folders) throws IOException {
        final Map<String, ClassNode> read = new HashMap<>();
        final List<String> problems = new ArrayList<>();
        for (final String name : patched.keySet()) {
            final ClassNode node = read(jar, patched, read, name);
            for (final MethodNode method : node.methods) {
                if ((method.access & Opcodes.ACC_NATIVE) != 0) {
                    problems.add(name + '.' + method.name + " is native");
                }
                for (AbstractInsnNode i = method.instructions.getFirst(); i != null; i = i.getNext()) {
                    if (i instanceof final MethodInsnNode call) {
                        check(jar, patched, read, problems, name + '.' + method.name, call.owner, call.name, call.desc, call.getOpcode() == Opcodes.INVOKESTATIC, call.itf, true);
                    } else if (i instanceof final FieldInsnNode field) {
                        check(jar, patched, read, problems, name + '.' + method.name, field.owner, field.name, field.desc, field.getOpcode() == Opcodes.GETSTATIC || field.getOpcode() == Opcodes.PUTSTATIC, false, false);
                    } else if (i instanceof final InvokeDynamicInsnNode dynamic) {
                        for (final Object argument : dynamic.bsmArgs) {
                            if (argument instanceof final Handle handle) {
                                check(jar, patched, read, problems, name + '.' + method.name, handle.getOwner(), handle.getName(), handle.getDesc(), handle.getTag() == Opcodes.H_INVOKESTATIC, handle.isInterface(), true);
                            }
                        }
                    }
                }
            }
        }
        // what the stand-ins say must be true as a whole: kind, parent class
        for (final Map.Entry<String, List<byte[]>> template : templates.entrySet()) {
            if (!relied.contains(template.getKey())) {
                continue;
            }
            final ClassNode mine = new ClassNode();
            new ClassReader(template.getValue().get(0)).accept(new ClassRemapper(mine, new Remapper() {
                @Override
                public String map(final String name) {
                    return ClassTemplate.original(name, folders);
                }
            }), ClassReader.SKIP_CODE);
            final ClassNode theirs = read(jar, patched, read, template.getKey());
            if (theirs == null) {
                continue;
            }
            if ((mine.access & Opcodes.ACC_INTERFACE) != (theirs.access & Opcodes.ACC_INTERFACE)) {
                problems.add(template.getKey() + ": class or interface");
            }
            if (!mine.superName.equals("java/lang/Object") && !mine.superName.equals(theirs.superName)) {
                problems.add(template.getKey() + ": parent is " + theirs.superName);
            }
            for (final String parent : mine.interfaces) {
                if (!theirs.interfaces.contains(parent)) {
                    problems.add(template.getKey() + ": is no " + parent);
                }
            }
        }
        return problems;
    }

    private static void check(final JarFile jar, final Map<String, byte[]> patched, final Map<String, ClassNode> read, final List<String> problems, final String where,
                              final String owner, final String name, final String descriptor, final boolean isStatic, final boolean isInterface, final boolean isMethod) throws IOException {
        if (owner.startsWith("[")) {
            return;
        }
        final ClassNode first = read(jar, patched, read, owner);
        if (first == null) {
            if (owner.startsWith("ch/njol/") || owner.startsWith("org/skriptlang/") || owner.startsWith("weft/skript/code")) {
                problems.add(where + ": no class " + owner);
            }
            return;
        }
        if (isMethod && isInterface != ((first.access & Opcodes.ACC_INTERFACE) != 0)) {
            problems.add(where + ": " + owner + " class or interface");
        }
        final List<String> todo = new ArrayList<>(List.of(owner));
        for (int i = 0; i < todo.size(); ++i) {
            final ClassNode node = read(jar, patched, read, todo.get(i));
            if (node == null) {
                // goes on outside of Skript; the JVM has the last word
                if (!todo.get(i).equals("java/lang/Object")) {
                    return;
                }
                if (isMethod && (name.equals("getClass") || name.equals("equals") || name.equals("hashCode") || name.equals("toString") || name.equals("<init>"))) {
                    return;
                }
                continue;
            }
            if (isMethod) {
                for (final MethodNode method : node.methods) {
                    if (method.name.equals(name) && method.desc.equals(descriptor)) {
                        access(problems, where, node.name, name, method.access);
                        if (((method.access & Opcodes.ACC_STATIC) != 0) != isStatic) {
                            problems.add(where + ": static or not, " + owner + '.' + name);
                        }
                        return;
                    }
                }
            } else {
                for (final FieldNode field : node.fields) {
                    if (field.name.equals(name) && field.desc.equals(descriptor)) {
                        access(problems, where, node.name, name, field.access);
                        if (((field.access & Opcodes.ACC_STATIC) != 0) != isStatic) {
                            problems.add(where + ": static or not, " + owner + '.' + name);
                        }
                        return;
                    }
                }
            }
            if (node.superName != null) {
                todo.add(node.superName);
            }
            todo.addAll(node.interfaces);
        }
        problems.add(where + ": no member " + owner + '.' + name + ' ' + descriptor);
    }

    private static void access(final List<String> problems, final String where, final String owner, final String name, final int access) {
        final String from = where.substring(0, where.indexOf('.'));
        final String nest = from.contains("$") ? from.substring(0, from.indexOf('$')) : from;
        final boolean same = owner.equals(nest) || owner.startsWith(nest + '$');
        final boolean samePackage = owner.substring(0, owner.lastIndexOf('/')).equals(from.substring(0, from.lastIndexOf('/')));
        if (!same && ((access & Opcodes.ACC_PRIVATE) != 0 || (access & Opcodes.ACC_PUBLIC) == 0 && !samePackage && where.contains("weft$"))) {
            problems.add(where + ": may not use " + owner + '.' + name);
        }
    }

    private static List<String> verify(final JarFile jar, final Map<String, byte[]> patched) {
        final List<String> problems = new ArrayList<>();
        final ClassLoader loader = new ClassLoader(PatchCheck.class.getClassLoader()) {
            @Override
            protected Class<?> findClass(final String name) throws ClassNotFoundException {
                final String path = name.replace('.', '/');
                byte[] bytes = patched.get(path);
                if (bytes == null) {
                    final JarEntry entry = jar.getJarEntry(path + ".class");
                    if (entry == null) {
                        throw new ClassNotFoundException(name);
                    }
                    try {
                        bytes = jar.getInputStream(entry).readAllBytes();
                    } catch (final IOException e) {
                        throw new ClassNotFoundException(name, e);
                    }
                }
                return this.defineClass(name, bytes, 0, bytes.length);
            }
        };
        for (final String name : patched.keySet()) {
            try {
                // asking for the methods links the class, and linking verifies it
                Class.forName(name.replace('/', '.'), false, loader).getDeclaredMethods();
            } catch (final ReflectiveOperationException | LinkageError e) {
                problems.add(name + ": " + e);
            }
        }
        return problems;
    }
}
