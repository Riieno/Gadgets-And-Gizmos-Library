package com.rieno.gadgetsandgizmos.lib.client.render;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL30;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiPredicate;
import java.util.function.DoubleToIntFunction;

// Own the late draw pass and independent world-space exhaust histories.
final class PlumeRenderQueue{
    private static final MultiBufferSource.BufferSource BUFFERS = MultiBufferSource.immediate(new ByteBufferBuilder(16384));
    private static final ArrayDeque<ViewPass> VIEWS = new ArrayDeque<>();
    private static final Map<DepthKey, DepthSlot> DEPTHS = new HashMap<>();
    private static final List<Pending> UNASSIGNED = new ArrayList<>();
    private static final Map<Object, Emitter> EMITTERS = new IdentityHashMap<>();
    private static ClientLevel world;
    private static double time;
    private static long frame;
    private static int activeDepth;
    private static long revision;
    private static long volumeFrame = -1, volumeRevision = -1;
    private static List<PlumeVolumeMerger.Volume<PlumeAppearance>> volumes = List.of();

    private record Pending(Matrix4f pose, Matrix4f modelView, Matrix4f projection, Vec3 origin, Vec3 direction,
                           float length, float radius, MetaballPlumeRenderer.Palette palette, float opacity,
                           float time, boolean metaballs, MetaballPlumeRenderer.Profile profile){}

    private record DepthKey(RenderTarget target, int nesting){}

    private static final class DepthSlot{
        final DepthTextureSnapshot texture = new DepthTextureSnapshot();
        long used;
    }

    private static final class ViewPass{
        final DepthTextureSnapshot depth;
        final List<Pending> pending = new ArrayList<>();
        int texture;
        float fogStart = RenderSystem.getShaderFogStart();
        float fogEnd = RenderSystem.getShaderFogEnd();

        ViewPass(DepthTextureSnapshot depth){ this.depth = depth; }
    }

    private static final class Emitter{
        final WorldPlumeTrail<PlumeAppearance> trail = new WorldPlumeTrail<>();
        Vec3 origin;
        Vec3 direction;
        float targetPower;
        double submitted;
        PlumeAppearance appearance;
        BiPredicate<Vec3, Vec3> blocked;
        WorldPlumeTrail.Clipper clipper;
    }

    private PlumeRenderQueue(){}

    static void beginFrame(){
        VIEWS.clear();
        UNASSIGNED.clear();
        frame++;
        DEPTHS.values().removeIf(slot -> {
            if(frame - slot.used <= 120) return false;
            slot.texture.close();
            return true;
        });
        activeDepth = 0;
        Minecraft minecraft = Minecraft.getInstance();
        if(world != minecraft.level){
            EMITTERS.clear();
            volumes = List.of();
            world = minecraft.level;
            time = 0;
        }
        if(world != null && !minecraft.isPaused() && !world.tickRateManager().isFrozen()){
            double elapsed = minecraft.getTimer().getGameTimeDeltaTicks();
            if(Double.isFinite(elapsed) && elapsed > 0) time += elapsed;
        }
    }

    static void release(){
        for(DepthSlot slot : DEPTHS.values()) slot.texture.close();
        DEPTHS.clear();
        VIEWS.clear();
        UNASSIGNED.clear();
        activeDepth = 0;
    }

    static int depthTexture(){ return activeDepth; }

    static void submit(Matrix4f pose, Vec3 origin, Vec3 direction, float length, float radius,
                       MetaballPlumeRenderer.Palette palette, float opacity, float time,
                       boolean metaballs, MetaballPlumeRenderer.Profile profile){
        if(opacity <= 0 || length <= 0 || radius <= 0) return;
        Pending pending = new Pending(new Matrix4f(pose), new Matrix4f(RenderSystem.getModelViewMatrix()),
                new Matrix4f(RenderSystem.getProjectionMatrix()), origin, direction, length, radius,
                palette, opacity, time, metaballs, profile);
        (VIEWS.isEmpty() ? UNASSIGNED : VIEWS.peek().pending).add(pending);
    }

    static void submitWorld(Object owner, ClientLevel level, Vec3 origin, Vec3 direction, float power,
                            float reach, float radius, DoubleToIntFunction gradient, float opacity,
                            boolean metaballs, MetaballPlumeRenderer.Profile profile, MetaballPlumeRenderer.BlendMode blend,
                            BiPredicate<Vec3, Vec3> blocked){
        if(level == null || level != world || level != Minecraft.getInstance().level || direction.lengthSqr() < 1.0E-8
                || !Double.isFinite(origin.x + origin.y + origin.z + direction.lengthSqr())
                || !Float.isFinite(power + reach + radius + opacity) || reach <= 0 || radius <= 0) return;
        Emitter emitter = EMITTERS.get(owner);
        if(emitter == null){
            if(power <= 0 || opacity <= 0) return;
            emitter = new Emitter();
            EMITTERS.put(owner, emitter);
        }
        emitter.origin = origin;
        emitter.direction = direction.normalize();
        emitter.targetPower = Math.clamp(power, 0, 1);
        emitter.submitted = time;
        emitter.blocked = blocked;
        emitter.clipper = null;
        revision++;
        if(power > 0 || emitter.appearance == null){
            emitter.appearance = new PlumeAppearance(reach, radius, MetaballPlumeRenderer.palette(gradient), opacity, metaballs, profile, blend);
        }
    }

