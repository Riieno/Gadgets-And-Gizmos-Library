package com.rieno.gadgetsandgizmos.lib.client.view;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethodStage;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.pipeline.RenderTarget;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.OutlineBufferSource;
import net.minecraft.client.renderer.RenderBuffers;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.SectionBufferBuilderPack;
import net.minecraft.client.renderer.SectionBufferBuilderPool;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;

import java.util.Queue;
import java.util.List;
import java.util.Map;
import java.util.LinkedHashSet;
import java.util.concurrent.CompletableFuture;

// Exercise native pack retirement, including a terrain worker returning after scene disposal
public final class ViewSceneBufferChecks{
    private static int checks;

    public static void main(String[] args) throws Exception{
        net.neoforged.fml.loading.LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        Class<?> type = hook("ViewSceneBufferPoolMixin");
        Object hook = type.getDeclaredConstructor().newInstance();
        var pool = SectionBufferBuilderPool.allocate(2);
        var queueField = SectionBufferBuilderPool.class.getDeclaredField("freeBuffers");
        queueField.setAccessible(true);
        Queue<?> queue = (Queue<?>)queueField.get(pool);
        check(queue.size() == 2, "The native terrain pool starts with two packs");
        var storage = type.getDeclaredField("freeBuffers"); storage.setAccessible(true);
        storage.set(hook, queue);
        var count = type.getDeclaredField("freeBufferCount"); count.setAccessible(true);
        count.setInt(hook, 2);
        var release = type.getDeclaredMethod("releaseViewPack", SectionBufferBuilderPack.class, Operation.class);
        release.setAccessible(true);
        Operation<Void> original = values -> { pool.release((SectionBufferBuilderPack)values[0]); return null; };
        SectionBufferBuilderPack borrowed = pool.acquire();
        SectionBufferBuilderPack idle = (SectionBufferBuilderPack)queue.peek();
        try{
            release.invoke(hook, borrowed, original);
            check(queue.size() == 2, "Live pools retain returned packs for reuse");
            borrowed.discardAll();
            check(pool.acquire() == idle, "The normal terrain queue remains intact");
            var retired = (ViewSceneBufferPoolAccess)hook;
            retired.gadgetsngizmos$closeViewPool();
            check(queue.isEmpty() && count.getInt(hook) == 0, "Retirement empties the free pool");
            check(closed(borrowed), "Idle native storage is freed immediately");
            idle.discardAll();
            CompletableFuture.runAsync(() -> {
                try{ release.invoke(hook, idle, original); }
                catch(ReflectiveOperationException err){ throw new AssertionError(err); }
            }).join();
            check(closed(idle), "A background worker's late return frees its native storage");
            check(queue.isEmpty(), "Late returns cannot repopulate a retired pool");
            retired.gadgetsngizmos$closeViewPool();
            check(queue.isEmpty(), "Repeated disposal is safe");
        }finally{
            borrowed.close();
            idle.close();
        }
        storedBufferReferences();
        if(Boolean.getBoolean("viewScene.irisChecks")) shaderState();
        System.out.println("View scene buffer checks passed: " + checks);
    }

