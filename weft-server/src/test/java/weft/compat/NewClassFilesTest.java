package weft.compat;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.OutputStream;
import java.io.StringWriter;
import java.net.URI;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.Callable;
import javax.tools.FileObject;
import javax.tools.ForwardingJavaFileManager;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileManager;
import javax.tools.JavaFileObject;
import javax.tools.SimpleJavaFileObject;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import weft.lane.PluginClasses;
import weft.lane.PluginWeave;

/** Plugins for 26.3 are compiled for Java 25: what looks into their classes has to read this format, and what comes out has to run as before. */
class NewClassFilesTest {

    /** Stands for a plugin, with what is new since Java 21: code before super(), unnamed variables, an import of a module, a record that is taken apart, a switch over types. */
    private static final String SOURCE = """
        package theirs;

        import module java.base;

        public class Plugin implements Callable<List<Object>> {
            sealed interface Shape permits Circle, Box {}
            record Circle(double radius) implements Shape {}
            record Box(int width, int height) implements Shape {}

            static class Base implements net.minecraft.world.Clearable {
                final String text;
                Base(final String text) { this.text = text; }
                @Override public void clearContent() { net.minecraft.world.Difficulty.byId(1); }
            }

            static class Early extends Base {
                final int size;
                Early(final int size) {
                    if (net.minecraft.world.Difficulty.byId(size).getId() != size) throw new IllegalArgumentException();
                    this.size = size;
                    super("early " + size);
                }
                @Override public void clearContent() { net.minecraft.world.Difficulty.byId(this.size); super.clearContent(); }
            }

            private long counter = 5L;

            static Object area(final Shape shape) {
                return switch (shape) {
                    case Circle(double radius) when radius > 100.0 -> "large";
                    case Circle(double radius) -> radius * 2.0;
                    case Box(int width, _) when width == 0 -> 0;
                    case Box(int width, int height) -> width * height;
                };
            }

            private static String difficulties() {
                final StringBuilder out = new StringBuilder();
                for (int i = 0; i < 4; ++i) out.append(net.minecraft.world.Difficulty.byId(i).getSerializedName()).append(i);
                try { Integer.parseInt("x"); } catch (final NumberFormatException _) { out.append("caught"); }
                return out.toString();
            }

            @Override
            public List<Object> call() throws Exception {
                final Method concat = String.class.getMethod("concat", String.class);
                final Field count = Plugin.class.getDeclaredField("counter");
                final VarHandle handle = MethodHandles.lookup().findVarHandle(Plugin.class, "counter", long.class);
                count.setLong(this, count.getLong(this) + 3L);
                final long before = (long)handle.getAndAdd(this, 7L);
                final Base early = new Early(2);
                early.clearContent();
                final Function<Integer, String> byId = id -> net.minecraft.world.Difficulty.byId(id).name();
                return List.of(area(new Circle(200.0)), area(new Circle(2.0)), area(new Box(0, 3)), area(new Box(4, 3)), difficulties(), concat.invoke("a", "b"), before, this.counter, early.text, byId.apply(3),
                    Plugin.class.getDeclaredFields().length);
            }
        }
        """;

    private static Map<String, byte[]> compiled() throws Exception {
        final JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        final Map<String, ByteArrayOutputStream> written = new TreeMap<>();
        final StringWriter messages = new StringWriter();
        try (StandardJavaFileManager standard = compiler.getStandardFileManager(null, null, null)) {
            final JavaFileManager files = new ForwardingJavaFileManager<>(standard) {
                @Override
                public JavaFileObject getJavaFileForOutput(final Location location, final String name, final JavaFileObject.Kind kind, final FileObject sibling) {
                    return new SimpleJavaFileObject(URI.create("memory:///" + name.replace('.', '/') + kind.extension), kind) {
                        @Override
                        public OutputStream openOutputStream() {
                            return written.computeIfAbsent(name, key -> new ByteArrayOutputStream());
                        }
                    };
                }
            };
            final JavaFileObject source = new SimpleJavaFileObject(URI.create("memory:///theirs/Plugin.java"), JavaFileObject.Kind.SOURCE) {
                @Override
                public CharSequence getCharContent(final boolean ignoreErrors) {
                    return SOURCE;
                }
            };
            final String server = Path.of(net.minecraft.world.Difficulty.class.getProtectionDomain().getCodeSource().getLocation().toURI()).toString();
            final List<String> options = List.of("--release", "25", "-proc:none", "-Xlint:none", "-cp", server + File.pathSeparator + System.getProperty("java.class.path"));
            assertTrue(compiler.getTask(messages, files, null, options, null, List.of(source)).call(), messages::toString);
        }
        final Map<String, byte[]> classes = new TreeMap<>();
        written.forEach((name, bytes) -> classes.put(name, bytes.toByteArray()));
        return classes;
    }

