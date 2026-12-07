package com.rieno.gadgetsandgizmos.lib.client.render;

import net.minecraft.resources.ResourceLocation;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

// Verify that broken optional shaders leave resource reload operational and that reloads discard old GPU handles.
public final class OptionalShaderRegistrationChecks{
    private static int checks;
    public static void main(String[] args) throws Exception{
        var id = ResourceLocation.parse("gadgetsngizmos:metaball_plume");
        var loaded = new AtomicInteger();
        check(OptionalShaderRegistration.register(id, loaded::incrementAndGet) && loaded.get() == 1, "A valid optional shader still registers once");
        check(!OptionalShaderRegistration.register(id, () -> { throw new IOException("Invalid shader JSON"); }), "Resource and vanilla shader errors do not abort the reload");
        check(!OptionalShaderRegistration.register(id, () -> { throw new IllegalStateException("Driver or Iris shader compilation failure"); }), "Unchecked shader compiler errors do not abort the reload");
        check(OptionalShaderRegistration.register(id, loaded::incrementAndGet) && loaded.get() == 2, "Later resources and later reloads can still register shaders");
        try{
            OptionalShaderRegistration.register(id, () -> { throw new AssertionError("Fatal error"); });
            throw new IllegalStateException("Expected fatal error");
        }catch(AssertionError expected){ checks++; }

        var source = Files.readString(Path.of("src/main/resources/assets/gadgetsngizmos/shaders/core/metaball_plume.fsh"));
        var members = java.util.regex.Pattern.compile("struct\\s+\\w+\\s*\\{([^}]*)}").matcher(source);
        while(members.find()) check(!java.util.regex.Pattern.compile("\\blength\\b").matcher(members.group(1)).find(),
                "Plume structs do not collide with GLSL's length operation on affected drivers");
        check(!java.util.regex.Pattern.compile("\\.\\s*length\\b").matcher(source).find(), "No access to the rejected plume struct member remains");

        var registration = calls("registerShader");
        var draw = calls("draw");
        check(registration.indexOf("shader=null") >= 0 && registration.indexOf("shader=null") < registration.indexOf("OptionalShaderRegistration.register"),
                "Reload clears the previous shader before attempting compilation");
        check(draw.indexOf("shader") >= 0 && draw.indexOf("shader") < draw.indexOf("MultiBufferSource$BufferSource.getBuffer"),
                "An unavailable plume shader is checked before geometry reaches a draw buffer");
        System.out.println("Optional shader registration checks passed: " + checks);
    }
    private static List<String> calls(String selected) throws IOException{
        var result = new ArrayList<String>();
        try(var input = OptionalShaderRegistrationChecks.class.getClassLoader().getResourceAsStream(
                "com/rieno/gadgetsandgizmos/lib/client/render/MetaballPlumeRenderer.class")){
            if(input == null) throw new AssertionError("Missing compiled plume renderer");
            new ClassReader(input).accept(new ClassVisitor(Opcodes.ASM9){
                @Override public MethodVisitor visitMethod(int access, String name, String descriptor, String signature, String[] exceptions){
                    if(!name.equals(selected)) return null;
                    return new MethodVisitor(Opcodes.ASM9){
                        private boolean wasNull;
                        @Override public void visitInsn(int opcode){ wasNull = opcode == Opcodes.ACONST_NULL; }
                        @Override public void visitFieldInsn(int opcode, String owner, String name, String descriptor){
                            if(name.equals("shader")) result.add(opcode == Opcodes.PUTSTATIC && wasNull ? "shader=null" : "shader");
                            wasNull = false;
                        }
                        @Override public void visitMethodInsn(int opcode, String owner, String name, String descriptor, boolean iface){
                            result.add(owner.substring(owner.lastIndexOf('/') + 1) + "." + name);
                            wasNull = false;
                        }
                    };
                }
            }, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        }
        return result;
    }
    private static void check(boolean value, String message){ checks++; if(!value) throw new AssertionError(message); }
}