    private static void storedBufferReferences() throws Exception{
        var mods = net.neoforged.fml.ModList.of(List.of(), List.of());
        var loaded = net.neoforged.fml.ModList.class.getDeclaredMethod("setLoadedMods", List.class);
        loaded.setAccessible(true); loaded.invoke(mods, List.of());
        var registries = net.neoforged.neoforge.internal.CommonModLoader.class.getDeclaredField("registriesLoaded");
        registries.setAccessible(true); registries.setBoolean(null, true);
        RenderBuffers primary = new RenderBuffers(1), capture = new RenderBuffers(1);
        try{
            Class<?> type = hook("ViewSceneRenderBuffersMixin");
            Object retained = type.getDeclaredConstructor().newInstance();
            Object[] sources = {primary.bufferSource(), primary.crumblingBufferSource(), primary.outlineBufferSource()};
            Object[] expected = {capture.bufferSource(), capture.crumblingBufferSource(), capture.outlineBufferSource()};
            String[] fields = {"bufferSource", "crumblingBufferSource", "outlineBufferSource"};
            for(int idx = 0; idx < fields.length; idx++){
                var field = type.getDeclaredField(fields[idx]); field.setAccessible(true);
                field.set(retained, sources[idx]);
                var method = type.getDeclaredMethod(fields[idx]); method.setAccessible(true);
                Access.capture = capture;
                Object optimized = sources[idx];
                Access.optimized = optimized; Access.calls = 0;
                Object result = method.invoke(retained);
                check(result == expected[idx],
                        "A retained primary " + fields[idx] + " reference routes into the camera");
                check(result != sources[idx], "Camera geometry cannot flush the primary " + fields[idx]);
                check(Access.calls == 0, "An optimizer's early return cannot bypass the active " + fields[idx] + " scope");
                Access.capture = null;
                result = method.invoke(retained);
                check(result == optimized && Access.calls == 1,
                        "The optimized primary " + fields[idx] + " getter remains normal outside capture");
            }
            targetGetters(primary, capture);
            directContextFields(primary, capture);
            veilScope(capture);
            primaryEffects(capture);
            completedCapture(primary, capture);
        }finally{
            Access.capture = null;
            close(primary);
            close(capture);
        }
    }

    // Exercise direct field readers, nested captures and cleanup after a render failure
    private static void directContextFields(RenderBuffers primary, RenderBuffers capture) throws Exception{
        var unsafeField = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
        unsafeField.setAccessible(true);
        var unsafe = (sun.misc.Unsafe)unsafeField.get(null);
        Class<?> cameraType = hook("ViewSceneLightmapMixin", GameRenderer.class);
        Object cameraOwner = unsafe.allocateInstance(cameraType);
        Class<?> clientType = hook("ViewSceneTargetMixin");
        Object client = clientType.getDeclaredConstructor().newInstance();
        Camera mainCamera = new Camera(), secondaryCamera = new Camera();
        LightTexture mainLight = (LightTexture)unsafe.allocateInstance(LightTexture.class);
        LightTexture secondaryLight = (LightTexture)unsafe.allocateInstance(LightTexture.class);
        RenderTarget mainTarget = new RenderTarget(false){}, secondaryTarget = new RenderTarget(false){};
        set(client, "gameRenderer", cameraOwner);
        set(client, "mainRenderTarget", mainTarget); set(client, "renderBuffers", primary);
        set(cameraOwner, "mainCamera", mainCamera); set(cameraOwner, "lightTexture", mainLight);
        set(cameraOwner, "renderBuffers", primary); set(cameraOwner, "renderDistance", 192F);
        Runnable restore = ((ViewSceneContextAccess)client).gadgetsngizmos$useViewContext(
                secondaryTarget, capture, secondaryCamera, secondaryLight, 64);
        try{
            check(get(client, "mainRenderTarget") == secondaryTarget && get(client, "renderBuffers") == capture,
                    "Direct Minecraft field readers see the secondary target and buffers");
            check(get(cameraOwner, "mainCamera") == secondaryCamera && get(cameraOwner, "lightTexture") == secondaryLight,
                    "Direct GameRenderer field readers see the secondary camera and lightmap");
            check(get(cameraOwner, "renderBuffers") == capture && (float)get(cameraOwner, "renderDistance") == 64,
                    "GameRenderer's retained buffers and fog distance belong to the secondary scene");
            Runnable nested = ((ViewSceneContextAccess)client).gadgetsngizmos$useViewContext(
                    mainTarget, primary, mainCamera, mainLight, 32);
            nested.run();
            check(get(client, "mainRenderTarget") == secondaryTarget && get(cameraOwner, "mainCamera") == secondaryCamera,
                    "Closing an inner context restores its enclosing secondary scene");
            throw new RenderFailure();
        }catch(RenderFailure expected){
            // A renderer may fail after changing every direct context field
        }finally{
            restore.run();
        }
        check(get(client, "mainRenderTarget") == mainTarget && get(client, "renderBuffers") == primary,
                "A failed render restores the player's target and buffers");
        check(get(cameraOwner, "mainCamera") == mainCamera && get(cameraOwner, "lightTexture") == mainLight
                        && get(cameraOwner, "renderBuffers") == primary && (float)get(cameraOwner, "renderDistance") == 192,
                "A failed render restores all retained GameRenderer fields");
    }

