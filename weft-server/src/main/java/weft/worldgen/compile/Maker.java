package weft.worldgen.compile;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;

/** Writes the class of one world: a {@link Filler} with the calculations of a {@link Program}. */
final class Maker implements Opcodes {
    static final String FILLER = Code.PACKAGE + "Filler";
    final String name = Code.PACKAGE + "Generated";
    final Program program;
    final Grid grid;
    final Plan plan;
    private final ClassWriter to = new ClassWriter(ClassWriter.COMPUTE_FRAMES | ClassWriter.COMPUTE_MAXS) {
        @Override
        protected String getCommonSuperClass(final String a, final String b) {
            return "java/lang/Object";
        }
    };
    private final Code.Names names = new Code.Names();
    // constants
    private final List<Object> data = new ArrayList<>();
    private final List<String> types = new ArrayList<>();
    private final Map<Object, Integer> numbers = new IdentityHashMap<>();
    /** Values that depend on the column alone, at the corners of 4x4 columns: kept in a row per column. */
    private final Map<Node, Integer> row = new LinkedHashMap<>();
    private final Map<Node, double[][]> tables = new IdentityHashMap<>();
    private final Map<Node, String> places = new IdentityHashMap<>();
    private final Map<SplineData, String> splines = new IdentityHashMap<>();
    int arrays; // of 64 numbers that columns need
    int masks = 1;
    int tests;

    Maker(final Program program, final Grid grid, final Plan plan) {
        this.program = program;
        this.grid = grid;
        this.plan = plan;
    }

    MethodVisitor method(final int access, final String name, final String descriptor) {
        final MethodVisitor method = this.to.visitMethod(access, name, descriptor, null, null);
        method.visitCode();
        return method;
    }

    static void end(final MethodVisitor method) {
        method.visitMaxs(0, 0);
        method.visitEnd();
    }

    String name(final String what) {
        return this.names.of(what);
    }

    /** Puts an object on the stack that is a constant for the JIT compiler. */
    void constant(final MethodVisitor to, final Object value, final Class<?> type) {
        Integer number = this.numbers.get(value);
        if (number == null) {
            number = this.data.size();
            this.data.add(value);
            this.types.add(Type.getDescriptor(type));
            this.numbers.put(value, number);
        }
        to.visitFieldInsn(GETSTATIC, this.name, "C" + number, this.types.get(number));
    }

    private final Map<Node, Object> made = new IdentityHashMap<>();

    /** Tables for a node are kept once. */
    Object shared(final Node node, final Object tables) {
        final Object known = this.made.putIfAbsent(node, tables);
        return known == null ? tables : known;
    }

    // ---- columns of 4x4 blocks

    /** Whether the node is worth a place in the row of its column. */
    static boolean heavy(final Node node) {
        return switch (node.op) {
            case NOISE, BLENDED, ISLANDS, SPLINE, OPAQUE, WEIRD, OLD_ALPHA, OLD_OFFSET -> true;
            default -> {
                for (final Node input : node.in) {
                    if (heavy(input)) {
                        yield true;
                    }
                }
                yield false;
            }
        };
    }

    /** Position of a value in the row of its column. */
    int row(final Node node) {
        return this.row.computeIfAbsent(node, key -> this.row.size());
    }

    /** The values of a function of the height alone at the corners, in pieces of 64. */
    double[][] table(final Node node) {
        return this.tables.computeIfAbsent(node, key -> {
            final double[][] table = new double[this.grid.parts()][64];
            for (int i = 0; i < this.grid.cornersY(); ++i) {
                final int y = this.grid.cornerHeight(i);
                table[i >> 6][i & 63] = Eval.at(node, 0, y, 0, 0, y, 0);
            }
            return table;
        });
    }

    /** Heights of the corners in one piece. */
    double[] heights(final Node y, final int part) {
        return java.util.Arrays.copyOf(this.table(y)[part], Math.min(64, this.grid.cornersY() - part * 64));
    }

    // ---- splines

    /** The name of a static method that calculates a spline from its coordinates, all of them floats. */
    String spline(final SplineData spline, final int coordinates) {
        final String known = this.splines.get(spline);
        if (known != null) {
            return known;
        }
        final String name = this.name("spline");
        this.splines.put(spline, name);
        final String descriptor = "(" + "F".repeat(coordinates) + ")F";
        final int count = spline.locations.length;
        for (int i = 0; i < count; ++i) {
            if (spline.children[i] != null) {
                this.spline(spline.children[i], coordinates);
            }
        }
        final MethodVisitor to = this.method(ACC_STATIC | ACC_PRIVATE, name, descriptor);
        this.piece(to, spline, coordinates, descriptor, 0, count);
        end(to);
        return name;
    }

