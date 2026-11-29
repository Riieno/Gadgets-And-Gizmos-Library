package com.rieno.gadgetsandgizmos.lib.client.render;

import com.rieno.gadgetsandgizmos.lib.interaction.BlockHoverDetails;
import com.rieno.gadgetsandgizmos.lib.physics.WorldSpaces;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderHighlightEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;

// Draw registered block details while sneaking, and partial outlines, without requiring equipment
public final class BlockHoverOverlay{
    private static final Map<ResourceLocation, Function<BlockHitResult, BlockEntity>> SOURCES = new LinkedHashMap<>();
    private static boolean installed;
    private BlockHoverOverlay(){}
    public static synchronized void register(ResourceLocation id, Function<BlockHitResult, BlockEntity> source){
        if(SOURCES.putIfAbsent(Objects.requireNonNull(id), Objects.requireNonNull(source)) != null)
            throw new IllegalArgumentException("Block hover provider already registered: " + id);
        if(installed) return;
        installed = true;
        com.rieno.gadgetsandgizmos.lib.interaction.BlockHoverTargets.locator(BlockHoverOverlay::localHit);
        NeoForge.EVENT_BUS.addListener(BlockHoverOverlay::renderGui);
        NeoForge.EVENT_BUS.addListener(BlockHoverOverlay::renderWorld);
        NeoForge.EVENT_BUS.addListener(BlockHoverOverlay::highlight);
    }
    private record Selection(BlockEntity entity, BlockHoverDetails.Details details){}
    private static Selection selected(){
        var mc = Minecraft.getInstance();
        if(mc.level == null || mc.player == null || mc.screen != null || mc.options.hideGui
                || !(mc.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) return null;
        for(var source : SOURCES.values()){
            BlockEntity entity = source.apply(hit);
            if(entity == null || entity.isRemoved() || entity.getLevel() == null || !(entity instanceof BlockHoverDetails provider)) continue;
            Vec3 local = localHit(entity);
            if(local == null) continue;
            var details = provider.hoverDetails(local);
            if(details != null) return new Selection(entity, details);
        }
        return null;
    }

    // Get the crosshair hit in an entity's local block space while it lies inside the entity's shape
    private static Vec3 localHit(BlockEntity entity){
        var mc = Minecraft.getInstance();
        if(entity == null || entity.getLevel() == null || !(mc.hitResult instanceof BlockHitResult hit)
                || hit.getType() != HitResult.Type.BLOCK) return null;
        Vec3 point = hit.getLocation();
        Vec3 origin = Vec3.atLowerCornerOf(entity.getBlockPos());
        var shape = entity.getBlockState().getShape(entity.getLevel(), entity.getBlockPos());
        // Native physics hits may already use local coordinates outside the host block's unit cube.
        if(shape.isEmpty() || !shape.bounds().inflate(.001D).contains(point.subtract(origin)))
            point = WorldSpaces.toLocalPosition(entity, point);
        Vec3 local = point.subtract(origin);
        return shape.toAabbs().stream().anyMatch(box -> box.inflate(.001D).contains(local)) ? local : null;
    }
    private static void renderGui(RenderGuiEvent.Post event){
        var selected = selected();
        var player = Minecraft.getInstance().player;
        // Details stay hidden until the player sneaks, and defer to equipment that shows them in its own tooltip
        if(selected == null || selected.details().lines().isEmpty() || player == null || !player.isShiftKeyDown()
                || ((BlockHoverDetails)selected.entity()).hoverDetailsInEquipment(player)) return;
        var graphics = event.getGuiGraphics();
        graphics.renderComponentTooltip(Minecraft.getInstance().font, selected.details().lines(),
                graphics.guiWidth() / 2 + 12, graphics.guiHeight() / 2 + 8);
    }
    private static void highlight(RenderHighlightEvent.Block event){
        var selected = selected();
        if(selected != null && !selected.details().outline().isEmpty()) event.setCanceled(true);
    }
    private static void renderWorld(RenderLevelStageEvent event){
        if(event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
        var selected = selected();
        if(selected == null || selected.details().outline().isEmpty()) return;
        var pose = event.getPoseStack();
        var buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        Vec3 camera = event.getCamera().getPosition();
        Vec3 origin = Vec3.atLowerCornerOf(selected.entity().getBlockPos());
        int color = selected.details().color();
        float red = (color >> 16 & 255) / 255F, green = (color >> 8 & 255) / 255F, blue = (color & 255) / 255F;
        pose.pushPose();
        try{
            pose.translate(-camera.x, -camera.y, -camera.z);
            for(var box : selected.details().outline().toAabbs()){
                box = box.inflate(.001D);
                Vec3[] corners = {
                        new Vec3(box.minX, box.minY, box.minZ), new Vec3(box.maxX, box.minY, box.minZ),
                        new Vec3(box.maxX, box.minY, box.maxZ), new Vec3(box.minX, box.minY, box.maxZ),
                        new Vec3(box.minX, box.maxY, box.minZ), new Vec3(box.maxX, box.maxY, box.minZ),
                        new Vec3(box.maxX, box.maxY, box.maxZ), new Vec3(box.minX, box.maxY, box.maxZ)
                };
                for(int index = 0; index < corners.length; index++) corners[index] = WorldSpaces.projectOut(selected.entity().getLevel(),
                        WorldSpaces.toWorldPosition(selected.entity(), corners[index].add(origin)));
                WorldAreaOverlayRenderer.edges(pose, buffers.getBuffer(RenderType.lines()), corners, red, green, blue);
            }
        }finally{
            pose.popPose();
            buffers.endBatch(RenderType.lines());
        }
    }
}
