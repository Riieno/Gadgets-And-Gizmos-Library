package com.rieno.gadgetsandgizmos.lib.physics;

import com.rieno.gadgetsandgizmos.lib.GadgetsNGizmosLibrary;
import com.rieno.gadgetsandgizmos.lib.discovery.SubLevelBlockEntityCollector;
import com.rieno.gadgetsandgizmos.lib.probe.BlockEntityLookupApi;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

// Install Sable coordinates only after optional module discovery confirms its dependencies
public final class SableWorldSpaces implements WorldSpaces.Provider{
    private SableWorldSpaces(){}

    public static void register(){ WorldSpaces.register(ResourceLocation.fromNamespaceAndPath(GadgetsNGizmosLibrary.MOD_ID, "sable"), new SableWorldSpaces()); }
    @Override public boolean isBlockEntityLoaded(@Nullable BlockEntity entity){ return SablePhysicsBodyApi.isBlockEntityLoaded(entity); }
    @Override public boolean isMoving(Level level, BlockPos pos){ return SubLevelAttachmentApi.isMoving(level, pos); }
    @Override public @Nullable net.minecraft.world.level.block.state.BlockState loadedBlockState(Level level, @Nullable UUID scope, BlockPos pos){
        return SableLoadedBlocks.blockState(level, scope, pos);
    }
    @Override public @Nullable BlockEntity loadedBlockEntity(Level level, @Nullable UUID scope, BlockPos pos){
        return SableLoadedBlocks.blockEntity(level, scope, pos);
    }
    @Override public @Nullable UUID containingId(BlockEntity blockEntity){ return SableLevelApi.containingId(blockEntity); }
    @Override public @Nullable UUID containingId(Level level, BlockPos pos){ return SableLevelApi.containingId(level, pos.getCenter()); }
    @Override public @Nullable UUID trackingId(net.minecraft.world.entity.Entity entity){
        var body = SableLevelApi.tracking(entity);
        if(body == null) body = SableLevelApi.containing(entity);
        return body == null ? null : body.getUniqueId();
    }
    @Override public Vec3 feetPosition(net.minecraft.world.entity.Entity entity){
        var pos = dev.ryanhcode.sable.Sable.HELPER.getFeetPos(entity, 0.0F);
        return new Vec3(pos.x(), pos.y(), pos.z());
    }
    @Override public Vec3 toWorldPosition(net.minecraft.world.entity.Entity entity, Vec3 position){
        return SableTransformApi.toWorldPosition(SableLevelApi.containing(entity), position);
    }
    @Override public Vec3 toWorldDirection(net.minecraft.world.entity.Entity entity, Vec3 direction){
        return SableTransformApi.toWorldVector(SableLevelApi.containing(entity), direction);
    }
    @Override public Vec3 toWorldPosition(Level level, BlockPos pos, Vec3 position){
        return SableTransformApi.toWorldPosition(SableLevelApi.containing(level, pos), position);
    }
    @Override public @Nullable Vec3 scopeOrigin(Level level, UUID scope){
        var body = SableLevelApi.subLevel(level, scope);
        if(body == null || body.isRemoved()) return null;
        var pos = body.logicalPose().position();
        return new Vec3(pos.x(), pos.y(), pos.z());
    }
    @Override public void prepareWorldClip(net.minecraft.world.level.ClipContext ctx){
        if(ctx instanceof dev.ryanhcode.sable.mixinterface.clip_overwrite.ClipContextExtension extension)
            extension.sable$setDoNotProject(true);
    }
    @Override public Vec3 toWorldPosition(BlockEntity blockEntity, Vec3 position){ return SableTransformApi.toWorldPosition(blockEntity, position); }
    @Override public Vec3 toLocalPosition(BlockEntity blockEntity, Vec3 position){ return SableTransformApi.toLocalPosition(blockEntity, position); }
    @Override public Vec3 toWorldDirection(BlockEntity blockEntity, Vec3 direction){ return SableTransformApi.toWorldDirection(blockEntity, direction); }
    @Override public Vec3 toLocalDirection(BlockEntity blockEntity, Vec3 direction){ return SableTransformApi.toLocalDirection(blockEntity, direction); }
    @Override public @Nullable Vec3 projectOut(Level level, @Nullable Vec3 position){ return SableTransformApi.projectOut(level, position); }
    @Override public @Nullable Vec3 projectOutOne(Level level, @Nullable Vec3 position){ return SableTransformApi.projectOutOne(level, position); }
    @Override public double distanceSquared(Level level, Vec3 first, Vec3 second){ return SableTransformApi.distanceSquared(level, first, second); }
    @Override public @Nullable Level targetLevel(Level level, @Nullable UUID scope){ return SubLevelBlockEntityCollector.resolveTargetLevel(level, scope); }
    @Override public boolean ensureTargetLoaded(Level level, @Nullable UUID scope, BlockPos pos){ return SubLevelBlockEntityCollector.ensureTargetLoaded(level, scope, pos); }
    @Override public boolean isTargetLoaded(Level level, @Nullable UUID scope, BlockPos pos){ return SubLevelBlockEntityCollector.isTargetLoaded(level, scope, pos); }
    @Override public @Nullable Level ensureScopeLoaded(Level level, @Nullable UUID scope){
        return scope == null || SubLevelBlockEntityCollector.ensureSubLevelLoaded(level, scope) != null ? level : null;
    }
    @Override public @Nullable BlockEntity find(Level level, @Nullable UUID scope, BlockPos pos, boolean loadedOnly){
        return loadedOnly ? BlockEntityLookupApi.findLoadedExact(level, scope, pos) : BlockEntityLookupApi.findExact(level, scope, pos);
    }
    @Override public @Nullable BlockEntity find(Level level, @Nullable UUID scope, BlockPos pos, WorldSpaces.SearchMode mode){
        return switch(mode){
            case ANY -> BlockEntityLookupApi.find(level, scope, pos);
            case EXACT -> BlockEntityLookupApi.findExact(level, scope, pos);
            case LOADED_EXACT -> BlockEntityLookupApi.findLoadedExact(level, scope, pos);
            case INCLUDING_SUBLEVELS -> BlockEntityLookupApi.findIncludingSubLevels(level, pos);
        };
    }
}