    private static Object run(final Map<String, byte[]> classes) throws Exception {
        final ClassLoader loader = new ClassLoader(NewClassFilesTest.class.getClassLoader()) {
            @Override
            protected Class<?> findClass(final String name) throws ClassNotFoundException {
                final byte[] bytes = classes.get(name);
                if (bytes == null) {
                    throw new ClassNotFoundException(name);
                }
                return this.defineClass(name, bytes, 0, bytes.length); // the machine verifies it
            }
        };
        return ((Callable<?>)loader.loadClass("theirs.Plugin").getDeclaredConstructor().newInstance()).call();
    }

    /** The calls to a class of Weft, by method. */
    private static Map<String, List<String>> calls(final byte[] bytes, final String to) {
        final ClassNode node = new ClassNode();
        new ClassReader(bytes).accept(node, 0);
        assertEquals(Opcodes.V25, node.version & 0xFFFF);
        final Map<String, List<String>> calls = new TreeMap<>();
        for (final MethodNode method : node.methods) {
            for (final AbstractInsnNode at : method.instructions) {
                if (at instanceof final MethodInsnNode call && call.owner.equals(to)) {
                    calls.computeIfAbsent(method.name, key -> new java.util.ArrayList<>()).add(call.name);
                }
            }
        }
        return calls;
    }

    @Test
    void classesOfJava25AreWovenAndRunAsBefore() throws Exception {
        final Map<String, byte[]> classes = compiled();
        assertEquals(6, classes.size(), () -> classes.keySet().toString());
        final Map<String, byte[]> woven = new TreeMap<>();
        classes.forEach((name, bytes) -> woven.put(name, PluginClasses.weave("Theirs", bytes)));

        final byte[] main = woven.get("theirs.Plugin");
        assertEquals(List.of("getDeclaredFields"), calls(main, "weft/compat/OurMembers").get("call"));
        if (weft.area.Areas.ENABLED && PluginClasses.SWITCH.enabled()) {
            final Map<String, List<String>> gates = calls(main, "weft/lane/Api");
            assertEquals(List.of("serverClasses"), gates.get("difficulties"));
            assertEquals(List.of("reflect", "reflect", "handle", "reflect"), gates.get("call"));
            assertEquals(Map.of("clearContent", List.of("extended")), calls(woven.get("theirs.Plugin$Base"), "weft/lane/Api"));
            // only the class above is looked at, so this one asks for everything. Its constructor does not ask, there is no object yet when it begins
            assertEquals(Map.of("clearContent", List.of("serverClasses")), calls(woven.get("theirs.Plugin$Early"), "weft/lane/Api"));
            for (final String untouched : List.of("theirs.Plugin$Box", "theirs.Plugin$Circle", "theirs.Plugin$Shape")) {
                assertSame(classes.get(untouched), woven.get(untouched), untouched);
            }
        } else { // with one thread nobody asks
            for (final byte[] bytes : woven.values()) {
                assertEquals(Map.of(), calls(bytes, "weft/lane/Api"));
            }
        }
        assertEquals(run(classes), run(woven));
    }

    @Test
    void countingReadsThemToo() throws Exception {
        final Map<String, byte[]> classes = compiled();
        final byte[] bytes = classes.get("theirs.Plugin");
        final byte[] counted = PluginWeave.weave("Theirs", bytes);
        assertArrayEquals(bytes, compiled().get("theirs.Plugin"));
        assertEquals(Opcodes.V25, new ClassReader(counted).readShort(6));
        assertNotSame(bytes, PluginClasses.weave("Theirs", counted));
    }
}
