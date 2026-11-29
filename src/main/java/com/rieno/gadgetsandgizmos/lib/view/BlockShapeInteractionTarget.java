package com.rieno.gadgetsandgizmos.lib.view;

import com.rieno.gadgetsandgizmos.lib.physics.WorldSpaces;
import net.minecraft.world.level.block.entity.BlockEntity;

// Register a block's complete outline, including controls projecting outside its block space
public final class BlockShapeInteractionTarget{
    private BlockShapeInteractionTarget(){}

    public static void register(BlockEntity entity){
        ViewInteractionTargets.register(entity, (target, pose, range) -> {
            var start = WorldSpaces.toLocalPosition(target, pose.position());
            var end = WorldSpaces.toLocalPosition(target, pose.position().add(pose.forward().scale(range)));
            var hit = target.getBlockState().getShape(target.getLevel(), target.getBlockPos())
                    .clip(start, end, target.getBlockPos());
            if(hit == null) return null;
            var world = WorldSpaces.toWorldPosition(target, hit.getLocation());
            return new ViewInteractionTargets.Target(ViewReference.of(target), world, hit.getDirection(),
                    world.distanceTo(pose.position()), true);
        });
    }
}