    /** Looks for the piece between {@code from - 1} and {@code to} by halves. */
    private void piece(final MethodVisitor to, final SplineData s, final int coordinates, final String descriptor, final int from, final int until) {
        if (from == until) {
            this.piece(to, s, coordinates, descriptor, from - 1);
            return;
        }
        final int mid = from + until >>> 1;
        final Label below = new Label();
        to.visitVarInsn(FLOAD, s.coordinate);
        to.visitLdcInsn(s.locations[mid]);
        to.visitInsn(FCMPG); // no number is not below
        to.visitJumpInsn(IFLT, below);
        this.piece(to, s, coordinates, descriptor, mid + 1, until);
        to.visitLabel(below);
        this.piece(to, s, coordinates, descriptor, from, mid);
    }

    private void piece(final MethodVisitor to, final SplineData s, final int coordinates, final String descriptor, final int i) {
        final int last = s.locations.length - 1;
        if (i < 0 || i == last) {
            final int end = Math.max(i, 0);
            this.value(to, s, coordinates, descriptor, end);
            if (s.derivatives[end] != 0.0F) {
                to.visitLdcInsn(s.derivatives[end]);
                to.visitVarInsn(FLOAD, s.coordinate);
                to.visitLdcInsn(s.locations[end]);
                to.visitInsn(FSUB);
                to.visitInsn(FMUL);
                to.visitInsn(FADD);
            }
            to.visitInsn(FRETURN);
            return;
        }
        final float from = s.locations[i];
        final float until = s.locations[i + 1];
        to.visitVarInsn(FLOAD, s.coordinate);
        to.visitLdcInsn(from);
        to.visitInsn(FSUB);
        to.visitLdcInsn(until - from);
        to.visitInsn(FDIV);
        this.value(to, s, coordinates, descriptor, i);
        this.value(to, s, coordinates, descriptor, i + 1);
        to.visitLdcInsn(s.derivatives[i] * (until - from));
        to.visitLdcInsn(-s.derivatives[i + 1] * (until - from));
        to.visitMethodInsn(INVOKESTATIC, Code.PACKAGE + "Support", "bend", "(FFFFF)F", false);
        to.visitInsn(FRETURN);
    }

    private void value(final MethodVisitor to, final SplineData s, final int coordinates, final String descriptor, final int i) {
        if (s.children[i] == null) {
            to.visitLdcInsn(s.constants[i]);
        } else {
            for (int j = 0; j < coordinates; ++j) {
                to.visitVarInsn(FLOAD, j);
            }
            to.visitMethodInsn(INVOKESTATIC, this.name, this.splines.get(s.children[i]), descriptor, false);
        }
    }

    // ---- any place

    /** Code for one place: the position is in the locals 1, 2, 3. */
    private class Place extends Code {
        private final boolean raw; // inside of a flat cache that is asked beyond the chunk

        Place(final MethodVisitor to, final boolean raw, final int firstLocal) {
            super(Maker.this, to, firstLocal);
            this.raw = raw;
        }

        @Override
        boolean leaf(final Node node) {
            return node.op == Node.Op.FLAT;
        }

        @Override
        void load(final Node node) {
            this.to.visitVarInsn(ALOAD, 0);
            this.to.visitVarInsn(ILOAD, 1);
            this.to.visitVarInsn(ILOAD, 2);
            this.to.visitVarInsn(ILOAD, 3);
            this.to.visitMethodInsn(INVOKEVIRTUAL, Maker.this.name, Maker.this.flat(node), "(III)D", false);
        }

        @Override
        void position(final Node node) {
            if (node.a == 1.0 && !this.raw) {
                throw new IllegalStateException(node.toString());
            }
            this.to.visitVarInsn(ILOAD, node.op == Node.Op.X ? 1 : node.op == Node.Op.Y ? 2 : 3);
        }
    }

    /** A method (x, y, z) for a flat cache at any place. */
    private String flat(final Node node) {
        String name = this.places.get(node);
        if (name == null) {
            name = this.name("flat");
            this.places.put(node, name);
            final MethodVisitor to = this.method(ACC_FINAL, name, "(III)D");
            final Label outside = new Label();
            to.visitVarInsn(ALOAD, 0);
            to.visitVarInsn(ILOAD, 1);
            to.visitVarInsn(ILOAD, 3);
            to.visitMethodInsn(INVOKEVIRTUAL, FILLER, "inside", "(II)Z", false);
            to.visitJumpInsn(IFEQ, outside);
            to.visitVarInsn(ALOAD, 0);
            to.visitVarInsn(ILOAD, 1);
            to.visitVarInsn(ILOAD, 3);
            to.visitMethodInsn(INVOKEVIRTUAL, FILLER, "row", "(II)[D", false);
            to.visitLdcInsn(this.row((Node) node.ref));
            to.visitInsn(DALOAD);
            to.visitInsn(DRETURN);
            to.visitLabel(outside);
            new Place(to, true, 4).expression(node.in[0]);
            to.visitInsn(DRETURN);
            end(to);
        }
        return name;
    }

