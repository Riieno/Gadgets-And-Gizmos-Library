package com.rieno.gadgetsandgizmos.lib.client.view;



/*--------------------------------------------------------##---------------------------------------------------------

=======================================================================================================================
                                                        IMPORTS
=======================================================================================================================

------------------------------------------------------------##-----------------------------------------------------*/

import com.rieno.gadgetsandgizmos.lib.client.render.HologramRenderScope;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.logging.LogUtils;
import com.rieno.gadgetsandgizmos.lib.client.render.SceneRenderTargets;
import com.rieno.gadgetsandgizmos.lib.client.render.SceneRenderTypes;
import com.rieno.gadgetsandgizmos.lib.client.render.RenderSurfaceVisibility;
import com.rieno.gadgetsandgizmos.lib.client.render.SectionUpdateQueue;
import com.rieno.gadgetsandgizmos.lib.view.ViewPose;
import com.rieno.gadgetsandgizmos.lib.view.ViewRefreshSchedule;
import com.rieno.gadgetsandgizmos.lib.view.ViewRefreshBudget;
import com.rieno.gadgetsandgizmos.lib.view.ViewFeedResolution;
import com.rieno.gadgetsandgizmos.lib.view.ViewReference;
import com.rieno.gadgetsandgizmos.lib.view.ViewSource;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import com.rieno.gadgetsandgizmos.lib.client.render.ClientViewOwnership;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderBuffers;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.bus.api.EventPriority;
import com.rieno.gadgetsandgizmos.lib.compat.OptionalSubscriber;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import net.minecraft.client.DeltaTracker;

import java.util.LinkedHashMap;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Map;
import java.util.function.IntSupplier;

// Capture bounded live world views and share their textures across display surfaces
@OptionalSubscriber(modid = "gadgetsngizmos", value = Dist.CLIENT)
public final class ViewSceneRenderer{
    private static com.rieno.gadgetsandgizmos.lib.view.ViewCaptureProfile profile =
            com.rieno.gadgetsandgizmos.lib.view.ViewCaptureProfile.DEFAULT;

    // Apply per-consumer bounds while retaining one shared scene per camera
    public static void withProfile(com.rieno.gadgetsandgizmos.lib.view.ViewCaptureProfile limits, Runnable draw){
        var prev = profile;
        profile = java.util.Objects.requireNonNull(limits);
        try{ draw.run(); }finally{ profile = prev; }
    }

    static com.rieno.gadgetsandgizmos.lib.view.ViewCaptureProfile profile(){ return profile; }
/*--------------------------------------------------------##---------------------------------------------------------

=======================================================================================================================
                                                            CONSTANTS
=======================================================================================================================

------------------------------------------------------------##-----------------------------------------------------*/

    private static final int MAX_SOURCES = 8;
    private static final long IDLE_TIMEOUT = 30_000_000_000L;
    private static Integration integration = new Integration(){};
    private static boolean integrationRegistered;
    private static IntSupplier resolution = () -> 320;
    private static IntSupplier renderDistance = () -> 6;
    private static final float PROJECTION_DISTANCE = 1024;
    private static IntSupplier minimumRefreshRate = () -> 10;
    // Retain paused scenes within the source limit so visibility changes reuse their terrain
    private static final Map<ViewReference, Capture> CAPTURES = new LinkedHashMap<>();
    private static final ViewRefreshBudget BUDGET = new ViewRefreshBudget();
    // Redirect distant terrain without replacing the near scene's framebuffer
    private static RenderTarget lodTarget;
    private static @Nullable ClientLevel owningLevel;
    private static @Nullable Capture active;
    private static @Nullable ViewPose pose;
    private static @Nullable net.minecraft.world.entity.Entity viewEntity;
    private static long frame;
    private static long nextId;
    private static @Nullable ViewReference retiring;

/*--------------------------------------------------------##---------------------------------------------------------

=======================================================================================================================
                                                            FUNCTIONS
=======================================================================================================================

------------------------------------------------------------##-----------------------------------------------------*/

