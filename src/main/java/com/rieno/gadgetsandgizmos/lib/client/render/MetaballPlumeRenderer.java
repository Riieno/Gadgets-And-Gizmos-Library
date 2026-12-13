package com.rieno.gadgetsandgizmos.lib.client.render;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.multiplayer.ClientLevel;
import com.rieno.gadgetsandgizmos.lib.color.ColorGradient;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RegisterRenderBuffersEvent;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL30;
import org.lwjgl.BufferUtils;
import java.nio.FloatBuffer;
import java.util.List;

import java.io.IOException;
import java.util.function.DoubleToIntFunction;
import java.util.function.BiPredicate;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

// Batch luminous exhaust volumes with six implicit cloud sources.
public final class MetaballPlumeRenderer extends RenderStateShard{
    public enum Profile{
        ION, AFTERBURNER
    }
    public enum BlendMode{
        DEFAULT, ADDITIVE, SCREEN;

        public BlendMode resolve(Profile profile){
            return this == DEFAULT ? profile == Profile.ION ? ADDITIVE : SCREEN : this;
        }
    }

    private static final ResourceLocation SHADER_ID = ResourceLocation.fromNamespaceAndPath("gadgetsngizmos", "metaball_plume");
    private static final int[][] FACES = {
            {0, 2, 3, 1}, {4, 5, 7, 6}, {0, 4, 6, 2},
            {1, 3, 7, 5}, {0, 1, 5, 4}, {2, 6, 7, 3}
    };
    private static final int[] VIEWPORT = new int[4];
    private static final int COLOR_SAMPLES = 32;
    private static final int COLOR_ROWS = 2048;
    private static DynamicTexture colors;
    private static int colorRows;
    private static final int FIELD_PIXELS = 64;
    private static final FloatBuffer FIELD_DATA = BufferUtils.createFloatBuffer(COLOR_ROWS*FIELD_PIXELS*4);
    private static int fieldTexture, fieldRows, uploadedFieldRows;
    private static final Map<Palette, Integer> COLOR_CACHE = new HashMap<>();
    private static ShaderInstance shader;
    private static final TransparencyStateShard ADDITIVE = new TransparencyStateShard("plume_additive", () -> {
        RenderSystem.enableBlend();
        RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE,
                GlStateManager.SourceFactor.ZERO, GlStateManager.DestFactor.ONE);
    }, () -> {
        RenderSystem.disableBlend();
        RenderSystem.defaultBlendFunc();
    });
    private static final TransparencyStateShard EMISSIVE = new TransparencyStateShard("plume_screen", () -> {
        RenderSystem.enableBlend();
        RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_COLOR,
                GlStateManager.SourceFactor.ZERO, GlStateManager.DestFactor.ONE);
    }, () -> {
        RenderSystem.disableBlend();
        RenderSystem.defaultBlendFunc();
    });
    private static final RenderType TYPE = createType("gadgetsngizmos_metaball_plume", ADDITIVE);
    private static final RenderType AFTERBURNER_TYPE = createType("gadgetsngizmos_afterburner_plume", EMISSIVE);

    private static RenderType createType(String name, TransparencyStateShard blend){
        return RenderType.create(name,
            DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 8192, false, false,
            RenderType.CompositeState.builder().setShaderState(new ShaderStateShard(MetaballPlumeRenderer::prepareShader))
                    .setTransparencyState(blend).setCullState(NO_CULL).setDepthTestState(NO_DEPTH_TEST)
                    .setWriteMaskState(COLOR_WRITE).setOutputState(MAIN_TARGET).createCompositeState(false));
    }

    private MetaballPlumeRenderer(){ super("metaball_plume", () -> {}, () -> {}); }

    // Retain the registration entry point for callers; the late pass uses its own draw buffer.
    public static void registerBuffer(RegisterRenderBuffersEvent evt){
        evt.registerRenderBuffer(TYPE);
        evt.registerRenderBuffer(AFTERBURNER_TYPE);
    }

    // Retain palette rows across nested camera views until the next frame starts.
    public static void beginFrame(){
        colorRows = 0;
        fieldRows = 0;
        uploadedFieldRows = 0;
        COLOR_CACHE.clear();
        PlumeRenderQueue.beginFrame();
    }

    public static void registerShader(RegisterShadersEvent evt) throws IOException{
        shader = null;
        PlumeRenderQueue.release();
        if(colors != null) colors.close();
        if(fieldTexture != 0) GlStateManager._deleteTexture(fieldTexture);
        fieldTexture = 0;
        colors = null;
        colorRows = 0;
        fieldRows = 0;
        uploadedFieldRows = 0;
        COLOR_CACHE.clear();
        OptionalShaderRegistration.register(SHADER_ID, () -> evt.registerShader(
                new ShaderInstance(evt.getResourceProvider(), SHADER_ID, DefaultVertexFormat.NEW_ENTITY), val -> shader = val));
    }

    // Submit a local-space plume through a camera-relative world pose, including rigid moving frames.
    public static void render(PoseStack pose, MultiBufferSource buffers, Vec3 origin, Vec3 direction,
                              float length, float radius, int color, int tailColor, float opacity,
                              float time, boolean metaballs){
        render(pose, buffers, origin, direction, length, radius,
                progress -> ColorGradient.blend(color, tailColor, (float) progress), opacity, time, metaballs);
    }

    // Sample a complete live gradient rather than reducing intermediate colors to two endpoints.
    public static void render(PoseStack pose, MultiBufferSource buffers, Vec3 origin, Vec3 direction,
                              float length, float radius, DoubleToIntFunction gradient, float opacity,
                              float time, boolean metaballs){
        render(pose, buffers, origin, direction, length, radius, gradient, opacity, time, metaballs, Profile.ION);
    }

    // Queue a local-space volume for the late world pass with its own captured camera matrices.
    public static void render(PoseStack pose, MultiBufferSource buffers, Vec3 origin, Vec3 direction,
                              float length, float radius, DoubleToIntFunction gradient, float opacity,
                              float time, boolean metaballs, Profile profile){
        PlumeRenderQueue.submit(pose.last().pose(), origin, direction, length, radius,
                palette(gradient), opacity, time, metaballs, profile);
    }

    // Publish a world-space nozzle; emitted particles retain their release positions and velocities.
    public static void submitWorld(Object owner, ClientLevel level, Vec3 origin, Vec3 direction, float power,
                                   float reach, float radius, DoubleToIntFunction gradient, float opacity,
                                   double time, boolean metaballs, Profile profile,
                                   BiPredicate<Vec3, Vec3> blocked){
        if(!Double.isFinite(time)) return;
        submitWorld(owner, level, origin, direction, power, reach, radius, gradient, opacity, metaballs, profile, blocked);
    }

    // Use the library's pause-aware frame clock; server time corrections cannot restart exhaust.
    public static void submitWorld(Object owner, ClientLevel level, Vec3 origin, Vec3 direction, float power,
                                   float reach, float radius, DoubleToIntFunction gradient, float opacity,
                                   boolean metaballs, Profile profile, BiPredicate<Vec3, Vec3> blocked){
        submitWorld(owner, level, origin, direction, power, reach, radius, gradient, opacity,
                metaballs, profile, BlendMode.DEFAULT, blocked);
    }

    // Let a material override blending independently of the plume's density profile.
    public static void submitWorld(Object owner, ClientLevel level, Vec3 origin, Vec3 direction, float power,
                                   float reach, float radius, DoubleToIntFunction gradient, float opacity,
                                   boolean metaballs, Profile profile, BlendMode blend, BiPredicate<Vec3, Vec3> blocked){
        PlumeRenderQueue.submitWorld(owner, level, origin, direction, power, reach, radius,
                gradient, opacity, metaballs, profile, blend.resolve(profile), blocked);
    }

    // Stop further emission while allowing released exhaust to expire.
    public static void stopEmitter(Object owner){ PlumeRenderQueue.stop(owner); }

    public static void submitWorldClipped(Object owner, ClientLevel level, Vec3 origin, Vec3 direction, float power,
                                         float reach, float radius, DoubleToIntFunction gradient, float opacity,
                                         boolean metaballs, Profile profile, BlendMode blend, WorldPlumeTrail.Clipper clipper){
        PlumeRenderQueue.submitWorldClipped(owner, level, origin, direction, power, reach, radius,
                gradient, opacity, metaballs, profile, blend.resolve(profile), clipper);
    }

    // Hide an emitter immediately when its visual filters or client renderer are disabled.
    public static void removeEmitter(Object owner){ PlumeRenderQueue.remove(owner); }

    public static void onRenderLevel(RenderLevelStageEvent event){ PlumeRenderQueue.renderStage(event); }

    static void flush(MultiBufferSource.BufferSource buffers){
        buffers.endBatch(TYPE);
        buffers.endBatch(AFTERBURNER_TYPE);
    }

    static Palette palette(DoubleToIntFunction gradient){
        int[] samples = new int[COLOR_SAMPLES];
        for(int idx = 0; idx < samples.length; idx++) samples[idx] = gradient.applyAsInt(idx / (double) (samples.length - 1));
        return new Palette(samples);
    }

    record Palette(int[] samples){
        @Override public int hashCode(){ return Arrays.hashCode(samples); }
        @Override public boolean equals(Object other){
            return other instanceof Palette palette && Arrays.equals(samples, palette.samples);
        }
    }

    static void draw(Matrix4f matrix, MultiBufferSource.BufferSource buffers, Vec3 origin, Vec3 direction,
                     float length, float radius, Palette palette, float opacity, float time,
                     boolean metaballs, Profile profile, float startProgress, float endProgress){
        draw(matrix, buffers, origin, direction, length, radius, radius, palette, opacity, time,
                metaballs, profile, BlendMode.DEFAULT.resolve(profile), startProgress, endProgress);
    }

    static void draw(Matrix4f matrix, MultiBufferSource.BufferSource buffers, Vec3 origin, Vec3 direction,
                     float length, float radiusX, float radiusY, Palette palette, float opacity, float time,
                     boolean metaballs, Profile profile, BlendMode blend, float startProgress, float endProgress){
        draw(matrix,buffers,origin,direction,length,radiusX,radiusY,palette,opacity,time,metaballs,profile,blend,startProgress,endProgress,List.of(),origin);
    }

    static void draw(Matrix4f matrix, MultiBufferSource.BufferSource buffers, Vec3 origin, Vec3 direction,
                     float length, float radiusX, float radiusY, Palette palette, float opacity, float time,
                     boolean metaballs, Profile profile, BlendMode blend, float startProgress, float endProgress,
                     List<PlumeVolumeMerger.Field> fields, Vec3 fieldOrigin){
        float radius = Math.max(radiusX, radiusY);
        if(shader == null || !Float.isFinite(length + radius + opacity + time)
                || length <= 0 || radius <= 0 || opacity <= 0 || direction.lengthSqr() < 1.0E-8D) return;
        Vector3f start = matrix.transformPosition(origin.toVector3f());
        Vector3f axis = matrix.transformDirection(direction.normalize().toVector3f());
        float scale = axis.length();
        if(!Float.isFinite(start.x + start.y + start.z + scale) || scale < 1.0E-6F) return;
        axis.div(scale);
        length *= scale;
        radius *= scale;
        radiusX *= scale;
        radiusY *= scale;

        // UV2 carries an octahedral direction; build the proxy from the same quantized axis as the shader.
        float divisor = Math.abs(axis.x) + Math.abs(axis.y) + Math.abs(axis.z);
        float octX = axis.x / divisor, octY = axis.y / divisor;
        if(axis.z < 0){
            float prevX = octX;
            octX = (1 - Math.abs(octY)) * sign(prevX);
            octY = (1 - Math.abs(prevX)) * sign(octY);
        }
        int packedX = Math.round(octX * 32767), packedY = Math.round(octY * 32767);
        axis.set(packedX / 32767F, packedY / 32767F,
                1 - Math.abs(packedX / 32767F) - Math.abs(packedY / 32767F));
        float fold = Math.max(-axis.z, 0);
        axis.x -= sign(axis.x) * fold;
        axis.y -= sign(axis.y) * fold;
        axis.normalize();
        Vector3f side = new Vector3f(Math.abs(axis.y) < .9F ? 0 : 1, Math.abs(axis.y) < .9F ? 1 : 0, 0).cross(axis).normalize();
        Vector3f up = new Vector3f(axis).cross(side);
        int phase = Mth.floor((time - Mth.floor(time / 512F) * 512F) * 64F);
        if(blend == BlendMode.SCREEN) phase |= 0x8000;
        int sourceCount = fields.size() > 1 || fields.size() == 1 && fields.getFirst().opacity() != opacity ? fields.size() : 0;
        Integer colorRow = sourceCount == 0 ? COLOR_CACHE.get(palette) : null;
        if(colorRow == null && colorRows == COLOR_ROWS){
            // Submit the completed batch before reusing atlas rows; crowded views must not silently lose emitters.
            flush(buffers);
            colorRows = 0; fieldRows = 0; uploadedFieldRows = 0; COLOR_CACHE.clear();
        }
        VertexConsumer vertices = buffers.getBuffer(blend == BlendMode.SCREEN ? AFTERBURNER_TYPE : TYPE);
        int aspectX = Math.clamp(Math.round(radiusX / radius * 255), 1, 255);
        int aspectY = Math.clamp(Math.round(radiusY / radius * 255), 1, 255);
        // Match the shader's quantized ellipse when building its proxy.
        radiusX = radius * aspectX / 255F;
        radiusY = radius * aspectY / 255F;
        if(colors == null){
            colors = new DynamicTexture(COLOR_SAMPLES, COLOR_ROWS, false);
        }
        if(colorRow == null){
            colorRow = colorRows++;
            if(sourceCount == 0) COLOR_CACHE.put(palette, colorRow);
            for(int idx = 0; idx < COLOR_SAMPLES; idx++){
                int rgb = palette.samples()[idx];
                colors.getPixels().setPixelRGBA(idx, colorRow,
                        0xFF000000 | (rgb & 255) << 16 | (rgb & 0xFF00) | (rgb >> 16 & 255));
            }
        }
        if(sourceCount > 0){
            fieldRows = Math.max(fieldRows,colorRow+1);
            PlumeFieldPacking.write(FIELD_DATA,colorRow*FIELD_PIXELS*4,fields,matrix,start,axis,side,up,scale,opacity,fieldOrigin,origin);
        }
        for(int[] face : FACES){
            for(int corner : face){
                float x = (corner & 1) == 0 ? -radiusX : radiusX;
                float y = (corner & 2) == 0 ? -radiusY : radiusY;
                float z = (corner & 4) == 0 ? 0 : length;
                vertices.addVertex(start.x + side.x * x + up.x * y + axis.x * z,
                                start.y + side.y * x + up.y * y + axis.y * z,
                                start.z + side.z * x + up.z * y + axis.z * z)
                        .setColor(aspectX, aspectY, sourceCount, Math.round(Mth.clamp(opacity, 0, 1) * 255))
                        .setUv(length, radius).setUv1(corner | (metaballs ? 8 : 0) | colorRow << 4, phase)
                        .setUv2(packedX, packedY).setNormal(profile == Profile.AFTERBURNER ? 1 : 0,
                                Math.clamp(startProgress, 0, 1), Math.clamp(endProgress, 0, 1));
            }
        }
    }

    private static void uploadFields(){
        int active = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        GlStateManager._activeTexture(GL13.GL_TEXTURE2);
        if(fieldTexture == 0){
            fieldTexture = GL11.glGenTextures();
            GlStateManager._bindTexture(fieldTexture);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D,GL11.GL_TEXTURE_MIN_FILTER,GL11.GL_NEAREST);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D,GL11.GL_TEXTURE_MAG_FILTER,GL11.GL_NEAREST);
            GL11.glTexImage2D(GL11.GL_TEXTURE_2D,0,GL30.GL_RGBA32F,FIELD_PIXELS,COLOR_ROWS,0,GL11.GL_RGBA,GL11.GL_FLOAT,(FloatBuffer)null);
        }else GlStateManager._bindTexture(fieldTexture);
        if(fieldRows > uploadedFieldRows){
            FIELD_DATA.position(uploadedFieldRows*FIELD_PIXELS*4).limit(fieldRows*FIELD_PIXELS*4);
            GL11.glTexSubImage2D(GL11.GL_TEXTURE_2D,0,0,uploadedFieldRows,FIELD_PIXELS,fieldRows-uploadedFieldRows,GL11.GL_RGBA,GL11.GL_FLOAT,FIELD_DATA);
            FIELD_DATA.clear();
            uploadedFieldRows = fieldRows;
        }
        RenderSystem.setShaderTexture(2,fieldTexture);
        GlStateManager._activeTexture(active);
    }

    private static float sign(float val){ return val < 0 ? -1 : 1; }

    // Sample opaque world depth captured before transparent blocks, while drawing over the finished scene.
    private static ShaderInstance prepareShader(){
        if(shader == null) return null;
        GL11.glGetIntegerv(GL11.GL_VIEWPORT, VIEWPORT);
        int texture = PlumeRenderQueue.depthTexture();
        RenderSystem.setShaderTexture(0, texture);
        if(colors != null){
            colors.bind();
            colors.getPixels().upload(0, 0, 0, 0, 0, COLOR_SAMPLES, colorRows, true, true, false, false);
            RenderSystem.setShaderTexture(1, colors.getId());
        }
        uploadFields();
        shader.safeGetUniform("HasSceneDepth").set(texture == 0 ? 0 : 1);
        shader.safeGetUniform("SceneSize").set((float) VIEWPORT[2], (float) VIEWPORT[3]);
        shader.safeGetUniform("ScreenOrigin").set((float) VIEWPORT[0], (float) VIEWPORT[1]);
        return shader;
    }
}