    private void place(final String name, final Node node) {
        final MethodVisitor to = this.method(ACC_FINAL, name, "(III)D");
        new Place(to, false, 4).expression(node);
        to.visitInsn(DRETURN);
        end(to);
    }

    /** Whether the ground level depends on the column alone and not on the chunk that asks. */
    static boolean pure(final Node ground) {
        for (final Node node : Program.below(List.of(ground))) {
            if (node.op == Node.Op.FLAT && node.in[0].usesY) {
                return false;
            }
        }
        return true;
    }

    /** Code for the level of the ground: x, y and z in the locals 1, 2, 3, the row of the column in 4. */
    private class Ground extends Place {
        Ground(final MethodVisitor to, final int firstLocal) {
            super(to, false, firstLocal);
        }

        @Override
        boolean leaf(final Node node) {
            return super.leaf(node) || node.op == Node.Op.TOP || node.usesXz && !node.usesY && heavy(node) && !searches(node);
        }

        @Override
        void load(final Node node) {
            if (super.leaf(node)) {
                super.load(node);
            } else if (node.op == Node.Op.TOP) {
                this.to.visitVarInsn(ALOAD, 0);
                this.to.visitVarInsn(ILOAD, 1);
                this.to.visitVarInsn(ILOAD, 3);
                this.to.visitVarInsn(ALOAD, 4);
                this.to.visitMethodInsn(INVOKEVIRTUAL, Maker.this.name, Maker.this.top(node), "(II[D)D", false);
            } else {
                this.to.visitVarInsn(ALOAD, 4);
                this.to.visitLdcInsn(Maker.this.row(node));
                this.to.visitInsn(DALOAD);
            }
        }

        /** From (x, z, row) to the locals of this class. */
        void begin() {
            this.to.visitVarInsn(ALOAD, 3);
            this.to.visitVarInsn(ASTORE, 4);
            this.to.visitVarInsn(ILOAD, 2);
            this.to.visitVarInsn(ISTORE, 3);
            this.to.visitInsn(ICONST_0);
            this.to.visitVarInsn(ISTORE, 2);
        }
    }

    private static boolean searches(final Node node) {
        return Program.below(List.of(node)).stream().anyMatch(inside -> inside.op == Node.Op.TOP);
    }

    /** int ground(x, z, row): NoiseChunk.computePreliminarySurfaceLevel. The position is the first block of a 4x4 column. */
    private void ground() {
        final Node ground = this.program.pool.replace(this.program.ground, n -> n.op == Node.Op.FLAT && !n.in[0].usesY ? (Node) n.ref : n);
        final MethodVisitor to = this.method(ACC_FINAL, "ground", "(II[D)I");
        final Ground code = new Ground(to, 5);
        code.begin();
        code.expression(ground);
        to.visitMethodInsn(INVOKESTATIC, Code.PACKAGE + "Support", "floor", "(D)I", false);
        to.visitInsn(IRETURN);
        end(to);
    }

    /** The heights that a search can come to are not more than this, or the parts that depend on the height alone are calculated each time. */
    private static final int HEIGHTS = 4096;
    private final Map<Node, String> tops = new IdentityHashMap<>();