    // Late layers receive the secondary view's completion before the primary event resumes.
    private static void completedCapture(RenderBuffers primary, RenderBuffers capture) throws Exception{
        var unsafeField = sun.misc.Unsafe.class.getDeclaredField("theUnsafe"); unsafeField.setAccessible(true);
        var unsafe = (sun.misc.Unsafe)unsafeField.get(null);
        Class<?> type = hook("ViewSceneLevelRendererMixin", net.minecraft.client.renderer.LevelRenderer.class);
        Object renderer = unsafe.allocateInstance(type);
        Camera camera = new Camera();
        var view = new org.joml.Matrix4f().rotationY(.7F);
        var projection = new org.joml.Matrix4f().perspective(1.2F, 1.6F, .05F, 1024);
        var frustum = new net.minecraft.client.renderer.culling.Frustum(view, projection);
        set(renderer, "renderBuffers", capture); set(renderer, "cullingFrustum", frustum); set(renderer, "ticks", 42);
        var complete = type.getDeclaredMethod("finishCaptureStages", net.minecraft.client.DeltaTracker.class,
                boolean.class, Camera.class, GameRenderer.class, LightTexture.class, org.joml.Matrix4f.class,
                org.joml.Matrix4f.class, org.spongepowered.asm.mixin.injection.callback.CallbackInfo.class);
        complete.setAccessible(true);
        Access.completion = null;
        Access.capture = primary;
        complete.invoke(renderer, null, false, camera, null, null, view, projection, null);
        check(Access.completion == null, "Another view's renderer cannot complete the active capture");
        Access.capture = capture;
        boolean[] bound = {false};
        Access.target = new RenderTarget(false){
            @Override public void bindWrite(boolean viewport){ bound[0] = true; }
        };
        try{
            complete.invoke(renderer, null, false, camera, null, null, view, projection, null);
            var stage = Access.completion;
            check(bound[0] && stage != null, "A completed direct capture binds its target before late layers draw");
            check(stage.stage() == net.neoforged.neoforge.client.event.RenderLevelStageEvent.Stage.AFTER_LEVEL,
                    "Direct captures deliver the completion normally emitted by GameRenderer");
            check(stage.renderer() == renderer && stage.camera() == camera && stage.frustum() == frustum,
                    "The completion belongs to the secondary renderer, camera and culling frustum");
            check(stage.view() == view && stage.projection() == projection && stage.ticks() == 42,
                    "Late layers keep the secondary matrices and render clock");
            Access.completion = null; Access.capture = null; Access.target = null;
            complete.invoke(renderer, null, false, camera, null, null, view, projection, null);
            check(Access.completion == null, "Primary GameRenderer rendering does not receive a duplicate completion");
        }finally{ Access.capture = null; Access.target = null; Access.completion = null; }
    }

    private static Object get(Object owner, String name) throws Exception{
        var field = owner.getClass().getDeclaredField(name); field.setAccessible(true);
        return field.get(owner);
    }

    private static void set(Object owner, String name, Object value) throws Exception{
        var field = owner.getClass().getDeclaredField(name); field.setAccessible(true);
        field.set(owner, value);
    }

    private static final class RenderFailure extends RuntimeException{}

    private static void primaryEffects(RenderBuffers capture) throws Exception{
        for(String[] entry : new String[][]{{"ViewScenePostEffectsMixin", "primaryScreenEffects"},
                {"ViewSceneEmbersDepthMixin", "primaryParticleDepth"}}){
            Class<?> type = hook(entry[0]);
            var handler = type.getDeclaredMethod(entry[1], org.spongepowered.asm.mixin.injection.callback.CallbackInfo.class);
            handler.setAccessible(true);
            Access.capture = capture;
            var callback = new org.spongepowered.asm.mixin.injection.callback.CallbackInfo("secondary", true);
            handler.invoke(null, callback);
            check(callback.isCancelled(), "Secondary scenes cannot replace shared screen-effect resources: " + entry[0]);
            Access.capture = null;
            callback = new org.spongepowered.asm.mixin.injection.callback.CallbackInfo("primary", true);
            handler.invoke(null, callback);
            check(!callback.isCancelled(), "Primary screen effects remain enabled: " + entry[0]);
        }
    }

