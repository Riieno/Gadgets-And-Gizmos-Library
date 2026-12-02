package com.rieno.gadgetsandgizmos.lib.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.RenderStateShard;
import com.rieno.gadgetsandgizmos.lib.display.HologramSnapGrid;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.phys.Vec3;

// Show a small three-dimensional lattice around the currently edited point.
public final class HologramSnapGridRenderer{
    private HologramSnapGridRenderer(){}
    private static final class Types extends RenderStateShard{
        private Types(){ super("hologram_snap_grid", () -> {}, () -> {}); }
        private static final RenderType GRID = RenderType.create("gadgetsngizmos_hologram_snap_grid",
                DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS, 1536, false, true,
                RenderType.CompositeState.builder().setShaderState(POSITION_COLOR_SHADER)
                        .setTransparencyState(TRANSLUCENT_TRANSPARENCY).setCullState(NO_CULL)
                        .setWriteMaskState(COLOR_WRITE).createCompositeState(false));
    }
    public static void render(Vec3 focus, PoseStack poses, MultiBufferSource buffers){
        var center = HologramSnapGrid.snap(focus);
        var vertices = buffers.getBuffer(Types.GRID);
        Vec3 right = new Vec3(.012, 0, 0), up = new Vec3(0, .012, 0), normal = new Vec3(0, 0, .012);
        for(int x = -3; x <= 3; x++) for(int y = -3; y <= 3; y++) for(int z = -3; z <= 3; z++){
            var point = center.add(x * HologramSnapGrid.STEP, y * HologramSnapGrid.STEP, z * HologramSnapGrid.STEP);
            int color = x == 0 && y == 0 && z == 0 ? 0xFFF6D57A : 0x5064D9EB;
            HologramPlaneHandles.cuboid(poses, vertices, color, point, right, up, normal);
        }
    }
}