    // Install moving-world rendering without loading its classes in a vanilla client
    public static void register(Integration val){
        if(integrationRegistered) throw new IllegalStateException("View rendering integration already registered");
        integration = java.util.Objects.requireNonNull(val);
        integrationRegistered = true;
    }
    // Identify the active scene without exposing its internal allocations
    public static @Nullable Object captureKey(){ return isCapturing() ? active : null; }
    // Optional renderers own only the additional resources needed for each scene
    public interface Integration{
        default boolean isRendering(){ return false; }
        default boolean isPlotPosition(ClientLevel level, BlockPos pos){ return false; }
        default void prepare(Object scene){}
        default void resize(Object scene){}
        default void release(Object scene){}
        default void render(Object scene, RenderTarget target, float distance, ViewPose lens,
                            DeltaTracker tracker, Matrix4f projection){
            Minecraft mc = Minecraft.getInstance();
            Matrix4f view = new Matrix4f().rotation(new Quaternionf(lens.orientation()).conjugate());
            RenderSystem.setProjectionMatrix(projection, com.mojang.blaze3d.vertex.VertexSorting.DISTANCE_TO_ORIGIN);
            target.setClearColor(0, 0, 0, 1);
            target.clear(Minecraft.ON_OSX);
            target.bindWrite(true);
            mc.levelRenderer.prepareCullFrustum(lens.position(), view, projection);
            mc.levelRenderer.renderLevel(tracker, false, captureCamera(), mc.gameRenderer,
                    captureLightmap(), view, projection);
        }
    }

    // Prevent construction of the capture facade
    private ViewSceneRenderer(){}
    // Supply a live client setting for each active feed's minimum update cadence
    public static void setMinimumRefreshRate(IntSupplier supplier){
        minimumRefreshRate = java.util.Objects.requireNonNull(supplier);
    }
    // Supply a live longest-edge resolution for ACC displays and tablet camera feeds
    public static void setResolution(IntSupplier supplier){
        resolution = java.util.Objects.requireNonNull(supplier);
    }
    // Supply the terrain distance in chunks for local and streamed feeds.
    public static void setRenderDistance(IntSupplier supplier){
        renderDistance = java.util.Objects.requireNonNull(supplier);
    }
    static int configuredRenderDistance(){
        return com.rieno.gadgetsandgizmos.lib.view.ViewSceneStreams.clampRenderDistance(renderDistance.getAsInt());
    }
    // Expose the isolated lightmap to vanilla and optional terrain renderers
    public static @Nullable LightTexture captureLightmap(){ return isCapturing() ? active.lightmap : null; }
    // Keep camera overrides on the render thread while asynchronous meshes compile
    public static boolean isCapturing(){ return active != null && RenderSystem.isOnRenderThread(); }

