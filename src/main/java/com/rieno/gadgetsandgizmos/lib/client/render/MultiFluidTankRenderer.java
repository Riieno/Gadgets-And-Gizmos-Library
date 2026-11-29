package com.rieno.gadgetsandgizmos.lib.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.rieno.gadgetsandgizmos.lib.inventory.IndependentFluidContainer;
import com.simibubi.create.content.fluids.tank.FluidTankBlockEntity;
import com.simibubi.create.content.fluids.tank.FluidTankRenderer;
import net.createmod.catnip.platform.NeoForgeCatnipServices;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.neoforged.neoforge.fluids.FluidStack;

// Render every stored fluid through Create's normal texture, tint, luminosity and translucent buffer handling
public class MultiFluidTankRenderer extends FluidTankRenderer implements HologramRendererProvider{
    private static final float HULL = 9F / 128;
    private static final float BOTTOM = 5F / 16;
    private static final float TOP = 1F / 4;

    public MultiFluidTankRenderer(BlockEntityRendererProvider.Context ctx){ super(ctx); }

    @Override public RetainedHologramRenderer createHologramRenderer(net.minecraft.world.level.block.entity.BlockEntity entity){
        if(getClass() != MultiFluidTankRenderer.class || !(entity instanceof FluidTankBlockEntity tank)) return null;
        return createRetainedTankRenderer(tank);
    }

    // Subclasses opt in when their additional geometry uses the same tank invalidation rules
    protected final RetainedHologramRenderer createRetainedTankRenderer(FluidTankBlockEntity tank){
        return createRetainedTankRenderer(tank, () -> 0L);
    }

    protected final RetainedHologramRenderer createRetainedTankRenderer(FluidTankBlockEntity tank, java.util.function.LongSupplier revision){
        return new RetainedTankRenderer(tank, (target, partial, poses, buffers, light, overlay) ->
                renderSafe(target, partial, poses, buffers, light, overlay), revision);
    }

    @Override protected void renderSafe(FluidTankBlockEntity tank, float partial, PoseStack poses,
                                        MultiBufferSource buffers, int light, int overlay){
        if(!(tank instanceof IndependentFluidContainer) || !tank.isController() || !Boolean.TRUE.equals(tank.getExtraData())){
            super.renderSafe(tank, partial, poses, buffers, light, overlay);
            return;
        }
        renderLayers(tank, partial, poses, buffers, light, this::renderLayer);
    }

    // Stack every stored fluid by amount inside Create's tank hull, for any controller with open windows
    public static void renderLayers(FluidTankBlockEntity tank, float partial, PoseStack poses,
                                    MultiBufferSource buffers, int light, LayerRenderer renderer){
        var level = tank.getFluidLevel();
        float fill = level == null ? tank.getFillState() : level.getValue(partial);
        float height = tank.getHeight() - BOTTOM - TOP;
        if(height <= 0) return;
        var storage = tank.getTankInventory();
        var layers = FluidTankLayerLayout.layout(storage, storage.getCapacity(), fill);
        float far = tank.getWidth() - HULL;
        for(var layer : layers){
            float bottom = BOTTOM + (float)(layer.bottom() * height);
            float top = BOTTOM + (float)(layer.top() * height);
            if(top <= bottom) continue;
            renderer.render(layer.fluid(), HULL, bottom, HULL, far, top, far, poses, buffers, light);
        }
    }

    // Stack every stored fluid inside a horizontal vessel lying along an axis, matching its single-fluid geometry
    public static void renderHorizontalLayers(FluidTankBlockEntity tank, net.minecraft.core.Direction.Axis axis, float partial,
                                              PoseStack poses, MultiBufferSource buffers, int light){
        var level = tank.getFluidLevel();
        float fill = level == null ? tank.getFillState() : level.getValue(partial);
        float cap = 1F / 4, hull = 9F / 128, puddle = 1F / 16;
        float height = tank.getWidth() - 2 * hull - puddle;
        if(height <= 0) return;
        var storage = tank.getTankInventory();
        var layers = FluidTankLayerLayout.layout(storage, storage.getCapacity(), fill);
        float alongMin = cap, alongMax = cap + tank.getHeight() - 2 * cap;
        float acrossMin = hull, acrossMax = hull + tank.getWidth() - 2 * hull;
        boolean x = axis == net.minecraft.core.Direction.Axis.X;
        for(var layer : layers){
            float bottom = hull + puddle + (float)(layer.bottom() * height);
            float top = hull + puddle + (float)(layer.top() * height);
            if(top <= bottom) continue;
            renderFluidLayer(layer.fluid(), x ? alongMin : acrossMin, bottom, x ? acrossMin : alongMin,
                    x ? alongMax : acrossMax, top, x ? acrossMax : alongMax, poses, buffers, light);
        }
    }

    // Find a horizontal axis property under any owner, since addon vessels declare their own
    public static net.minecraft.core.Direction.Axis horizontalAxis(net.minecraft.world.level.block.state.BlockState state){
        for(var property : state.getProperties()){
            if(!"axis".equals(property.getName()) || property.getValueClass() != net.minecraft.core.Direction.Axis.class) continue;
            var axis = (net.minecraft.core.Direction.Axis)state.getValue(property);
            return axis.isHorizontal() ? axis : null;
        }
        return null;
    }

    protected void renderLayer(FluidStack fluid, float minX, float minY, float minZ,
                               float maxX, float maxY, float maxZ, PoseStack poses, MultiBufferSource buffers, int light){
        renderFluidLayer(fluid, minX, minY, minZ, maxX, maxY, maxZ, poses, buffers, light);
    }

    public static void renderFluidLayer(FluidStack fluid, float minX, float minY, float minZ,
                                        float maxX, float maxY, float maxZ, PoseStack poses, MultiBufferSource buffers, int light){
        NeoForgeCatnipServices.FLUID_RENDERER.renderFluidBox(fluid, minX, minY, minZ, maxX, maxY, maxZ,
                buffers, poses, light, false, true);
    }

    @FunctionalInterface
    public interface LayerRenderer{
        void render(FluidStack fluid, float minX, float minY, float minZ, float maxX, float maxY, float maxZ,
                    PoseStack poses, MultiBufferSource buffers, int light);
    }
}
