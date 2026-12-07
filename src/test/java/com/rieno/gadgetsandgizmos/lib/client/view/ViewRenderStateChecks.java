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
import static org.lwjgl.opengl.GL43C.*;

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
        String[] version = System.getProperty("renderState.glVersion", "4.3").split("\\.");
        glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, Integer.parseInt(version[0]));
        glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, Integer.parseInt(version[1]));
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
            indexedBindings(save);
            followingDraw(save);
            framebufferReallocation();
            check(glGetError() == GL_NO_ERROR, "State restoration produces no OpenGL errors");
            System.out.println("View render state GPU checks passed: " + checks + " assertions");
        }finally{
            glfwDestroyWindow(window);
            glfwTerminate();
        }
    }

    // Reproduce a post-processing callback reallocating a target before it reads the caller's framebuffer
    private static void framebufferReallocation() throws Exception{
        var primary = new com.mojang.blaze3d.pipeline.TextureTarget(32, 32, true, false);
        var effect = new com.mojang.blaze3d.pipeline.TextureTarget(8, 8, true, false);
        int read = glGenFramebuffers();
        try{
            var allocation = Class.forName("com.rieno.gadgetsandgizmos.lib.mixin.ViewScenePostEffectsMixin")
                    .getDeclaredMethod("preserveAllocationTarget", int.class, int.class, Object.class,
                            com.llamalad7.mixinextras.injector.wrapoperation.Operation.class);
            allocation.setAccessible(true);
            for(int pass = 0; pass < 8; pass++){
                primary.bindWrite(false);
                glBindFramebuffer(GL_READ_FRAMEBUFFER, read);
                glViewport(3, 4, 20, 21);
                Runnable restore = com.rieno.gadgetsandgizmos.lib.client.render.SceneRenderTargets.saveBindings();
                try{
                    int size = (pass & 1) == 0 ? 32 : 8;
                    effect.resize(size, size, false);
                    check(glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING) == 0,
                            "Resizing a shared effect target leaves the default framebuffer bound");
                    if(pass == 3) throw new RenderFailure();
                }catch(RenderFailure expected){
                    // Event failures still return the level's pending geometry to its target
                }finally{
                    restore.run();
                }
                check(glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING) == primary.frameBufferId,
                        "Primary and secondary event callbacks restore their caller's draw framebuffer");
                check(glGetInteger(GL_READ_FRAMEBUFFER_BINDING) == read,
                        "A distinct read framebuffer survives post-processing allocation");
                int[] viewport = new int[4]; glGetIntegerv(GL_VIEWPORT, viewport);
                check(java.util.Arrays.equals(viewport, new int[]{3, 4, 20, 21}),
                        "Reallocating effects cannot resize the following entity draw's viewport");
            }
            primary.bindWrite(false);
            com.llamalad7.mixinextras.injector.wrapoperation.Operation<Void> resize = values -> {
                effect.resize((int)values[0], (int)values[1], false);
                return null;
            };
            allocation.invoke(null, 16, 16, null, resize);
            check(glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING) == primary.frameBufferId,
                    "An effect reads the correct return framebuffer immediately after its allocation hook");
        }finally{
            primary.destroyBuffers(); effect.destroyBuffers(); glDeleteFramebuffers(read);
        }
    }

    private static final class RenderFailure extends RuntimeException{}

    // Check actual pixels from an entity-style textured draw before and after a secondary pass
    private static void followingDraw(java.lang.reflect.Method save) throws Exception{
        int program = glCreateProgram(), vertex = glCreateShader(GL_VERTEX_SHADER), fragment = glCreateShader(GL_FRAGMENT_SHADER);
        int array = glGenVertexArrays(), texture = glGenTextures(), sampler = glGenSamplers(), buffer = glGenBuffers();
        int unit = Math.min(glGetInteger(GL_MAX_TEXTURE_IMAGE_UNITS), glGetInteger(GL_MAX_COMBINED_TEXTURE_IMAGE_UNITS)) - 1;
        int binding = glGetInteger(GL_MAX_UNIFORM_BUFFER_BINDINGS) - 1;
        try{
            glShaderSource(vertex, """
                    #version 330 core
                    void main(){
                        vec2 p = vec2((gl_VertexID << 1) & 2, gl_VertexID & 2);
                        gl_Position = vec4(p * 2.0 - 1.0, 0.0, 1.0);
                    }
                    """);
            glShaderSource(fragment, """
                    #version 330 core
                    uniform sampler2DArray Scene;
                    layout(std140) uniform Tint{ vec4 tint; };
                    out vec4 color;
                    void main(){
                        color = texture(Scene, vec3(0.5, 0.5, 0.0)) * tint;
                        if(color.a < 0.5) discard;
                    }
                    """);
            glCompileShader(vertex); glCompileShader(fragment);
            check(glGetShaderi(vertex, GL_COMPILE_STATUS) != 0 && glGetShaderi(fragment, GL_COMPILE_STATUS) != 0,
                    "The textured entity regression shaders compile");
            glAttachShader(program, vertex); glAttachShader(program, fragment); glLinkProgram(program);
            check(glGetProgrami(program, GL_LINK_STATUS) != 0, "The textured entity regression program links");
            glUseProgram(program); glBindVertexArray(array);
            glUniform1i(glGetUniformLocation(program, "Scene"), unit);
            glUniformBlockBinding(program, glGetUniformBlockIndex(program, "Tint"), binding);
            glActiveTexture(GL_TEXTURE0 + unit); glBindTexture(GL_TEXTURE_2D_ARRAY, texture);
            try(var stack = org.lwjgl.system.MemoryStack.stackPush()){
                glTexImage3D(GL_TEXTURE_2D_ARRAY, 0, GL_RGBA8, 1, 1, 1, 0, GL_RGBA, GL_FLOAT,
                        stack.floats(0.2F, 0.4F, 0.6F, 1));
                glBindBuffer(GL_UNIFORM_BUFFER, buffer);
                glBufferData(GL_UNIFORM_BUFFER, stack.floats(1, 1, 1, 1), GL_STATIC_DRAW);
            }
            glSamplerParameteri(sampler, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
            glSamplerParameteri(sampler, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
            glBindSampler(unit, sampler); glBindBufferBase(GL_UNIFORM_BUFFER, binding, buffer);
            glDisable(GL_DEPTH_TEST); glDisable(GL_BLEND); glDisable(GL_STENCIL_TEST); glDisable(GL_CULL_FACE);
            glViewport(0, 0, 32, 32);
            int before = pixel();
            check((before & 255) > 0 && (before >>> 24 & 255) == 255, "The primary entity-style surface produces opaque pixels");
            Runnable restore = (Runnable)save.invoke(null);
            glUseProgram(0); glBindVertexArray(0);
            glBindTexture(GL_TEXTURE_2D_ARRAY, 0); glBindSampler(unit, 0);
            glBindBufferBase(GL_UNIFORM_BUFFER, binding, 0);
            glEnable(GL_RASTERIZER_DISCARD); glEnable(GL_CLIP_DISTANCE0);
            restore.run();
            check(!glIsEnabled(GL_RASTERIZER_DISCARD) && !glIsEnabled(GL_CLIP_DISTANCE0),
                    "A secondary renderer cannot leave the player's geometry discarded or clipped");
            check(pixel() == before, "A draw after a camera capture produces the same pixels as the primary draw");
        }finally{
            glUseProgram(0); glBindVertexArray(0); glActiveTexture(GL_TEXTURE0);
            glDeleteBuffers(buffer); glDeleteSamplers(sampler); glDeleteTextures(texture); glDeleteVertexArrays(array);
            glDeleteProgram(program); glDeleteShader(vertex); glDeleteShader(fragment);
        }
    }

    private static int pixel(){
        glClearColor(0, 0, 0, 0); glClear(GL_COLOR_BUFFER_BIT); glDrawArrays(GL_TRIANGLES, 0, 3);
        try(var stack = org.lwjgl.system.MemoryStack.stackPush()){
            var pixel = stack.malloc(4);
            glReadPixels(16, 16, 1, 1, GL_RGBA, GL_UNSIGNED_BYTE, pixel);
            return pixel.getInt(0);
        }
    }

    // Independent worlds must restore hardware binding slots beyond vanilla's small fixed arrays
    private static void indexedBindings(java.lang.reflect.Method save) throws Exception{
        int unit = glGetInteger(GL_MAX_COMBINED_TEXTURE_IMAGE_UNITS) - 1;
        int uniform = glGetInteger(GL_MAX_UNIFORM_BUFFER_BINDINGS) - 1;
        int texture = glGenTextures(), sampler = glGenSamplers(), buffer = glGenBuffers();
        int storage = GL.getCapabilities().OpenGL43 ? glGetInteger(GL_MAX_SHADER_STORAGE_BUFFER_BINDINGS) - 1 : -1;
        try{
            glActiveTexture(GL_TEXTURE0 + unit);
            glBindTexture(GL_TEXTURE_2D_ARRAY, texture);
            glTexImage3D(GL_TEXTURE_2D_ARRAY, 0, GL_RGBA8, 1, 1, 1, 0, GL_RGBA, GL_UNSIGNED_BYTE, (java.nio.ByteBuffer)null);
            glBindSampler(unit, sampler);
            glBindBuffer(GL_UNIFORM_BUFFER, buffer);
            glBufferData(GL_UNIFORM_BUFFER, 1024, GL_DYNAMIC_DRAW);
            glBindBufferBase(GL_UNIFORM_BUFFER, uniform, buffer);
            if(storage >= 0) glBindBufferBase(GL_SHADER_STORAGE_BUFFER, storage, buffer);
            glStencilFuncSeparate(GL_FRONT, GL_NOTEQUAL, 3, 0x17);
            glStencilMaskSeparate(GL_BACK, 0x31);
            Runnable restore = (Runnable)save.invoke(null);
            glBindTexture(GL_TEXTURE_2D_ARRAY, 0);
            glBindSampler(unit, 0);
            glBindBufferBase(GL_UNIFORM_BUFFER, uniform, 0);
            if(storage >= 0) glBindBufferBase(GL_SHADER_STORAGE_BUFFER, storage, 0);
            glStencilFuncSeparate(GL_FRONT, GL_ALWAYS, 0, -1);
            glStencilMaskSeparate(GL_BACK, -1);
            restore.run();
            check(glGetIntegeri(GL_SAMPLER_BINDING, unit) == sampler, "A capture restores samplers on every hardware texture unit");
            glActiveTexture(GL_TEXTURE0 + unit);
            check(glGetInteger(GL_TEXTURE_BINDING_2D_ARRAY) == texture, "A capture restores array textures beyond vanilla's texture units");
            check(glGetIntegeri(GL_UNIFORM_BUFFER_BINDING, uniform) == buffer, "A capture restores the highest uniform binding");
            if(storage >= 0) check(glGetIntegeri(GL_SHADER_STORAGE_BUFFER_BINDING, storage) == buffer,
                    "A capture restores the highest shader storage binding");
            check(glGetInteger(GL_STENCIL_FUNC) == GL_NOTEQUAL && glGetInteger(GL_STENCIL_REF) == 3
                    && glGetInteger(GL_STENCIL_VALUE_MASK) == 0x17, "A capture restores stencil comparisons");
            check(glGetInteger(GL_STENCIL_BACK_WRITEMASK) == 0x31, "A capture restores the back-face stencil write mask");
            glBindBufferBase(GL_UNIFORM_BUFFER, uniform, 0);
            if(storage >= 0) glBindBufferBase(GL_SHADER_STORAGE_BUFFER, storage, 0);
            restore = (Runnable)save.invoke(null);
            glBindBufferBase(GL_UNIFORM_BUFFER, uniform, buffer);
            if(storage >= 0) glBindBufferBase(GL_SHADER_STORAGE_BUFFER, storage, buffer);
            restore.run();
            check(glGetIntegeri(GL_UNIFORM_BUFFER_BINDING, uniform) == 0, "Previously unbound uniform slots are cleared after capture");
            if(storage >= 0) check(glGetIntegeri(GL_SHADER_STORAGE_BUFFER_BINDING, storage) == 0,
                    "Previously unbound storage slots are cleared after capture");
        }finally{
            glDeleteSamplers(sampler); glDeleteTextures(texture); glDeleteBuffers(buffer);
            glActiveTexture(GL_TEXTURE0);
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
                if(requested.startsWith("com.rieno.gadgetsandgizmos.lib.client.view.ViewGpuBindings")){
                    Class<?> type = findLoadedClass(requested);
                    if(type == null){
                        try(var stream = parent.getResourceAsStream(requested.replace('.', '/') + ".class")){
                            byte[] definition = stream.readAllBytes();
                            type = defineClass(requested, definition, 0, definition.length);
                        }catch(java.io.IOException err){ throw new ClassNotFoundException(requested, err); }
                    }
                    if(resolve) resolveClass(type);
                    return type;
                }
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
