package weft.skript.compile;

import java.util.Arrays;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import weft.Verify;

/**
 * With -Dweft.verify=true: whether every method and field that the code of a trigger names is there, in the Skript that is loaded and in Weft. The JVM only says
 * so when it comes to the place, which may be never in a test. That matters for the releases that the {@link Writer} was not written against.
 */
final class MembersCheck {

    private MembersCheck() {
    }

    static void look(final byte[] file, final ClassLoader skript, final String trigger) {
        final String self = new ClassReader(file).getClassName();
        new ClassReader(file).accept(new ClassVisitor(Opcodes.ASM9) {
            @Override
            public MethodVisitor visitMethod(final int access, final String in, final String of, final String signature, final String[] exceptions) {
                return new MethodVisitor(Opcodes.ASM9) {
                    @Override
                    public void visitMethodInsn(final int opcode, final String owner, final String name, final String descriptor, final boolean isInterface) {
                        if (!owner.equals(self) && !owner.startsWith("[")) {
                            Verify.check("skript.code.members", has(owner, skript, name, descriptor, isInterface), () -> trigger + ": no method " + owner + '.' + name + descriptor);
                        }
                    }

                    @Override
                    public void visitFieldInsn(final int opcode, final String owner, final String name, final String descriptor) {
                        if (!owner.equals(self)) {
                            Verify.check("skript.code.members", has(owner, skript, name, descriptor, null), () -> trigger + ": no field " + owner + '.' + name + ' ' + descriptor);
                        }
                    }
                };
            }
        }, 0);
    }

    /** @param isInterface null for a field */
    private static boolean has(final String owner, final ClassLoader skript, final String name, final String descriptor, final Boolean isInterface) {
        try {
            final Class<?> type = Class.forName(owner.replace('/', '.'), false, skript);
            return (isInterface == null || isInterface == type.isInterface()) && has(type, name, descriptor, isInterface != null);
        } catch (final ClassNotFoundException | LinkageError e) {
            return false;
        }
    }

    private static boolean has(final Class<?> type, final String name, final String descriptor, final boolean method) {
        final boolean own = !method ? Arrays.stream(type.getDeclaredFields()).anyMatch(field -> field.getName().equals(name) && Type.getDescriptor(field.getType()).equals(descriptor))
            : name.equals("<init>") ? Arrays.stream(type.getDeclaredConstructors()).anyMatch(one -> Type.getConstructorDescriptor(one).equals(descriptor))
            : Arrays.stream(type.getDeclaredMethods()).anyMatch(one -> one.getName().equals(name) && Type.getMethodDescriptor(one).equals(descriptor));
        return own || type.getSuperclass() != null && has(type.getSuperclass(), name, descriptor, method) || Arrays.stream(type.getInterfaces()).anyMatch(parent -> has(parent, name, descriptor, method));
    }
}