    static void stop(Object owner){
        Emitter emitter = EMITTERS.get(owner);
        if(emitter != null){ emitter.targetPower = 0; revision++; }
    }

    static void submitWorldClipped(Object owner, ClientLevel level, Vec3 origin, Vec3 direction, float power,
                                  float reach, float radius, DoubleToIntFunction gradient, float opacity,
                                  boolean metaballs, MetaballPlumeRenderer.Profile profile, MetaballPlumeRenderer.BlendMode blend,
                                  WorldPlumeTrail.Clipper clipper){
        submitWorld(owner, level, origin, direction, power, reach, radius, gradient, opacity, metaballs, profile, blend, null);
        Emitter emitter = EMITTERS.get(owner);
        if(emitter != null) emitter.clipper = clipper;
    }

    static void remove(Object owner){ if(EMITTERS.remove(owner) != null) revision++; }

    static void renderStage(RenderLevelStageEvent event){
        if(event.getStage() == RenderLevelStageEvent.Stage.AFTER_SKY){
            beginView();
        }else if(event.getStage() == RenderLevelStageEvent.Stage.AFTER_ENTITIES && VIEWS.isEmpty()){
            beginView();
        }else if(event.getStage() == RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES){
            if(VIEWS.isEmpty()) beginView();
            VIEWS.peek().fogStart = RenderSystem.getShaderFogStart();
            VIEWS.peek().fogEnd = RenderSystem.getShaderFogEnd();
        }else if(event.getStage() == RenderLevelStageEvent.Stage.AFTER_LEVEL){
            if(VIEWS.isEmpty()) beginView();
            ViewPass pass = VIEWS.pop();
            if(!EMITTERS.isEmpty() || !pass.pending.isEmpty()){
                captureDepth(pass);
                draw(pass, event);
            }
        }
    }

    private static void beginView(){
        DepthKey key = new DepthKey(Minecraft.getInstance().getMainRenderTarget(), VIEWS.size());
        DepthSlot slot = DEPTHS.computeIfAbsent(key, ignored -> new DepthSlot());
        slot.used = frame;
        ViewPass pass = new ViewPass(slot.texture);
        pass.pending.addAll(UNASSIGNED);
        UNASSIGNED.clear();
        VIEWS.push(pass);
    }

