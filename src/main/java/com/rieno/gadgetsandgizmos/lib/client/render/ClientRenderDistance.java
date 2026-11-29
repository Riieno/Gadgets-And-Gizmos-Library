package com.rieno.gadgetsandgizmos.lib.client.render;

import net.minecraft.client.Minecraft;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;

// Match visual effects to their owner's world range rather than its distant plot coordinates
public final class ClientRenderDistance{
    private ClientRenderDistance(){}

    // Measure physical distance for displays on both world blocks and moving sublevels
    public static double distanceSquared(BlockEntity owner){
        Minecraft mc = Minecraft.getInstance();
        if(owner == null || owner.isRemoved() || mc.level == null || owner.getLevel() == null) return Double.POSITIVE_INFINITY;
        if(net.neoforged.fml.ModList.get().isLoaded("sable")) return SableClientRenderDistance.distanceSquared(owner);
        if(owner.getLevel() != mc.level) return Double.POSITIVE_INFINITY;
        return mc.gameRenderer.getMainCamera().getPosition().distanceToSqr(owner.getBlockPos().getCenter());
    }

    public static boolean within(BlockEntity owner, double maximum){
        Minecraft mc = Minecraft.getInstance();
        if(owner == null || owner.isRemoved() || mc.level == null || owner.getLevel() == null) return false;
        if(net.neoforged.fml.ModList.get().isLoaded("sable")) return SableClientRenderDistance.within(owner, maximum);
        if(owner.getLevel() != mc.level) return false;
        double range = Math.max(2, mc.options.getEffectiveRenderDistance()) * 16D;
        return within(mc.gameRenderer.getMainCamera().getPosition(), owner.getBlockPos().getCenter(),
                Math.min(range, maximum), false);
    }

    // World chunks use horizontal range; Sable tracks sublevels by spatial distance
    public static boolean within(Vec3 camera, Vec3 pos, double range, boolean spatial){
        if(camera == null || pos == null || !Double.isFinite(range) || range < 0) return false;
        double x = Math.abs(pos.x - camera.x), y = Math.abs(pos.y - camera.y), z = Math.abs(pos.z - camera.z);
        return spatial ? x * x + y * y + z * z <= range * range : Math.max(x, z) <= range;
    }
}
