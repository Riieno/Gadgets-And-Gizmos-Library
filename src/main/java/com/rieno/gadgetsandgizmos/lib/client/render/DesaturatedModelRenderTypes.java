package com.rieno.gadgetsandgizmos.lib.client.render;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.rieno.gadgetsandgizmos.lib.GadgetsNGizmosLibrary;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;

import java.io.IOException;

// Remove texture saturation before applying the model's vertex tint
public final class DesaturatedModelRenderTypes extends RenderStateShard{
    private static final ResourceLocation SHADER_ID = ResourceLocation.fromNamespaceAndPath(
            GadgetsNGizmosLibrary.MOD_ID, "desaturated_model");
    private static ShaderInstance shader;
    private static final RenderType TRANSLUCENT = ColorEffectRenderTypes.texturedShader(
            "gadgetsngizmos_desaturated_translucent_model", () -> shader(0.01F), false);
    private static final RenderType ADDITIVE = ColorEffectRenderTypes.texturedShader(
            "gadgetsngizmos_desaturated_additive_model", () -> shader(0.01F), true);
    private static final RenderType CUTOUT = RenderType.create("gadgetsngizmos_desaturated_model",
            DefaultVertexFormat.BLOCK, VertexFormat.Mode.QUADS, 1536, false, false,
            RenderType.CompositeState.builder().setShaderState(new ShaderStateShard(() -> shader(0.5F)))
                    .setTextureState(BLOCK_SHEET_MIPPED).setLightmapState(LIGHTMAP).createCompositeState(false));

    private DesaturatedModelRenderTypes(){ super("gadgetsngizmos_desaturated_model", () -> {}, () -> {}); }

    public static RenderType cutoutMipped(){ return CUTOUT; }

    // Preserve translucent texture alpha while applying an effect's vertex colors
    public static RenderType translucent(boolean additive){ return additive ? ADDITIVE : TRANSLUCENT; }

    private static ShaderInstance shader(float cutoff){
        if(shader != null && shader.getUniform("AlphaCutoff") != null) shader.getUniform("AlphaCutoff").set(cutoff);
        return shader;
    }

    public static void registerShader(RegisterShadersEvent evt) throws IOException{
        evt.registerShader(new ShaderInstance(evt.getResourceProvider(), SHADER_ID, DefaultVertexFormat.BLOCK), val -> shader = val);
    }
}
