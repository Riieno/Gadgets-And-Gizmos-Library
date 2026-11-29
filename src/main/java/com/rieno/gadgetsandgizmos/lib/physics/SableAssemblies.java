package com.rieno.gadgetsandgizmos.lib.physics;

import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3ic;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import org.joml.Vector3dc;

import java.util.function.Predicate;

// Adapt assembly bounds and transforms only inside Sable integration callbacks
public final class SableAssemblies{
    private SableAssemblies(){}

    public static Predicate<Vector3dc> bounds(BoundingBox3ic bounds){ return bounds::contains; }
    public static BlockAssemblyTransform transform(SubLevelAssemblyHelper.AssemblyTransform transform){
        return new BlockAssemblyTransform(){
            @Override public ServerLevel getLevel(){ return transform.getLevel(); }
            @Override public BlockPos apply(BlockPos pos){ return transform.apply(pos); }
            @Override public Object token(){ return transform; }
        };
    }
}