    // Supply the target override only during a secondary scene render
    public static @Nullable RenderTarget captureTarget(){ return isCapturing() ? (lodTarget == null ? active.target : lodTarget) : null; }
    // Route optional distant terrain into its small retained layer
    static void lodTarget(RenderTarget target){ lodTarget = target; }
    // Keep Veil and other secondary scene integrations away from pending player geometry
    public static @Nullable RenderBuffers captureBuffers(){ return isCapturing() ? active.buffers : null; }
    // Supply the camera override only during a secondary scene render
    public static @Nullable Camera captureCamera(){
        return !isCapturing() ? null : active.camera;
    }
    // Supply the lens override only during a secondary scene render
    public static @Nullable ViewPose capturePose(){ return isCapturing() ? pose : null; }
    // Preserve the body while excluding the source entity's head and equipment
    public static boolean hidesHead(net.minecraft.world.entity.Entity entity){
        return isCapturing() && entity != null && entity == viewEntity;
    }
    // Limit secondary terrain and entity draws without changing the player's options
    public static float captureDistance(){ return active == null ? configuredRenderDistance() * 16F : active.distance; }
    // Keep celestial geometry inside the projection while terrain remains bounded independently
    public static float projectionDistance(){ return PROJECTION_DISTANCE; }
    // Identify renderers whose terrain storage belongs to a secondary scene
    public static boolean ownsRenderer(LevelRenderer renderer){
        if(active != null && active.renderer == renderer) return true;
        if(CAPTURES.isEmpty()) return false;
        for(Capture capture : CAPTURES.values()){
            if(capture.renderer == renderer) return true;
        }
        return false;
    }
    // Retire cached meshes when the player's renderer reloads shaders or resources
    public static void invalidateScenes(LevelRenderer src){
        if(ownsRenderer(src)) return;
        CAPTURES.values().forEach(capture -> capture.reload = true);
    }
    // Keep independent terrain meshes current when the main client receives block updates
    public static void updateSection(LevelRenderer src, int x, int y, int z){
        if(CAPTURES.isEmpty() || ownsRenderer(src)) return;
        if(integration.isPlotPosition(owningLevel, new BlockPos(x << 4, y << 4, z << 4))) return;
        for(Capture capture : CAPTURES.values()){
            if(capture.renderer != null) capture.sections.add(x, y, z, false);
        }
    }
    // Forward a section range only while a secondary scene owns terrain meshes
    public static void updateSections(LevelRenderer src, int minX, int minY, int minZ,
                                      int maxX, int maxY, int maxZ){
        if(CAPTURES.isEmpty() || ownsRenderer(src)) return;
        for(int x = minX; x <= maxX; x++){
            for(int y = minY; y <= maxY; y++){
                for(int z = minZ; z <= maxZ; z++){
                    updateSection(src, x, y, z);
                }
            }
        }
    }
    // Notify independent occlusion graphs when another client chunk becomes available
    public static void updateChunk(LevelRenderer src, ChunkPos pos){
        if(CAPTURES.isEmpty() || ownsRenderer(src)) return;
        for(Capture capture : CAPTURES.values()){
            if(capture.renderer != null) capture.renderer.onChunkLoaded(pos);
        }
    }
    // Queue a source and return its most recently completed texture
    public static @Nullable ResourceLocation request(ViewReference ref, int width, int height){
        return request(ref, width, height, true);
    }
    // Renew cached GUI demand without changing target dimensions or allocating another scene
    static void keepVisible(ViewReference ref, int width, int height){
        if(!HologramRenderScope.isActive()) request(ref,width,height,true);
    }
    static void keepRetained(ViewReference ref){
        if(HologramRenderScope.isActive()) return;
        Capture capture = CAPTURES.get(ref);
        if(capture != null) capture.request();
    }
    // World surfaces rely on their actual depth-tested draw rather than a render callback alone
    private static @Nullable ResourceLocation request(ViewReference ref, int width, int height, boolean visible){
        if(HologramRenderScope.isActive()) return null;
        Minecraft mc = Minecraft.getInstance();
        if(ClientViewOwnership.isReserved()){
            Capture capture = CAPTURES.get(ref);
            if(capture == null) return null;
            capture.request();
            return capture.ready ? capture.texture : null;
        }
        if(isCapturing() || mc.level == null) return null;
        ViewSceneRequests.requested(ref, width, height);
        var source = StreamedViewClient.resolve(ref, mc.level);
        Capture capture = CAPTURES.get(ref);
        if(source == null){
            if(capture == null || !capture.retainLocalFrame(System.nanoTime())) return null;
            capture.request();
            return capture.texture;
        }
        if(capture == null){
            if(CAPTURES.size() >= MAX_SOURCES){
                var oldest = CAPTURES.entrySet().stream()
                        .filter(entry -> frame - entry.getValue().requested > 2)
                        .min(Comparator.comparingLong(entry -> entry.getValue().requested)).orElse(null);
                if(oldest != null) retiring = oldest.getKey();
                return null;
            }
            // Requests retain metadata; GPU and native storage are allocated after the level draw
            capture = new Capture();
            CAPTURES.put(ref, capture);
        }
        capture.streamed = StreamedViewClient.isStreamed(source);
        capture.request();
        if(visible) capture.visibleRequested = frame;
        quality(capture, width, height);
        return capture.ready ? capture.texture : null;
    }

