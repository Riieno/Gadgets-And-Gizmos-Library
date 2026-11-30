package com.rieno.gadgetsandgizmos.lib.client.view;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexSorting;
import net.minecraft.client.renderer.ShaderInstance;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;

import java.lang.reflect.Field;

import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL33C.*;

// Exercise the real scene state scope across changes to Minecraft's shared immediate vertex buffers
public final class ViewRenderStateChecks{
    private static int checks;

    public static void main(String[] args) throws Exception{
        if(!Boolean.getBoolean("renderState.gpuChecks")){
            System.out.println("View render state GPU checks require -Prender_state_gpu_checks=true");
            return;
        }
        if(!glfwInit()) throw new AssertionError("Unable to initialize the OpenGL regression context");
        glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE);
        glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, 3);
        glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, 3);
        glfwWindowHint(GLFW_OPENGL_PROFILE, GLFW_OPENGL_CORE_PROFILE);
        long window = glfwCreateWindow(32, 32, "Render state checks", 0, 0);
        if(window == 0) throw new AssertionError("Unable to create the hidden OpenGL regression context");
        glfwMakeContextCurrent(window);
        GL.createCapabilities();
        RenderSystem.initRenderThread();
        try{
            var save = scopedType().getDeclaredMethod("save");
            save.setAccessible(true);
            try(var storage = new ByteBufferBuilder(4096); var vertices = new VertexBuffer(VertexBuffer.Usage.DYNAMIC)){
                vertices.bind();
                var sorted = mesh(storage, 2);
                sorted.sortQuads(storage, VertexSorting.ORTHOGRAPHIC_Z);
                vertices.upload(sorted);
                int outerArray = glGetInteger(GL_VERTEX_ARRAY_BINDING);
                int sortedIndices = glGetInteger(GL_ELEMENT_ARRAY_BUFFER_BINDING);
                check(sortedIndices != 0, "A preceding sorted entity draw owns an element buffer");

                Runnable restore = (Runnable)save.invoke(null);
                check(glGetInteger(GL_VERTEX_ARRAY_BINDING) == 0, "Offscreen GUI work starts without an inherited vertex array");
                vertices.bind();
                vertices.upload(mesh(storage, 1));
                int sequentialIndices = glGetInteger(GL_ELEMENT_ARRAY_BUFFER_BINDING);
                check(sequentialIndices != sortedIndices, "GUI item drawing switches the same immediate array to sequential indices");
                restore.run();
                check(glGetInteger(GL_VERTEX_ARRAY_BINDING) == outerArray, "The outer vertex array binding is restored");
                check(glGetInteger(GL_ELEMENT_ARRAY_BUFFER_BINDING) == sequentialIndices,
                        "Restoration must retain the newly uploaded index layout instead of restoring stale sorted indices");
                vertices.bind();
                vertices.upload(mesh(storage, 1));
                check(glGetInteger(GL_ELEMENT_ARRAY_BUFFER_BINDING) == sequentialIndices,
                        "The following chest, block entity or hotbar draw keeps indices consistent with Minecraft's cached layout");

                vertices.bind();
                restore = (Runnable)save.invoke(null);
                vertices.bind();
                sorted = mesh(storage, 2);
                sorted.sortQuads(storage, VertexSorting.ORTHOGRAPHIC_Z);
                vertices.upload(sorted);
                int updatedSorted = glGetInteger(GL_ELEMENT_ARRAY_BUFFER_BINDING);
                restore.run();
                check(glGetInteger(GL_ELEMENT_ARRAY_BUFFER_BINDING) == updatedSorted,
                        "A GUI draw switching back to sorted indices also retains its uploaded layout");
                vertices.bind();
                vertices.upload(mesh(storage, 1));
                check(glGetInteger(GL_ELEMENT_ARRAY_BUFFER_BINDING) == sequentialIndices,
                        "Native upload can switch safely between sorted and sequential layouts after a tablet frame");
            }
            check(glGetError() == GL_NO_ERROR, "State restoration produces no OpenGL errors");
            System.out.println("View render state GPU checks passed: " + checks + " assertions");
        }finally{
            glfwDestroyWindow(window);
            glfwTerminate();
        }
    }

    private static MeshData mesh(ByteBufferBuilder storage, int quads){
        var builder = new BufferBuilder(storage, VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION);
        for(int idx = 0; idx < quads; idx++){
            builder.addVertex(-.5F, -.5F, idx);
            builder.addVertex(.5F, -.5F, idx);
            builder.addVertex(.5F, .5F, idx);
            builder.addVertex(-.5F, .5F, idx);
        }
        return builder.buildOrThrow();
    }

    // Replace only mixin accessor stubs; all state capture/restoration and native uploads run unchanged
    private static Class<?> scopedType() throws Exception{
        String name = "com.rieno.gadgetsandgizmos.lib.client.view.ViewRenderState";
        var parent = ViewRenderStateChecks.class.getClassLoader();
        var node = new ClassNode();
        try(var stream = parent.getResourceAsStream(name.replace('.', '/') + ".class")){
            new ClassReader(stream).accept(node, 0);
        }
        for(var method : node.methods) for(var instruction : method.instructions){
            if(instruction instanceof MethodInsnNode call && (call.owner.endsWith("/ViewSceneShaderAccess")
                    || call.owner.endsWith("/ViewSceneRenderSystemAccess"))){
                call.owner = Access.class.getName().replace('.', '/');
                call.itf = false;
            }
        }
        var writer = new ClassWriter(0);
        node.accept(writer);
        byte[] bytes = writer.toByteArray();
        return new ClassLoader(parent){
            @Override protected Class<?> loadClass(String requested, boolean resolve) throws ClassNotFoundException{
                if(!requested.equals(name)) return super.loadClass(requested, resolve);
                Class<?> type = findLoadedClass(requested);
                if(type == null) type = defineClass(requested, bytes, 0, bytes.length);
                if(resolve) resolveClass(type);
                return type;
            }
        }.loadClass(name);
    }

    public static final class Access{
        public static int gadgetsngizmos$getProgram(){ return (int)get(ShaderInstance.class, "lastProgramId"); }
        public static void gadgetsngizmos$setProgram(int value){ set(ShaderInstance.class, "lastProgramId", value); }
        public static ShaderInstance gadgetsngizmos$getShader(){ return (ShaderInstance)get(ShaderInstance.class, "lastAppliedShader"); }
        public static void gadgetsngizmos$setShader(ShaderInstance value){ set(ShaderInstance.class, "lastAppliedShader", value); }
        public static int[] gadgetsngizmos$textures(){ return (int[])get(RenderSystem.class, "shaderTextures"); }
        public static Vector3f[] gadgetsngizmos$lights(){ return (Vector3f[])get(RenderSystem.class, "shaderLightDirections"); }
        private static Field field(Class<?> owner, String name) throws ReflectiveOperationException{
            Field field = owner.getDeclaredField(name); field.setAccessible(true); return field;
        }
        private static Object get(Class<?> owner, String name){
            try{ return field(owner, name).get(null); }catch(ReflectiveOperationException err){ throw new AssertionError(err); }
        }
        private static void set(Class<?> owner, String name, Object value){
            try{ field(owner, name).set(null, value); }catch(ReflectiveOperationException err){ throw new AssertionError(err); }
        }
    }

    private static void check(boolean value, String message){ if(!value) throw new AssertionError(message); checks++; }
}