    // Use the installed Iris implementation to check its concrete unshaded contract and mutable state
    private static void shaderState() throws Exception{
        Class<?> type = Class.forName("net.irisshaders.iris.shaderpack.materialmap.WorldRenderingSettings");
        Object settings = type.getField("INSTANCE").get(null);
        var fields = new java.util.LinkedHashMap<java.lang.reflect.Field, Object>();
        for(var field : type.getDeclaredFields()){
            if(java.lang.reflect.Modifier.isStatic(field.getModifiers())) continue;
            field.setAccessible(true); fields.put(field, field.get(settings));
        }
        Object pipeline = ViewShaderCompat.capturePipeline(settings);
        check(pipeline.getClass().getName().equals("net.irisshaders.iris.pipeline.VanillaRenderingPipeline"),
                "Camera rendering uses Iris's real vanilla pipeline, including concrete type checks");
        check(ViewShaderCompat.capturePipeline(settings) == pipeline, "Camera pipeline allocation is retained across frames");
        for(var entry : fields.entrySet()) check(java.util.Objects.equals(entry.getValue(), entry.getKey().get(settings)),
                "Creating a camera pipeline preserves Iris world setting " + entry.getKey().getName());
        type = Class.forName("net.irisshaders.iris.uniforms.CapturedRenderingState");
        Object state = type.getField("INSTANCE").get(null);
        var matrix = new org.joml.Matrix4f().translation(1, 2, 3);
        type.getMethod("setGbufferModelView", org.joml.Matrix4fc.class).invoke(state, matrix);
        Class<?> immediate = Class.forName("net.irisshaders.iris.vertices.ImmediateState");
        @SuppressWarnings("unchecked")
        ThreadLocal<Boolean> extension = (ThreadLocal<Boolean>)immediate.getField("skipExtension").get(null);
        boolean prevExtension = extension.get();
        Runnable restore = ViewShaderState.save();
        try{
            matrix.translation(9, 8, 7);
            extension.set(!prevExtension);
        }finally{
            restore.run();
        }
        var restored = (org.joml.Matrix4fc)type.getMethod("getGbufferModelView").invoke(state);
        check(new org.joml.Matrix4f().translation(1, 2, 3).equals(restored),
                "Restoring uniforms recovers matrix contents changed through a retained reference");
        check(extension.get() == prevExtension, "Final ThreadLocal shader flags are restored for the render thread");
    }

    private static void veilScope(RenderBuffers capture) throws Exception{
        Class<?> dynamic = hook("ViewSceneVeilBuffersMixin");
        Object buffers = dynamic.getDeclaredConstructor().newInstance();
        var enabled = dynamic.getDeclaredMethod("isEnabled"); enabled.setAccessible(true);
        Class<?> level = hook("ViewSceneVeilLevelMixin");
        var clear = level.getDeclaredMethod("retainPrimaryLevel", org.spongepowered.asm.mixin.injection.callback.CallbackInfo.class);
        clear.setAccessible(true);
        var lighting = level.getDeclaredMethod("retainPrimaryLighting", org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable.class);
        lighting.setAccessible(true);
        Access.capture = capture;
        Access.optimized = true;
        check(Boolean.FALSE.equals(enabled.invoke(buffers)), "Secondary views cannot reuse global deferred attachments");
        var callback = new org.spongepowered.asm.mixin.injection.callback.CallbackInfo("clearLevel", true);
        clear.invoke(null, callback);
        check(callback.isCancelled(), "Creating a secondary LevelRenderer cannot delete the primary world's allocations");
        var result = new org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<Boolean>("drawLights", true);
        lighting.invoke(null, result);
        check(result.isCancelled() && !result.getReturnValue(), "Secondary views skip deferred lighting without selecting perspective terrain collection");
        Access.capture = null;
        check(Boolean.TRUE.equals(enabled.invoke(buffers)), "Primary deferred rendering resumes after capture");
        result = new org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<Boolean>("drawLights", true);
        lighting.invoke(null, result);
        check(!result.isCancelled(), "Primary deferred lighting resumes after capture");
        callback = new org.spongepowered.asm.mixin.injection.callback.CallbackInfo("clearLevel", true);
        clear.invoke(null, callback);
        check(!callback.isCancelled(), "Leaving the primary world still releases Veil allocations");
    }