    private static void quality(Capture capture, int width, int height){
        capture.demand.request(frame, width, height,
                Math.min(capture.streamed ? 256 : profile.maximumResolution(), Math.clamp(resolution.getAsInt(), 64, 2048)),
                Math.min(capture.streamed ? 10 : profile.maximumRefreshRate(), Math.clamp(minimumRefreshRate.getAsInt(), 1, 60)));
        capture.width = capture.demand.width();
        capture.height = capture.demand.height();
    }
    // Draw the framebuffer with its native vertical texture orientation
    public static boolean drawFitted(ViewReference ref, int width, int height, float z,
                                     PoseStack stack, MultiBufferSource buffers){
        ResourceLocation texture = request(ref, width, height);
        Capture capture = CAPTURES.get(ref);
        if(texture == null || capture == null || capture.target == null) return false;
        var viewport = fittedViewport(ref, width, height);
        stack.pushPose();
        stack.translate(viewport.x(), viewport.y(), 0);
        drawTexture(capture.surface, viewport.width(), viewport.height(), z, stack, buffers);
        stack.popPose();
        return true;
    }
    // Return the image bounds without the letterbox bars
    public static Viewport fittedViewport(ViewReference ref, int width, int height){
        Capture capture = CAPTURES.get(ref);
        if(capture == null || capture.target == null) return new Viewport(0, 0, width, height);
        double scale = Math.min(width / (double) capture.target.width, height / (double) capture.target.height);
        float w = (float)(capture.target.width * scale), h = (float)(capture.target.height * scale);
        return new Viewport((width - w) / 2, (height - h) / 2, w, h);
    }
    public record Viewport(float x, float y, float width, float height){}
    // Draw the framebuffer with its native vertical texture orientation
    public static boolean draw(ViewReference ref, int width, int height, float z,
                               PoseStack stack, MultiBufferSource buffers){
        ResourceLocation texture = request(ref, width, height);
        if(texture == null) return false;
        drawTexture(CAPTURES.get(ref).surface, width, height, z, stack, buffers);
        return true;
    }
    // Refresh a world-mounted feed only while any of its surfaces passes the player's depth test
    public static boolean drawVisible(ViewReference ref, int width, int height, float z,
                                      PoseStack stack, MultiBufferSource buffers){
        ResourceLocation texture = request(ref, width, height, false);
        if(texture == null) return false;
        Capture capture = CAPTURES.get(ref);
        drawTexture(capture.visibility.track(capture.surface), width, height, z, stack, buffers);
        return true;
    }
    // Fit visible world feeds with the same captured aspect ratio as GUI previews
    public static boolean drawVisibleFitted(ViewReference ref, int width, int height, float z,
                                            PoseStack stack, MultiBufferSource buffers){
        return drawVisibleFitted(ref, width, height, z, stack, buffers, -1);
    }
    // A supplied lightmap value makes the captured image follow its host surface's ambient light.
    public static boolean drawVisibleFitted(ViewReference ref, int width, int height, float z,
                                            PoseStack stack, MultiBufferSource buffers, int light){
        ResourceLocation texture = request(ref, width, height, false);
        Capture capture = CAPTURES.get(ref);
        if(texture == null || capture == null || capture.target == null) return false;
        var viewport = fittedViewport(ref, width, height);
        stack.pushPose();
        try{
            stack.translate(viewport.x(), viewport.y(), 0);
            drawTexture(capture.visibility.track(light < 0 ? capture.surface : capture.litSurface), viewport.width(), viewport.height(), z, stack, buffers, light);
        }finally{ stack.popPose(); }
        return true;
    }
    // Share quad geometry while fitted surfaces retain the captured aspect ratio
    private static void drawTexture(RenderType surface, float width, float height, float z,
                                    PoseStack stack, MultiBufferSource buffers){
        drawTexture(surface, width, height, z, stack, buffers, -1);
    }
    private static void drawTexture(RenderType surface, float width, float height, float z,
                                    PoseStack stack, MultiBufferSource buffers, int light){
        var vertices = buffers.getBuffer(surface);
        Matrix4f matrix = stack.last().pose();
        vertices.addVertex(matrix, 0, 0, z).setColor(-1).setUv(0, 1).setLight(light);
        vertices.addVertex(matrix, 0, height, z).setColor(-1).setUv(0, 0).setLight(light);
        vertices.addVertex(matrix, width, height, z).setColor(-1).setUv(1, 0).setLight(light);
        vertices.addVertex(matrix, width, 0, z).setColor(-1).setUv(1, 1).setLight(light);
    }
    // Advance demand tracking even when the client is displaying a menu without a world draw
    @SubscribeEvent
    public static void render(RenderFrameEvent.Pre evt){
        if(isCapturing()) return;
        Minecraft mc = Minecraft.getInstance();
        frame++;
        if(owningLevel != mc.level){
            clear();
            owningLevel = mc.level;
        }
    }
    // Finish the primary world, shader composites and GUI before rendering any secondary world
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void render(RenderFrameEvent.Post evt){
        if(isCapturing()) return;
        Minecraft mc = Minecraft.getInstance();
        if(integration.isRendering()) return;
        if(mc.level != null && ClientViewOwnership.isReserved()) return;
        // Retire idle feeds before drawing, after checking whether the previous frame renewed them
        if(retiring != null){
            Capture prev = CAPTURES.get(retiring);
            if(prev != null && frame - prev.requested > 2){
                CAPTURES.remove(retiring);
                prev.close();
            }
            retiring = null;
        }
        long now = System.nanoTime();
        StreamedViewClient.pruneIdle();
        ViewLodCompat.isEnabled();
        CAPTURES.entrySet().removeIf(entry -> {
            if(now - entry.getValue().lastRequested < IDLE_TIMEOUT
                    && (entry.getValue().retainLocalFrame(now) || StreamedViewClient.peek(entry.getKey(), mc.level) != null)) return false;
            entry.getValue().close();
            return true;
        });
        if(mc.level == null || mc.player == null || mc.gameMode == null) return;
        int rate = Math.clamp(minimumRefreshRate.getAsInt(), 1, 60);
        var visible = new ArrayList<Map.Entry<ViewReference, Capture>>();
        var due = new ArrayList<PendingCapture>();
        for(var entry : CAPTURES.entrySet()){
            Capture capture = entry.getValue();
            if(frame - capture.requested > 2) continue;
            if(capture.ready && frame - capture.visibleRequested > 2 && !capture.visibility.isVisible()) continue;
            visible.add(entry);
        }
        for(int idx = 0; idx < visible.size(); idx++){
            var entry = visible.get(idx);
            Capture capture = entry.getValue();
            int captureRate = capture.demand.rate();
            if(!capture.schedule.ready(now, captureRate)) continue;
            long phase = (1_000_000_000L / captureRate) * idx / visible.size();
            due.add(new PendingCapture(entry.getKey(), capture, phase));
        }
        int allowance = BUDGET.allowance(now, visible.size(), rate);
        due.sort(Comparator.comparingLong(val -> val.capture.schedule.deadline()));
        for(PendingCapture val : due){
            if(allowance == 0) break;
            ViewSource src = StreamedViewClient.peek(val.ref, mc.level);
            if(src == null) continue;
            capture(mc, val.capture, src, evt, val.phase);
            allowance--;
        }
    }
    // Draw the retained distant background before near terrain writes its normal depth
    public static void renderLods(Matrix4f view, Matrix4f projection){
        if(!isCapturing() || active.foreignDimension || active.lodFrame == frame || !ViewLodCompat.isEnabled()) return;
        active.lodFrame = frame;
        ViewLodCompat.render(active, view, projection, Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(true));
    }

