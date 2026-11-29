package com.rieno.gadgetsandgizmos.lib.client.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;

import java.util.function.Supplier;

// Share ordinary and additive effect blending across client compatibility renderers
public final class ColorEffectRenderTypes extends RenderStateShard{
    private static final TransparencyStateShard ADDITIVE = new TransparencyStateShard("gadgetsngizmos_effect_additive",
            () -> { RenderSystem.enableBlend(); RenderSystem.blendFuncSeparate(770, 1, 1, 1); },
            () -> { RenderSystem.disableBlend(); RenderSystem.defaultBlendFunc(); });
    private static final RenderType COLOR = color(false);
    private static final RenderType COLOR_ADDITIVE = color(true);

    private ColorEffectRenderTypes(){ super("gadgetsngizmos_color_effect", () -> {}, () -> {}); }

    public static RenderType color(boolean additive){
        return RenderType.create("gadgetsngizmos_color_effect_" + additive, DefaultVertexFormat.POSITION_COLOR,
                VertexFormat.Mode.QUADS, 4096, false, true,
                RenderType.CompositeState.builder().setShaderState(POSITION_COLOR_SHADER)
                        .setTransparencyState(additive ? ADDITIVE : TRANSLUCENT_TRANSPARENCY)
                        .setDepthTestState(LEQUAL_DEPTH_TEST).setWriteMaskState(COLOR_WRITE)
                        .setCullState(NO_CULL).createCompositeState(false));
    }

    public static RenderType untextured(boolean additive){ return additive ? COLOR_ADDITIVE : COLOR; }

    public static RenderType shader(String name, VertexFormat format, Supplier<ShaderInstance> shader, boolean additive){
        return RenderType.create(name, format, VertexFormat.Mode.QUADS, 4096, false, true,
                RenderType.CompositeState.builder().setShaderState(new ShaderStateShard(shader))
                        .setTransparencyState(additive ? ADDITIVE : TRANSLUCENT_TRANSPARENCY)
                        .setDepthTestState(LEQUAL_DEPTH_TEST).setWriteMaskState(COLOR_WRITE)
                        .setCullState(NO_CULL).createCompositeState(false));
    }

    // Reuse the owning renderer's complete state, including its native blend setup and cleanup
    public static RenderType shader(String name, VertexFormat format, Supplier<ShaderInstance> shader, RenderType source){
        return new RenderType(name, format, source.mode(), source.bufferSize(), source.affectsCrumbling(), source.sortOnUpload(),
                () -> { source.setupRenderState(); RenderSystem.setShader(shader); }, source::clearRenderState){
            @Override public java.util.Optional<RenderType> outline(){ return source.outline(); }
            @Override public boolean isOutline(){ return source.isOutline(); }
        };
    }

    public static void copyFloatUniform(ShaderInstance source, ShaderInstance target, String name){
        if(source == null || target == null) return;
        var from = source.getUniform(name);
        var to = target.getUniform(name);
        if(from != null && to != null && from.getFloatBuffer() != null) to.set(from.getFloatBuffer().get(0));
    }
    // Copy scalar and vector uniforms before flushing a separately buffered effect
    public static void copyFloatUniforms(ShaderInstance source, ShaderInstance target, String... names){
        if(source == null || target == null) return;
        for(String name : names){
            var from = source.getUniform(name);
            var to = target.getUniform(name);
            if(from == null || to == null || from.getFloatBuffer() == null) continue;
            var data = from.getFloatBuffer().duplicate();
            data.rewind();
            float[] values = new float[data.remaining()];
            data.get(values);
            to.set(values);
        }
    }

    public static RenderType texturedShader(String name, Supplier<ShaderInstance> shader, boolean additive){
        return RenderType.create(name, DefaultVertexFormat.BLOCK, VertexFormat.Mode.QUADS, 4096, false, true,
                RenderType.CompositeState.builder().setShaderState(new ShaderStateShard(shader))
                        .setTextureState(BLOCK_SHEET_MIPPED).setLightmapState(LIGHTMAP)
                        .setTransparencyState(additive ? ADDITIVE : TRANSLUCENT_TRANSPARENCY)
                        .setDepthTestState(LEQUAL_DEPTH_TEST).setWriteMaskState(COLOR_WRITE)
                        .setCullState(NO_CULL).createCompositeState(false));
    }
}