    /** A method (x, z, row) for find_top_surface: from the first input down in steps, until the second is above 0. */
    private String top(final Node node) {
        final String known = this.tops.get(node);
        if (known != null) {
            return known;
        }
        final String name = this.name("top");
        this.tops.put(node, name);
        final int lowest = (int) node.a;
        final int step = (int) node.b;
        final Node from = node.in[0];
        final Node density = node.in[1];
        final int first = -Math.floorDiv(-lowest, step); // number of the lowest step
        final double last = Math.floor(from.hi / step);
        final int count = last - first < HEIGHTS ? Math.max(1, (int) last - first + 1) : 0; // no table if nothing is known about the first height
        final MethodVisitor to = this.method(ACC_FINAL, name, "(II[D)D");
        final int y = 2;
        final int i = 5; // the number of the step after the lowest one
        final Ground code = new Ground(to, 6) {
            private final Map<Node, double[]> tables = new IdentityHashMap<>();

            private boolean table(final Node node) {
                return count > 0 && node.usesY && !node.usesXz && node.op != Node.Op.Y;
            }

            @Override
            boolean leaf(final Node node) {
                return super.leaf(node) || this.table(node);
            }

            @Override
            void load(final Node node) {
                if (this.table(node)) {
                    Maker.this.constant(this.to, this.tables.computeIfAbsent(node, key -> steps(key, first, step, count)), double[].class);
                    this.to.visitVarInsn(ILOAD, i);
                    this.to.visitInsn(DALOAD);
                } else {
                    super.load(node);
                }
            }
        };
        code.begin();
        code.expression(from);
        code.number((double) step);
        to.visitInsn(DDIV);
        to.visitMethodInsn(INVOKESTATIC, Code.PACKAGE + "Support", "floor", "(D)I", false);
        code.number(step);
        to.visitInsn(IMUL);
        to.visitVarInsn(ISTORE, y);
        to.visitVarInsn(ILOAD, y);
        code.number(step);
        to.visitInsn(IDIV); // without a rest
        code.number(first);
        to.visitInsn(ISUB);
        to.visitVarInsn(ISTORE, i);
        // what does not depend on the height stands before the loop
        final List<Node> fixed = new ArrayList<>();
        scalars(density, fixed);
        for (final Node part : fixed) {
            code.value(part);
            code.keep(part);
        }
        final Map<Node, Integer> before = new IdentityHashMap<>(code.locals);
        final Label next = new Label();
        final Label none = new Label();
        final Label found = new Label();
        to.visitLabel(next);
        to.visitVarInsn(ILOAD, y);
        code.number(lowest);
        to.visitJumpInsn(IF_ICMPLT, none);
        code.expression(density);
        code.locals = before;
        to.visitInsn(DCONST_0);
        to.visitInsn(DCMPL);
        to.visitJumpInsn(IFGT, found);
        to.visitIincInsn(i, -1);
        to.visitVarInsn(ILOAD, y);
        code.number(step);
        to.visitInsn(ISUB);
        to.visitVarInsn(ISTORE, y);
        to.visitJumpInsn(GOTO, next);
        to.visitLabel(found);
        to.visitVarInsn(ILOAD, y);
        to.visitInsn(I2D);
        to.visitInsn(DRETURN);
        to.visitLabel(none);
        code.number((double) lowest);
        to.visitInsn(DRETURN);
        end(to);
        return name;
    }

    /** A function of the height alone at multiples of a step. */
    private static double[] steps(final Node node, final int first, final int step, final int count) {
        final double[] all = new double[count];
        for (int i = 0; i < count; ++i) {
            final int y = (first + i) * step;
            all[i] = Eval.at(node, 0, y, 0, 0, y, 0);
        }
        return all;
    }

    /** The largest parts that depend on the column alone. */
    static void scalars(final Node node, final List<Node> to) {
        if (node.usesXz && !node.usesY) {
            if (!to.contains(node)) {
                to.add(node);
            }
        } else if (node.op != Node.Op.FLAT) {
            for (final Node input : node.in) {
                scalars(input, to);
            }
        }
    }

    /** void rows(x, z, out): everything in the row of a column. */
    private void rows() {
        final MethodVisitor to = this.method(ACC_FINAL, "rows", "(II[D)V");
        final Code code = new Code(this, to, 4) {
            @Override
            boolean leaf(final Node node) {
                return false;
            }

            @Override
            void load(final Node node) {
                throw new IllegalStateException();
            }

            @Override
            void position(final Node node) {
                if (node.op == Node.Op.Y) {
                    throw new IllegalStateException();
                }
                to.visitVarInsn(ILOAD, node.op == Node.Op.X ? 1 : 2);
            }
        };
        final List<Node> all = new ArrayList<>(this.row.keySet());
        code.prepare(all);
        for (int i = 0; i < all.size(); ++i) {
            to.visitVarInsn(ALOAD, 3);
            code.number(i);
            code.value(all.get(i));
            to.visitInsn(DASTORE);
        }
        to.visitInsn(RETURN);
        end(to);
    }

    // ---- the class