    private static void targetGetters(RenderBuffers primary, RenderBuffers capture) throws Exception{
        Class<?> type = hook("ViewSceneTargetMixin");
        Object instance = type.getDeclaredConstructor().newInstance();
        var buffers = type.getDeclaredMethod("renderBuffers"); buffers.setAccessible(true);
        var target = type.getDeclaredMethod("getMainRenderTarget"); target.setAccessible(true);
        var transparency = type.getDeclaredMethod("useShaderTransparency"); transparency.setAccessible(true);
        RenderTarget outer = new RenderTarget(false){}, secondary = new RenderTarget(false){};
        Access.capture = capture; Access.target = secondary;
        Access.optimized = primary;
        check(buffers.invoke(instance) == capture, "A replaced Minecraft getter still selects the camera buffers");
        Access.optimized = outer;
        check(target.invoke(instance) == secondary, "A replaced Minecraft getter still selects the camera framebuffer");
        Access.optimized = true;
        check(Boolean.FALSE.equals(transparency.invoke(null)), "Main-world transparency targets remain outside captures");
        Access.capture = null; Access.target = null;
        Access.optimized = primary;
        check(buffers.invoke(instance) == primary, "Normal Minecraft buffer replacements are preserved");
        Access.optimized = outer;
        check(target.invoke(instance) == outer, "Normal Minecraft framebuffer replacements are preserved");
        Access.optimized = true;
        check(Boolean.TRUE.equals(transparency.invoke(null)), "Normal main-world transparency is preserved");
    }

    // The standalone JVM has no mixin accessors, so dispose test allocations through their fields
    private static void close(RenderBuffers buffers) throws Exception{
        buffers.fixedBufferPack().close();
        SectionBufferBuilderPack pack;
        while((pack = buffers.sectionBufferPool().acquire()) != null) pack.close();
        var outlines = OutlineBufferSource.class.getDeclaredField("outlineBufferSource"); outlines.setAccessible(true);
        for(var source : new MultiBufferSource.BufferSource[]{buffers.bufferSource(), buffers.crumblingBufferSource(),
                (MultiBufferSource.BufferSource)outlines.get(buffers.outlineBufferSource())}){
            var shared = MultiBufferSource.BufferSource.class.getDeclaredField("sharedBuffer"); shared.setAccessible(true);
            ((ByteBufferBuilder)shared.get(source)).close();
            var fixed = MultiBufferSource.BufferSource.class.getDeclaredField("fixedBuffers"); fixed.setAccessible(true);
            for(Object storage : ((Map<?, ?>)fixed.get(source)).values()) ((ByteBufferBuilder)storage).close();
        }
    }

    private static boolean closed(SectionBufferBuilderPack pack){
        for(RenderType layer : RenderType.chunkBufferLayers()){
            try{ pack.buffer(layer).discard(); return false; }
            catch(IllegalStateException expected){}
        }
        return true;
    }

    // Apply the real MixinExtras wrapper to getters whose body already returns an optimized source
    private static Class<?> hook(String simpleName) throws Exception{
        return hook(simpleName, Object.class);
    }

