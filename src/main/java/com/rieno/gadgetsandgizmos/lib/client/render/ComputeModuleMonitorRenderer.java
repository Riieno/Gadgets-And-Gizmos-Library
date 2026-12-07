package com.rieno.gadgetsandgizmos.lib.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.rieno.gadgetsandgizmos.lib.blockentity.BlockEntityModelLayers;
import com.rieno.gadgetsandgizmos.lib.client.ui.HudWidgetRenderer;
import com.rieno.gadgetsandgizmos.lib.control.ComputeClusterMonitor;
import com.rieno.gadgetsandgizmos.lib.control.ComputeMonitorLayout;
import com.rieno.gadgetsandgizmos.lib.control.ComputerMountSurface;
import com.rieno.gadgetsandgizmos.lib.display.DisplaySurfaceSpan;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.Set;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.function.Function;

// Join exposed module tops into native connected slabs with one shared resource canvas per row
public final class ComputeModuleMonitorRenderer<T extends BlockEntity & BlockEntityModelLayers & ComputeClusterMonitor.Source>
        implements BlockEntityRenderer<T>{
    private final BlockEntityModelLayerRenderer<T> module = new BlockEntityModelLayerRenderer<>();
    private final Function<T, BlockState> display;
    private final Function<T, Direction> facing;
    private final Map<Level, Rows> rows = new WeakHashMap<>();

    public ComputeModuleMonitorRenderer(Function<T, BlockState> display, Function<T, Direction> facing){
        this.display = display;
        this.facing = facing;
    }

    @Override public void render(T entity, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay){
        module.render(entity, partialTick, pose, buffers, light, overlay);
        if(!visible(entity)) return;
        var surface = surface(entity);
        double top = height(entity) / 16D;
        pose.pushPose();
        pose.translate(0, top, 0);
        EmbeddedBlockRenderer.model(display.apply(entity), new VirtualBlockRenderView(entity.getLevel(), surface.states()), entity.getBlockPos(),
                net.neoforged.neoforge.client.model.data.ModelData.EMPTY, pose, buffers, light, overlay);
        var span = surface.span();
        if(span.origin().equals(entity.getBlockPos())){
            double middle = (span.width() - 1) / 2D;
            pose.translate(.5D + span.right().getStepX() * middle, .25D, .5D + span.right().getStepZ() * middle);
            pose.mulPose(Axis.YP.rotationDegrees(180 - facing.apply(entity).toYRot()));
            pose.translate(0, 0, -.512D);
            float scale = 1F / ComputeMonitorLayout.PIXELS_PER_BLOCK;
            pose.scale(-scale, -scale, scale);
            pose.translate(-ComputeMonitorLayout.width(span.width()) / 2D, -ComputeMonitorLayout.HEIGHT / 2D, 0);
            drawMonitor(entity, span.width(), pose, buffers);
        }
        pose.popPose();
    }

    private void drawMonitor(T entity, int columns, PoseStack pose, MultiBufferSource buffers){
        var font = Minecraft.getInstance().font;
        var canvas = HudWidgetRenderer.surface(pose, buffers, font, -.20F, -.004F, -.60F, LightTexture.FULL_BRIGHT);
        if(!entity.computeMonitorSnapshot().active()){
            canvas.text(Component.literal("COMPUTE"), 0, 0, .8F, 0xFFB7D9DE);
            canvas.text(Component.literal("Loading statistics..."), 0, 12, .8F, 0xFF9DB0B7);
            return;
        }
        com.rieno.gadgetsandgizmos.lib.client.ui.ComputeMonitorPainter.draw(canvas, font, entity.computeMonitorSnapshot(),
                columns, ComputeMonitorLayout.width(columns), ComputeMonitorLayout.HEIGHT);
    }

    private Surface surface(T entity){
        var level = entity.getLevel();
        var row = row(level);
        if(row.tick != level.getGameTime()){
            row.tick = level.getGameTime();
            row.surfaces.clear();
            row.validated.clear();
        }
        var surface = row.surfaces.get(entity.getBlockPos());
        if(surface != null){
            if(row.validated.contains(surface)) return surface;
            boolean valid = true;
            for(var pos : surface.span().members()) if(!matches(entity, pos)){ valid = false; break; }
            if(valid){ row.validated.add(surface); return surface; }
        }
        var span = DisplaySurfaceSpan.discover(entity.getBlockPos(), facing.apply(entity).getCounterClockWise(),
                pos -> matches(entity, pos), 32);
        Map<BlockPos, BlockState> states = new HashMap<>();
        for(var pos : span.members()) states.put(pos, display.apply(entity));
        surface = new Surface(span, Map.copyOf(states));
        for(var pos : span.members()) row.surfaces.put(pos, surface);
        row.validated.add(surface);
        return surface;
    }

    private boolean matches(T entity, BlockPos pos){
        var level = entity.getLevel();
        if(!level.isLoaded(pos)) return false;
        var candidate = level.getBlockEntity(pos);
        if(candidate == null || candidate.getType() != entity.getType() || !visible(candidate) || height(candidate) != height(entity)) return false;
        @SuppressWarnings("unchecked") T module = (T)candidate;
        return facing.apply(module) == facing.apply(entity);
    }

    private boolean visible(BlockEntity entity){
        if(!(entity instanceof ComputeClusterMonitor.Source source) || !source.enabled()
                || !(source.computeMonitorEnabled() || source.computeMonitorSnapshot().active())) return false;
        var exposure = row(entity.getLevel()).exposed;
        Boolean visible = exposure.get(entity.getBlockPos());
        if(visible == null){ visible = ComputeClusterMonitor.exposed(entity); exposure.put(entity.getBlockPos(), visible); }
        return visible;
    }

    private Rows row(Level level){
        var row = rows.computeIfAbsent(level, ignored -> new Rows());
        if(row.frame != ClientRenderFrame.current()){
            row.frame = ClientRenderFrame.current();
            row.exposed.clear();
            row.validated.clear();
        }
        return row;
    }

    private static int height(BlockEntity entity){
        var state = entity.getBlockState();
        return ((ComputerMountSurface)state.getBlock()).computerMountHeight(state);
    }

    @Override public AABB getRenderBoundingBox(T entity){
        if(!visible(entity)) return new AABB(entity.getBlockPos()).inflate(.25D, 0, .25D).expandTowards(0, .5D, 0);
        var span = surface(entity).span();
        var end = span.origin().relative(span.right(), span.width() - 1);
        return new AABB(span.origin()).minmax(new AABB(end)).inflate(.25D, 0, .25D).expandTowards(0, .5D, 0);
    }

    private static final class Rows{
        private long tick = Long.MIN_VALUE;
        private long frame = Long.MIN_VALUE;
        private final Map<BlockPos, Surface> surfaces = new HashMap<>();
        private final Map<BlockPos, Boolean> exposed = new HashMap<>();
        private final Set<Surface> validated = Collections.newSetFromMap(new IdentityHashMap<>());
    }
    private record Surface(DisplaySurfaceSpan span, Map<BlockPos, BlockState> states){}
}