    private static void captureDepth(ViewPass pass){
        int[] viewport = new int[4];
        GL11.glGetIntegerv(GL11.GL_VIEWPORT, viewport);
        boolean depth = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING) != 0
                && GL30.glGetFramebufferAttachmentParameteri(GL30.GL_DRAW_FRAMEBUFFER, GL30.GL_DEPTH_ATTACHMENT,
                GL30.GL_FRAMEBUFFER_ATTACHMENT_OBJECT_TYPE) != GL11.GL_NONE;
        pass.texture = depth ? pass.depth.capture(viewport[0], viewport[1], viewport[2], viewport[3]) : 0;
    }

    // Draw after transparent world composition, retaining opaque clipping and the source camera frame.
    private static void draw(ViewPass pass, RenderLevelStageEvent event){
        Minecraft minecraft = Minecraft.getInstance();
        int drawTarget = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        int readTarget = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        int[] viewport = new int[4];
        GL11.glGetIntegerv(GL11.GL_VIEWPORT, viewport);
        boolean depthWrite = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        boolean depthTest = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        boolean blend = GL11.glIsEnabled(GL11.GL_BLEND);
        int srcRgb = GL11.glGetInteger(GL14.GL_BLEND_SRC_RGB), dstRgb = GL11.glGetInteger(GL14.GL_BLEND_DST_RGB);
        int srcAlpha = GL11.glGetInteger(GL14.GL_BLEND_SRC_ALPHA), dstAlpha = GL11.glGetInteger(GL14.GL_BLEND_DST_ALPHA);
        int texture0 = RenderSystem.getShaderTexture(0), texture1 = RenderSystem.getShaderTexture(1), texture2 = RenderSystem.getShaderTexture(2);
        int activeTexture = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        GlStateManager._activeTexture(GL13.GL_TEXTURE2);
        int boundTexture2 = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        GlStateManager._activeTexture(activeTexture);
        float[] color = RenderSystem.getShaderColor().clone();
        float fogStart = RenderSystem.getShaderFogStart(), fogEnd = RenderSystem.getShaderFogEnd();
        var previousShader = RenderSystem.getShader();
        Matrix4f projection = new Matrix4f(RenderSystem.getProjectionMatrix());
        var sorting = RenderSystem.getVertexSorting();
        var modelView = RenderSystem.getModelViewStack();
        modelView.pushMatrix();
        try{
            minecraft.getMainRenderTarget().bindWrite(true);
            if(pass.texture == 0) captureDepth(pass);
            activeDepth = pass.texture;
            RenderSystem.setShaderColor(1, 1, 1, 1);
            RenderSystem.setShaderFogStart(pass.fogStart);
            RenderSystem.setShaderFogEnd(pass.fogEnd);
            modelView.set(event.getModelViewMatrix());
            RenderSystem.applyModelViewMatrix();
            RenderSystem.setProjectionMatrix(event.getProjectionMatrix(), sorting);
            if(world == minecraft.level && world != null){
                drawWorld(time, event);
                MetaballPlumeRenderer.flush(BUFFERS);
            }
            for(Pending plume : pass.pending){
                modelView.set(plume.modelView());
                RenderSystem.applyModelViewMatrix();
                RenderSystem.setProjectionMatrix(plume.projection(), sorting);
                MetaballPlumeRenderer.draw(plume.pose(), BUFFERS, plume.origin(), plume.direction(), plume.length(),
                        plume.radius(), plume.palette(), plume.opacity(), plume.time(), plume.metaballs(), plume.profile(), 0, 1);
                MetaballPlumeRenderer.flush(BUFFERS);
            }
        }finally{
            MetaballPlumeRenderer.flush(BUFFERS);
            activeDepth = 0;
            modelView.popMatrix();
            RenderSystem.applyModelViewMatrix();
            RenderSystem.setProjectionMatrix(projection, sorting);
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, drawTarget);
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, readTarget);
            RenderSystem.viewport(viewport[0], viewport[1], viewport[2], viewport[3]);
            RenderSystem.setShaderTexture(0, texture0);
            RenderSystem.setShaderTexture(1, texture1);
            RenderSystem.setShaderTexture(2, texture2);
            GlStateManager._activeTexture(GL13.GL_TEXTURE2);
            GlStateManager._bindTexture(boundTexture2);
            GlStateManager._activeTexture(activeTexture);
            RenderSystem.setShaderColor(color[0], color[1], color[2], color[3]);
            RenderSystem.setShaderFogStart(fogStart);
            RenderSystem.setShaderFogEnd(fogEnd);
            RenderSystem.setShader(() -> previousShader);
            RenderSystem.depthMask(depthWrite);
            if(depthTest) RenderSystem.enableDepthTest(); else RenderSystem.disableDepthTest();
            if(blend) RenderSystem.enableBlend(); else RenderSystem.disableBlend();
            GlStateManager._blendFuncSeparate(srcRgb, dstRgb, srcAlpha, dstAlpha);
        }
    }

    private static void drawWorld(double time, RenderLevelStageEvent event){
        if(volumeFrame != frame || volumeRevision != revision){
            volumes = buildVolumes(time);
            volumeFrame = frame;
            volumeRevision = revision;
        }
        Vec3 camera = event.getCamera().getPosition();
        Matrix4f identity = new Matrix4f();
        for(var volume : volumes){
            float radius = Math.max(volume.radiusX(), volume.radiusY());
            if(!event.getFrustum().isVisible(new AABB(volume.from(), volume.to()).inflate(radius))) continue;
            var style = volume.material();
            Vec3 segment = volume.to().subtract(volume.from());
            float length = (float)segment.length();
            if(length <= 1.0E-4F) continue;
            MetaballPlumeRenderer.draw(identity, BUFFERS, volume.from().subtract(camera), segment.scale(1 / length),
                    length, volume.radiusX(), volume.radiusY(), style.palette(), volume.opacity(),
                    (float)(time - Math.floor(time / 512) * 512), style.metaballs(), style.profile(), style.blend(),
                    volume.start(), volume.end(), style.profile() == MetaballPlumeRenderer.Profile.ION ? volume.fields() : List.of(), volume.from());
        }
    }

    private static List<PlumeVolumeMerger.Volume<PlumeAppearance>> buildVolumes(double time){
        List<PlumeVolumeMerger.Volume<PlumeAppearance>> input = new ArrayList<>();
        var iterator = EMITTERS.values().iterator();
        while(iterator.hasNext()){
            Emitter emitter = iterator.next();
            PlumeAppearance appearance = emitter.appearance;
            float target = time - emitter.submitted <= 1.5 ? emitter.targetPower : 0;
            if(emitter.clipper == null) emitter.trail.update(time, emitter.origin, emitter.direction, target, appearance.reach(), appearance, emitter.blocked);
            else emitter.trail.updateClipped(time, emitter.origin, emitter.direction, target, appearance.reach(), appearance, emitter.clipper);
            if(target <= 0.005F && emitter.trail.finished()){
                iterator.remove();
                continue;
            }
            WorldPlumeMesh.append(input,emitter.trail,time,emitter.origin,PlumeAppearance::radius,PlumeAppearance::opacity,
                    PlumeAppearance::reach,PlumeAppearance.MATERIALS,emitter.blocked);
        }
        return PlumeVolumeMerger.mergeNozzleGrids(input, PlumeAppearance.MATERIALS);
    }

}