    // Scope renderer, atmosphere and lightmap changes to one secondary scene
    private static void capture(Minecraft mc, Capture capture, ViewSource src, RenderFrameEvent.Post evt, long phase){
        capture.streamed = StreamedViewClient.isStreamed(src);
        int availableDistance = capture.streamed ? StreamedViewClient.renderDistance(src) : mc.options.getEffectiveRenderDistance();
        capture.distance = Math.min(configuredRenderDistance(), Math.max(1, availableDistance)) * 16F;
        net.minecraft.client.multiplayer.ClientLevel playerLevel = mc.level;
        var sceneLevel = StreamedViewClient.level(src);
        if(sceneLevel == null) return;
        capture.foreignDimension = !sceneLevel.dimension().equals(playerLevel.dimension());
        mc.level = sceneLevel;
        RenderTarget mainTarget = mc.getMainRenderTarget();
        Runnable restoreEnvironment = ViewSceneEnvironment.save();
        LevelRenderer prevRenderer = mc.levelRenderer;
        Quaternionf orientation = mc.getEntityRenderDispatcher().cameraOrientation();
        Quaternionf prevOrientation = orientation == null ? null : new Quaternionf(orientation);
        Matrix4f prevProjection = new Matrix4f(RenderSystem.getProjectionMatrix());
        var prevSorting = RenderSystem.getVertexSorting();
        var modelView = RenderSystem.getModelViewStack();
        modelView.pushMatrix();
        mc.getProfiler().push("remote_view");
        long started = System.nanoTime();
        // Use the same interpolation time as Sable's moving terrain, including while paused
        float partialTick = evt.getPartialTick().getGameTimeDeltaPartialTick(true);
        active = capture;
        Runnable restoreTargets = () -> {};
        Runnable restoreContext = () -> {};
        Runnable restorePipeline = () -> {};
        try{
            restorePipeline = ViewShaderCompat.useCapturePipeline();
            capture.allocate(mainTarget);
            if(capture.target.width != capture.width || capture.target.height != capture.height
                    || !SceneRenderTargets.hasMatchingDepth(capture.target, mainTarget)){
                capture.resize(mainTarget);
            }
            restoreContext = ((ViewSceneContextAccess) mc).gadgetsngizmos$useViewContext(
                    capture.target, capture.buffers, capture.camera, capture.lightmap, capture.distance);
            ViewShaderState.beginCapture();
            capture.lightmap.tick();
            capture.lightmap.updateLightTexture(partialTick);
            capture.lightmap.turnOnLightLayer();
            src.updateViewEffects(partialTick);
            viewEntity = src.viewEntity();
            pose = src.viewPose(partialTick, capture.width / (double) capture.height);
            capture.target.bindWrite(true);
            capture.camera.setup(mc.level, src.viewEntity() == null ? mc.player : src.viewEntity(), false, false,
                    partialTick);
            ((ViewCameraAccess) capture.camera).gadgetsngizmos$applyView(pose);
            if(capture.reload || capture.renderLevel != sceneLevel){
                capture.releaseScene();
                capture.reload = false;
            }
            if(capture.renderer == null){
                capture.renderer = new LevelRenderer(mc, mc.getEntityRenderDispatcher(),
                        mc.getBlockEntityRenderDispatcher(), capture.buffers);
                ((ViewSceneWorldAccess) mc).gadgetsngizmos$swapViewRenderer(capture.renderer);
                StreamedViewClient.bind(src, capture.renderer);
                capture.renderer.setLevel(mc.level);
                capture.renderLevel = sceneLevel;
            }else{
                ((ViewSceneWorldAccess) mc).gadgetsngizmos$swapViewRenderer(capture.renderer);
            }
            ViewSceneAccess scene = (ViewSceneAccess) capture.renderer;
            scene.gadgetsngizmos$prepareView(pose.position());
            // Apply coalesced updates only after this scene owns the renderer and Sable context
            capture.sections.drain((x, y, z, immediate) -> capture.renderer.setSectionDirty(x, y, z));
            integration.prepare(capture);
            // Veil restores perspective draw lists after rendering; rebuild this scene's next list
            capture.renderer.needsUpdate();
            restoreTargets = scene.gadgetsngizmos$suspendViewTargets();
            Matrix4f projection = new Matrix4f().perspective((float) Math.toRadians(pose.fov()),
                    capture.width / (float) capture.height, 0.05F,
                    PROJECTION_DISTANCE);
            try{
                integration.render(capture, capture.target, capture.distance, pose, evt.getPartialTick(), projection);
            }catch(IllegalStateException err){
                if(!recoverBufferFailure(err, () -> {
                    capture.ready = false;
                    capture.discardBuffers = true;
                })) throw err;
                if(!capture.bufferFailureLogged){
                    LogUtils.getLogger().warn("Skipped a secondary view frame after its vertex buffer became inactive; rebuilding that capture.", err);
                    capture.bufferFailureLogged = true;
                }
                return;
            }
            capture.target.bindWrite(false);
            capture.ready = true;
            capture.rendered = frame;
            capture.lastCaptured = System.nanoTime();
        }finally{
            try{
                try{
                    restoreTargets.run();
                }finally{
                    try{
                        restorePipeline.run();
                    }finally{
                        try{
                            restoreContext.run();
                        }finally{
                            try{
                                if(capture.discardBuffers){
                                    capture.releaseScene();
                                    if(capture.buffers != null) ViewSceneBuffers.close(capture.buffers);
                                    capture.buffers = null;
                                    capture.discardBuffers = false;
                                }
                            }finally{
                                active = null;
                                pose = null;
                                viewEntity = null;
                                mc.level = playerLevel;
                                ((ViewSceneWorldAccess) mc).gadgetsngizmos$swapViewRenderer(prevRenderer);
                                Camera camera = mc.gameRenderer.getMainCamera();
                                mc.getBlockEntityRenderDispatcher().prepare(mc.level, camera, mc.hitResult);
                                mc.getEntityRenderDispatcher().prepare(mc.level, camera, mc.crosshairPickEntity);
                                if(prevOrientation != null) mc.getEntityRenderDispatcher().overrideCameraOrientation(prevOrientation);
                                modelView.popMatrix();
                                RenderSystem.applyModelViewMatrix();
                                RenderSystem.setProjectionMatrix(prevProjection, prevSorting);
                            }
                        }
                    }
                }
            }finally{
                try{
                    restoreEnvironment.run();
                }finally{
                    mc.getProfiler().pop();
                    capture.schedule.captured(started, phase);
                }
            }
        }
    }