    /** @return a constructor (Shared) of the class */
    MethodHandle make() {
        this.to.visit(V21, ACC_FINAL | ACC_SUPER, this.name, null, FILLER, null);
        MethodVisitor to = this.method(0, "<init>", "(L" + Code.PACKAGE + "Shared;)V");
        to.visitVarInsn(ALOAD, 0);
        to.visitVarInsn(ALOAD, 1);
        to.visitMethodInsn(INVOKESPECIAL, FILLER, "<init>", "(L" + Code.PACKAGE + "Shared;)V", false);
        to.visitInsn(RETURN);
        end(to);

        for (final Node flat : this.program.flats) {
            this.row(flat);
        }
        if (this.program.climate != null) {
            this.climate = new int[this.program.climate.length];
            for (int i = 0; i < this.climate.length; ++i) {
                this.climate[i] = this.program.climate[i] == null ? -1 : this.row(this.program.climate[i]);
            }
        }
        this.columns();
        final CellMaker cells = new CellMaker(this);
        cells.make();
        this.place("flood", this.program.flood);
        this.place("spread", this.program.spread);
        this.place("lava", this.program.lava);
        this.place("erosion", this.program.erosion);
        this.place("depth", this.program.depth);
        this.place("barrierAt", this.program.barrierAt);
        this.ground();
        this.rows();

        to = this.method(ACC_STATIC, "<clinit>", "()V");
        to.visitMethodInsn(INVOKESTATIC, "java/lang/invoke/MethodHandles", "lookup", "()Ljava/lang/invoke/MethodHandles$Lookup;", false);
        to.visitLdcInsn("_");
        to.visitLdcInsn(Type.getObjectType("[Ljava/lang/Object;"));
        to.visitMethodInsn(INVOKESTATIC, "java/lang/invoke/MethodHandles", "classData",
            "(Ljava/lang/invoke/MethodHandles$Lookup;Ljava/lang/String;Ljava/lang/Class;)Ljava/lang/Object;", false);
        to.visitTypeInsn(CHECKCAST, "[Ljava/lang/Object;");
        to.visitVarInsn(ASTORE, 0);
        for (int i = 0; i < this.data.size(); ++i) {
            final String type = this.types.get(i);
            this.to.visitField(ACC_STATIC | ACC_FINAL | ACC_PRIVATE, "C" + i, type, null, null).visitEnd();
            to.visitVarInsn(ALOAD, 0);
            to.visitLdcInsn(i);
            to.visitInsn(AALOAD);
            to.visitTypeInsn(CHECKCAST, Type.getType(type).getInternalName());
            to.visitFieldInsn(PUTSTATIC, this.name, "C" + i, type);
        }
        to.visitInsn(RETURN);
        end(to);
        this.to.visitEnd();
        final byte[] bytes = this.to.toByteArray();
        Dump.write(bytes);
        try {
            final MethodHandles.Lookup lookup = MethodHandles.lookup().defineHiddenClassWithClassData(bytes, this.data.toArray(), true);
            return lookup.findConstructor(lookup.lookupClass(), MethodType.methodType(void.class, Shared.class))
                .asType(MethodType.methodType(Filler.class, Shared.class));
        } catch (final ReflectiveOperationException exception) {
            throw new IllegalStateException(exception);
        }
    }

    /** Places of {@link Program#climate} in the rows, -1 for those that are not there. */
    int[] climate;

    /** The first stage leaves out values that are surely below 0; one more behind the last stage has them. */
    boolean guesses;

    int rowSize() {
        return this.row.size();
    }

    /** void column(stage, part, c, x, z, row): the corners of one stage in one column, at the heights of mask 0. */
    private void columns() {
        final List<String> methods = new ArrayList<>();
        for (int stage = 0; stage < this.plan.stages.size(); ++stage) {
            final ColumnMaker column = new ColumnMaker(this, this.plan.stages.get(stage).corners(), stage == 0 ? this.plan.guessed : java.util.Set.of());
            methods.add(column.make());
            this.guesses |= column.guesses();
        }
        if (this.guesses) {
            // once more, with exact values
            methods.add(new ColumnMaker(this, this.plan.stages.getFirst().corners(), java.util.Set.of()).make());
        }
        final MethodVisitor to = this.method(ACC_FINAL, "column", "(IIIII[D)V");
        final int count = methods.size();
        if (count > 0) {
            final Label[] labels = new Label[count];
            java.util.Arrays.setAll(labels, i -> new Label());
            final Label other = new Label();
            to.visitVarInsn(ILOAD, 1);
            to.visitTableSwitchInsn(0, count - 1, other, labels);
            for (int i = 0; i < count; ++i) {
                to.visitLabel(labels[i]);
                to.visitVarInsn(ALOAD, 0);
                for (int j = 2; j < 6; ++j) {
                    to.visitVarInsn(ILOAD, j);
                }
                to.visitVarInsn(ALOAD, 6);
                to.visitMethodInsn(INVOKEVIRTUAL, this.name, methods.get(i), "(IIII[D)V", false);
                to.visitInsn(RETURN);
            }
            to.visitLabel(other);
        }
        to.visitInsn(RETURN);
        end(to);
    }
}