    private static Class<?> hook(String simpleName, Class<?> superclass) throws Exception{
        String name = "com.rieno.gadgetsandgizmos.lib.mixin." + simpleName;
        ClassLoader parent = ViewSceneBufferChecks.class.getClassLoader();
        var node = new ClassNode();
        try(var stream = parent.getResourceAsStream(name.replace('.', '/') + ".class")){
            new ClassReader(stream).accept(node, 0);
        }
        node.access &= ~Opcodes.ACC_ABSTRACT;
        if(superclass != Object.class){
            node.superName = Type.getInternalName(superclass);
            node.methods.removeIf(method -> method.name.equals("<init>") || (method.access & Opcodes.ACC_ABSTRACT) != 0);
        }
        for(var method : node.methods) for(var instruction : method.instructions){
            if(instruction instanceof MethodInsnNode call && call.owner.endsWith("/ViewSceneRenderer"))
                call.owner = Access.class.getName().replace('.', '/');
            if(instruction instanceof MethodInsnNode call && call.owner.equals("net/neoforged/neoforge/client/ClientHooks")
                    && call.name.equals("dispatchRenderStage")) call.owner = Type.getInternalName(Access.class);
        }
        for(var handler : List.copyOf(node.methods)){
            if(handler.visibleAnnotations == null) continue;
            for(var annotation : handler.visibleAnnotations){
                if(!annotation.desc.endsWith("/WrapMethod;")) continue;
                String getter = null;
                for(int idx = 0; idx < annotation.values.size(); idx += 2){
                    if(annotation.values.get(idx).equals("method")) getter = ((List<?>)annotation.values.get(idx + 1)).getFirst().toString();
                }
                if(getter == null || getter.equals("acquire") || getter.equals("release")) continue;
                Type result = Type.getReturnType(handler.desc);
                var body = new MethodNode(Opcodes.ACC_PUBLIC | (handler.access & Opcodes.ACC_STATIC), getter,
                        Type.getMethodDescriptor(result), null, null);
                body.instructions.add(new MethodInsnNode(Opcodes.INVOKESTATIC, Type.getInternalName(Access.class),
                        "optimizedGetter", "()Ljava/lang/Object;", false));
                if(result.equals(Type.BOOLEAN_TYPE)){
                    body.instructions.add(new TypeInsnNode(Opcodes.CHECKCAST, "java/lang/Boolean"));
                    body.instructions.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/Boolean", "booleanValue", "()Z", false));
                }else body.instructions.add(new TypeInsnNode(Opcodes.CHECKCAST, result.getInternalName()));
                body.instructions.add(new InsnNode(result.getOpcode(Opcodes.IRETURN)));
                node.methods.add(body);
                new WrapMethodStage.Wrapper(new WrapMethodStage.Vanilla(body), handler, Type.getType(Operation.class), List.of())
                        .apply(node, new LinkedHashSet<>());
            }
        }
        var writer = new ClassWriter(ClassWriter.COMPUTE_FRAMES | ClassWriter.COMPUTE_MAXS); node.accept(writer);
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
        private static RenderBuffers capture;
        private static RenderTarget target;
        private static Object optimized;
        private static int calls;
        private static Completion completion;
        public static RenderBuffers captureBuffers(){ return capture; }
        public static RenderTarget captureTarget(){ return target; }
        public static boolean isCapturing(){ return capture != null; }
        public static Object optimizedGetter(){ calls++; return optimized; }
        public static void dispatchRenderStage(net.neoforged.neoforge.client.event.RenderLevelStageEvent.Stage stage,
                net.minecraft.client.renderer.LevelRenderer renderer, com.mojang.blaze3d.vertex.PoseStack stack,
                org.joml.Matrix4f view, org.joml.Matrix4f projection, int ticks, Camera camera,
                net.minecraft.client.renderer.culling.Frustum frustum){
            completion = new Completion(stage, renderer, view, projection, ticks, camera, frustum);
        }
    }

    private record Completion(net.neoforged.neoforge.client.event.RenderLevelStageEvent.Stage stage,
                              net.minecraft.client.renderer.LevelRenderer renderer, org.joml.Matrix4f view,
                              org.joml.Matrix4f projection, int ticks, Camera camera,
                              net.minecraft.client.renderer.culling.Frustum frustum){}

    private static void check(boolean value, String message){
        if(!value) throw new AssertionError(message);
        checks++;
    }
}