    static boolean recoverBufferFailure(IllegalStateException failure, Runnable recovery){
        if(!"Not building!".equals(failure.getMessage())) return false;
        recovery.run();
        return true;
    }
    // Release all secondary renderers and GPU resources owned by the current world
    public static void clear(){
        CAPTURES.values().forEach(Capture::close);
        CAPTURES.clear();
        StreamedViewClient.clear();
        ViewLodCompat.clear();
        retiring = null;
        BUDGET.reset();
    }
    // Close independent terrain workers and GPU targets before the client leaves its world
    @SubscribeEvent
    public static void unloaded(net.neoforged.neoforge.event.level.LevelEvent.Unload evt){
        if(evt.getLevel() != owningLevel) return;
        Runnable close = () -> { clear(); owningLevel = null; };
        if(RenderSystem.isOnRenderThread()) close.run();
        else Minecraft.getInstance().execute(close);
    }
    private record PendingCapture(ViewReference ref, Capture capture, long phase){}
    // Retain one source's world renderer, ship meshes and framebuffer
    private static final class Capture{
        private long lodFrame = -1;
        private RenderBuffers buffers;
        private TextureTarget target;
        private final Camera camera = new Camera();
        private LightTexture lightmap;
        private final ViewRefreshSchedule schedule = new ViewRefreshSchedule();
        private final com.rieno.gadgetsandgizmos.lib.view.ViewCaptureDemand demand =
                new com.rieno.gadgetsandgizmos.lib.view.ViewCaptureDemand();
        private final RenderSurfaceVisibility visibility = new RenderSurfaceVisibility();
        private final SectionUpdateQueue sections = new SectionUpdateQueue();
        private @Nullable LevelRenderer renderer;
        private @Nullable net.minecraft.client.multiplayer.ClientLevel renderLevel;
        private final ResourceLocation texture = ResourceLocation.fromNamespaceAndPath(
                "gadgetsngizmos", "view/" + nextId++);
        private final RenderType surface = SceneRenderTypes.opaqueTexture(texture);
        private final RenderType litSurface = SceneRenderTypes.litOpaqueTexture(texture);
        private int resolution;
        private int width = 16;
        private int height = 16;
        private float distance = configuredRenderDistance() * 16F;
        private long requested;
        private long lastRequested;
        private long visibleRequested = -100;
        private long rendered = -100;
        private long lastCaptured;
        private boolean ready;
        private boolean streamed;
        private boolean foreignDimension;
        private boolean reload;
        private boolean discardBuffers;
        private boolean bufferFailureLogged;
        private boolean closed;
        private void request(){ requested = frame; lastRequested = System.nanoTime(); }
        private boolean retainLocalFrame(long now){ return ready && !streamed && now - lastCaptured < 2_000_000_000L; }
        // Allocate only inside the capture's saved render state after the main level pass
        private void allocate(RenderTarget source){
            if(buffers == null) buffers = new RenderBuffers(1);
            if(lightmap == null) lightmap = new LightTexture(Minecraft.getInstance().gameRenderer, Minecraft.getInstance());
            if(target != null) return;
            target = SceneRenderTargets.createPreciseLike(source, width, height, Minecraft.ON_OSX);
            Minecraft.getInstance().getTextureManager().register(texture, new AbstractTexture(){
                // Return the current framebuffer colour attachment after resize
                @Override
                public int getId(){ return target.getColorTextureId(); }
                // Preserve the live GPU attachment during resource reload
                @Override
                public void load(ResourceManager manager){}
                // Leave attachment disposal to the owning framebuffer
                @Override
                public void releaseId(){}
            });
        }
        // Refresh borrowed attachments when dimensions or primary depth settings change
        private void resize(RenderTarget source){
            integration.resize(this);
            if(SceneRenderTargets.hasMatchingDepth(target, source)) target.resize(width, height, Minecraft.ON_OSX);
            else{
                target.destroyBuffers();
                target = SceneRenderTargets.createPreciseLike(source, width, height, Minecraft.ON_OSX);
            }
        }
        // Cancel old scene jobs before replacing their renderer or vertex layouts
        private void releaseScene(){
            Minecraft mc = Minecraft.getInstance();
            if(renderer != null) ((ViewSceneWorldAccess) mc).gadgetsngizmos$swapViewRenderer(renderer);
            integration.release(this);
            sections.clear();
            StreamedViewClient.unbind(renderLevel, renderer);
            renderLevel = null;
            if(renderer != null){
                ((ViewSceneAccess) renderer).gadgetsngizmos$closeView();
                renderer = null;
            }
        }
        // Release both registrations and GPU attachments exactly once
        private void close(){
            if(closed) return;
            closed = true;
            Minecraft mc = Minecraft.getInstance();
            Runnable restore = ViewSceneEnvironment.save();
            LevelRenderer prevRenderer = mc.levelRenderer;
            Capture prev = active;
            active = this;
            Runnable restorePipeline = () -> {};
            try{
                restorePipeline = ViewShaderCompat.useCapturePipeline();
                ViewLodCompat.release(this);
                releaseScene();
                visibility.close();
                if(buffers != null) ViewSceneBuffers.close(buffers);
                if(target != null){
                    mc.getTextureManager().release(texture);
                    target.destroyBuffers();
                }
                if(lightmap != null) mc.getTextureManager().release(((com.rieno.gadgetsandgizmos.lib.mixin.ViewSceneLightmapAccess)
                        lightmap).gadgetsngizmos$lightmapLocation());
            }finally{
                try{ restorePipeline.run(); }
                finally{
                    ((ViewSceneWorldAccess) mc).gadgetsngizmos$swapViewRenderer(prevRenderer);
                    active = prev;
                    restore.run();
                }
            }
        }
    }

}
