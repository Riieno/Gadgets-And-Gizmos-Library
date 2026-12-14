package com.rieno.gadgetsandgizmos.lib.physics;

/*--------------------------------------------------------##---------------------------------------------------------

=======================================================================================================================
                                                        IMPORTS
=======================================================================================================================

------------------------------------------------------------##-----------------------------------------------------*/

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

// Resolve world coordinates and block access without exposing an optional physics implementation
public final class WorldSpaces{
    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                           CONSTANTS
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    private static final Provider VANILLA = new Provider(){};
    private static volatile Provider provider = VANILLA;
    private static ResourceLocation owner;

    private WorldSpaces(){}

    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                           FUNCTIONS
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    // Install the owning physics adapter once during mod initialization
    public static synchronized void register(ResourceLocation id, Provider value){
        Objects.requireNonNull(id, "id"); Objects.requireNonNull(value, "provider");
        if(provider != VANILLA) throw new IllegalStateException("World spaces are already supplied by " + owner);
        owner = id; provider = value;
    }

    public static @Nullable ServerLevel root(@Nullable Level level){
        if(level instanceof ServerLevel server) return server;
        if(level == null || level.getServer() == null) return null;
        ServerLevel root = level.getServer().getLevel(level.dimension());
        return root == null ? level.getServer().overworld() : root;
    }
    public static @Nullable UUID containingId(@Nullable BlockEntity blockEntity){ return blockEntity == null ? null : provider.containingId(blockEntity); }
    public static @Nullable UUID containingId(Level level, BlockPos pos){ return provider.containingId(level, pos); }
    public static @Nullable UUID trackingId(Entity entity){ return provider.trackingId(entity); }
    public static Vec3 feetPosition(Entity entity){ return provider.feetPosition(entity); }
    public static Vec3 toWorldPosition(Entity entity, Vec3 position){ return provider.toWorldPosition(entity, position); }
    // Rotate an entity-space direction only when the entity is stored inside a body frame
    public static Vec3 toWorldDirection(Entity entity, Vec3 direction){ return provider.toWorldDirection(entity, direction); }
    public static Vec3 toWorldPosition(Level level, BlockPos pos, Vec3 position){ return provider.toWorldPosition(level, pos, position); }
    public static @Nullable Vec3 scopeOrigin(Level level, UUID scope){ return provider.scopeOrigin(level, scope); }
    public static void prepareWorldClip(net.minecraft.world.level.ClipContext ctx){ provider.prepareWorldClip(ctx); }
    public static Vec3 toWorldPosition(BlockEntity blockEntity, Vec3 position){ return provider.toWorldPosition(blockEntity, position); }
    public static Vec3 toLocalPosition(BlockEntity blockEntity, Vec3 position){ return provider.toLocalPosition(blockEntity, position); }
    public static Vec3 toWorldDirection(BlockEntity blockEntity, Vec3 direction){ return provider.toWorldDirection(blockEntity, direction); }
    public static Vec3 toLocalDirection(BlockEntity blockEntity, Vec3 direction){ return provider.toLocalDirection(blockEntity, direction); }
    public static @Nullable Vec3 projectOut(Level level, @Nullable Vec3 position){ return provider.projectOut(level, position); }
    public static @Nullable Vec3 projectOutOne(Level level, @Nullable Vec3 position){ return provider.projectOutOne(level, position); }
    public static double distanceSquared(Level level, Vec3 first, Vec3 second){ return provider.distanceSquared(level, first, second); }
    public static @Nullable Level targetLevel(Level level, @Nullable UUID scope){ return provider.targetLevel(level, scope); }
    public static @Nullable BlockEntity find(Level level, @Nullable UUID scope, BlockPos pos, boolean loadedOnly){ return provider.find(level, scope, pos, loadedOnly); }
    public static @Nullable BlockEntity find(Level level, @Nullable UUID scope, BlockPos pos, SearchMode mode){ return provider.find(level, scope, pos, mode); }
    public static <T extends BlockEntity> @Nullable T find(Level level, @Nullable UUID scope, BlockPos pos, SearchMode mode, Class<T> type){
        BlockEntity target = find(level, scope, pos, mode);
        return type.isInstance(target) ? type.cast(target) : null;
    }
    public enum SearchMode{ ANY, EXACT, LOADED_EXACT, INCLUDING_SUBLEVELS }
    public static boolean isPhysicsAvailable(){ return provider != VANILLA; }
    // Describe installed sublevel support before the physics adapter finishes setup
    public static boolean hasSubLevels(){
        return isPhysicsAvailable() || com.rieno.gadgetsandgizmos.lib.compat.MixinCompatibility.isModLoaded("sable");
    }
    public static boolean isMoving(Level level, BlockPos pos){ return provider.isMoving(level, pos); }
    public static @Nullable net.minecraft.world.level.block.state.BlockState loadedBlockState(@Nullable Level level, @Nullable UUID scope, @Nullable BlockPos pos){
        return level == null || pos == null ? null : provider.loadedBlockState(level, scope, pos);
    }
    public static @Nullable BlockEntity loadedBlockEntity(@Nullable Level level, @Nullable UUID scope, @Nullable BlockPos pos){
        return level == null || pos == null ? null : provider.loadedBlockEntity(level, scope, pos);
    }
    public static boolean isBlockEntityLoaded(@Nullable BlockEntity entity){ return provider.isBlockEntityLoaded(entity); }
    public static boolean isTargetLoaded(@Nullable Level level, @Nullable UUID scope, @Nullable BlockPos pos){
        return level != null && pos != null && provider.isTargetLoaded(level, scope, pos);
    }
    public static boolean ensureTargetLoaded(Level level, @Nullable UUID scope, BlockPos pos){ return provider.ensureTargetLoaded(level, scope, pos); }
    public static @Nullable Level ensureScopeLoaded(Level level, @Nullable UUID scope){ return provider.ensureScopeLoaded(level, scope); }

    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                            HELPERS
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    // Keep the vanilla implementation useful when no physics provider has been installed
    public interface Provider{
        default boolean isMoving(Level level, BlockPos pos){ return false; }
        default @Nullable net.minecraft.world.level.block.state.BlockState loadedBlockState(Level level, @Nullable UUID scope, BlockPos pos){
            var chunk = loadedChunk(level, scope, pos);
            return chunk == null ? null : chunk.getBlockState(pos);
        }
        default @Nullable BlockEntity loadedBlockEntity(Level level, @Nullable UUID scope, BlockPos pos){
            var chunk = loadedChunk(level, scope, pos);
            BlockEntity entity = chunk == null ? null : chunk.getBlockEntities().get(pos);
            return entity == null || entity.isRemoved() ? null : entity;
        }
        private static @Nullable net.minecraft.world.level.chunk.LevelChunk loadedChunk(Level level, @Nullable UUID scope, BlockPos pos){
            return scope != null || level.isOutsideBuildHeight(pos) ? null
                    : level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        }
        default boolean isBlockEntityLoaded(@Nullable BlockEntity entity){
            if(entity == null || entity.isRemoved()) return false;
            BlockEntity host = HostedBlockEntities.host(entity);
            if(host != null) entity = host;
            return !entity.isRemoved() && entity.getLevel() instanceof ServerLevel level
                    && level.isLoaded(entity.getBlockPos()) && level.getBlockEntity(entity.getBlockPos()) == entity;
        }
        default @Nullable UUID containingId(BlockEntity blockEntity){ return null; }
        default @Nullable UUID containingId(Level level, BlockPos pos){ return null; }
        default @Nullable UUID trackingId(Entity entity){ return null; }
        default Vec3 feetPosition(Entity entity){ return entity.position(); }
        default Vec3 toWorldPosition(Entity entity, Vec3 position){ return position; }
        default Vec3 toWorldDirection(Entity entity, Vec3 direction){ return direction; }
        default Vec3 toWorldPosition(Level level, BlockPos pos, Vec3 position){ return position; }
        default @Nullable Vec3 scopeOrigin(Level level, UUID scope){ return null; }
        default void prepareWorldClip(net.minecraft.world.level.ClipContext ctx){}
        default Vec3 toWorldPosition(BlockEntity blockEntity, Vec3 position){ return position; }
        default Vec3 toLocalPosition(BlockEntity blockEntity, Vec3 position){ return position; }
        default Vec3 toWorldDirection(BlockEntity blockEntity, Vec3 direction){ return direction; }
        default Vec3 toLocalDirection(BlockEntity blockEntity, Vec3 direction){ return direction; }
        default @Nullable Vec3 projectOut(Level level, @Nullable Vec3 position){ return position; }
        default @Nullable Vec3 projectOutOne(Level level, @Nullable Vec3 position){ return position; }
        default double distanceSquared(Level level, Vec3 first, Vec3 second){ return first.distanceToSqr(second); }
        default @Nullable Level targetLevel(Level level, @Nullable UUID scope){ return scope == null ? level : null; }
        default boolean ensureTargetLoaded(Level level, @Nullable UUID scope, BlockPos pos){
            Level target = targetLevel(level, scope);
            return target != null && pos != null && target.isLoaded(pos);
        }
        default boolean isTargetLoaded(Level level, @Nullable UUID scope, BlockPos pos){
            Level target = targetLevel(level, scope);
            return target != null && target.isLoaded(pos);
        }
        default @Nullable Level ensureScopeLoaded(Level level, @Nullable UUID scope){ return targetLevel(level, scope); }
        default @Nullable BlockEntity find(Level level, @Nullable UUID scope, BlockPos pos, boolean loadedOnly){
            Level target = targetLevel(level, scope);
            return target == null || pos == null || loadedOnly && !target.isLoaded(pos) ? null : target.getBlockEntity(pos);
        }
        default @Nullable BlockEntity find(Level level, @Nullable UUID scope, BlockPos pos, SearchMode mode){
            return find(level, scope, pos, mode == SearchMode.LOADED_EXACT);
        }
    }
}
