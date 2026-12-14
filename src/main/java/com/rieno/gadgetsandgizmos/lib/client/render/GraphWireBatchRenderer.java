package com.rieno.gadgetsandgizmos.lib.client.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.rieno.gadgetsandgizmos.lib.graph.render.GraphViewport;
import com.rieno.gadgetsandgizmos.lib.graph.render.GraphWireGeometry;
import com.rieno.gadgetsandgizmos.lib.graph.render.GraphWireRenderPlan;
import com.rieno.gadgetsandgizmos.lib.graph.render.GraphWireRouteCache;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderType;
import org.joml.Matrix4f;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;

// Upload visible wire geometry once, then pan and fade it through GPU uniforms
public final class GraphWireBatchRenderer implements AutoCloseable{
    private final GraphWireRenderPlan plan = new GraphWireRenderPlan();
    private Map<String, Integer> colors = Map.of();
    private long colorRevision;
    private VertexBuffer buffer;
    private boolean populated;
    private double originX, originY;

    // Supply colors after graph types or diagnostics change, rather than rebuilding them each frame
    public void colors(Map<String, Integer> colors){
        if(this.colors.equals(colors)) return;
        this.colors = Map.copyOf(colors);
        colorRevision++;
    }

    public List<String> wires(){ return plan.wires(); }

    public @Nullable String pick(GraphWireRouteCache routes, double x, double y, double radius){
        return plan.pick(routes, x, y, radius, colorRevision, colors::containsKey);
    }

    // The caller owns scissoring and layer placement; render-thread ownership matches GuiGraphics
    public void draw(GuiGraphics graphics, GraphWireRouteCache routes, GraphViewport viewport,
                     GraphWireGeometry.Bounds canvas, double width, boolean faded){
        RenderSystem.assertOnRenderThread();
        if(plan.prepare(routes, viewport, canvas, width, colorRevision)){
            originX = viewport.graphX(canvas.left()); originY = viewport.graphY(canvas.top());
            upload(routes, viewport.zoom(), width);
        }
        if(!populated) return;
        graphics.flush();
        float[] color = RenderSystem.getShaderColor().clone();
        RenderType type = RenderType.gui();
        Matrix4f pose = new Matrix4f(RenderSystem.getModelViewMatrix()).mul(graphics.pose().last().pose())
                .translate((float)(viewport.originX() + viewport.panX() + originX * viewport.zoom()),
                        (float)(viewport.originY() + viewport.panY() + originY * viewport.zoom()), 0)
                .scale((float)viewport.zoom(), (float)viewport.zoom(), 1);
        type.setupRenderState();
        try{
            RenderSystem.setShaderColor(1, 1, 1, faded ? 0.4F : 1);
            buffer.bind();
            buffer.drawWithShader(pose, RenderSystem.getProjectionMatrix(), RenderSystem.getShader());
        }finally{
            VertexBuffer.unbind();
            type.clearRenderState();
            RenderSystem.setShaderColor(color[0], color[1], color[2], color[3]);
        }
    }

    private void upload(GraphWireRouteCache routes, double zoom, double width){
        populated = false;
        try(var memory = new ByteBufferBuilder(16 * 1024)){
            BufferBuilder vertices = new BufferBuilder(memory, VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            Matrix4f pose = new Matrix4f();
            GraphViewport local = new GraphViewport(-originX, -originY, 0, 0, 1);
            for(String id : plan.wires()){
                Integer color = colors.get(id);
                if(color != null) GraphWireRenderer.add(vertices, pose, routes.paths().get(id), local, width / zoom, color, 0.35 / zoom);
            }
            var mesh = vertices.build();
            if(mesh == null) return;
            if(buffer == null) buffer = new VertexBuffer(VertexBuffer.Usage.STATIC);
            try{ buffer.bind(); buffer.upload(mesh); populated = true; }
            finally{ VertexBuffer.unbind(); }
        }
    }

    // Release GPU state on screen removal; the renderer can be reused if the owner reopens
    @Override public void close(){
        if(buffer != null){ buffer.close(); buffer = null; }
        populated = false; plan.clear();
    }
}
