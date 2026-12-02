package com.rieno.gadgetsandgizmos.lib.client.render;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import java.util.HashMap;
import java.util.Map;

// Apply the world lightmap to flat widget geometry and textures without directional block shading.
public final class LitSurfaceRenderTypes extends RenderStateShard{
    private static final Map<ResourceLocation, RenderType> TEXTURES = new HashMap<>();
    private LitSurfaceRenderTypes(){ super("gadgetsngizmos_lit_surface", () -> {}, () -> {}); }
    public static RenderType color(){ return texture(ResourceLocation.withDefaultNamespace("textures/misc/white.png")); }
    // The text shader consumes packed integer UV2; vanilla position/color texture shaders omit that lighting.
    public static RenderType texture(ResourceLocation texture){
        return TEXTURES.computeIfAbsent(texture, key -> RenderType.create("gadgetsngizmos_lit_surface_texture",
                DefaultVertexFormat.POSITION_COLOR_TEX_LIGHTMAP, VertexFormat.Mode.QUADS, 1536, false, false,
                RenderType.CompositeState.builder().setShaderState(RENDERTYPE_TEXT_SHADER)
                        .setTextureState(new TextureStateShard(key, false, false))
                        .setTransparencyState(TRANSLUCENT_TRANSPARENCY).setCullState(NO_CULL)
                        .setLightmapState(LIGHTMAP).setDepthTestState(LEQUAL_DEPTH_TEST).createCompositeState(false)));
    }
}
