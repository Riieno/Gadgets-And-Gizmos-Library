package com.rieno.gadgetsandgizmos.lib.control;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;

// Scope remote target access to the executing controller without loading destination chunks
public final class DimensionalControlAccess implements AutoCloseable{
    public interface Source{ boolean dimensionalControlActive(); }
    private static final ThreadLocal<BlockEntity> OWNER = new ThreadLocal<>();
    private static final ThreadLocal<Boolean> RELEASING = new ThreadLocal<>();
    private final BlockEntity previous;
    private final Boolean previousRelease;
    private DimensionalControlAccess(BlockEntity owner, boolean releasing){
        previous = OWNER.get(); previousRelease = RELEASING.get(); OWNER.set(owner); RELEASING.set(releasing);
    }
    public static boolean scoped(BlockEntity owner){ return OWNER.get() == owner; }
    public static DimensionalControlAccess open(BlockEntity owner){ return new DimensionalControlAccess(owner, false); }
    // Release previously owned outputs after their power lease expires
    public static DimensionalControlAccess release(BlockEntity owner){ return new DimensionalControlAccess(owner, true); }
    @Override public void close(){
        if(previous == null) OWNER.remove(); else OWNER.set(previous);
        if(previousRelease == null) RELEASING.remove(); else RELEASING.set(previousRelease);
    }
    // Remote viewers require the destination controller's live upgrade lease
    public static boolean canReach(Level origin, BlockEntity target){
        if(origin == null || target == null || target.isRemoved() || target.getLevel() == null
                || origin.getServer() != target.getLevel().getServer()
                || !com.rieno.gadgetsandgizmos.lib.physics.WorldSpaces.isTargetLoaded(target.getLevel(),
                com.rieno.gadgetsandgizmos.lib.physics.WorldSpaces.containingId(target), target.getBlockPos())) return false;
        return origin.dimension().equals(target.getLevel().dimension()) || active(target);
    }

    public static boolean active(BlockEntity owner){
        return owner != null && (owner == OWNER.get() && Boolean.TRUE.equals(RELEASING.get())
                || owner instanceof Source source && source.dimensionalControlActive());
    }
    // A dimensional upgrade does not bridge independent moving storage bodies
    public static boolean remoteStorageAllowed(BlockEntity owner, @Nullable java.util.UUID sourceBody,
                                               @Nullable java.util.UUID targetBody){
        return sourceBody == null && targetBody == null && active(owner);
    }
    public static @Nullable Level resolve(@Nullable Level current, String dimension){ return resolve(OWNER.get(), current, dimension); }
    public static @Nullable Level resolve(BlockEntity owner, String dimension){ return resolve(owner, owner == null ? null : owner.getLevel(), dimension); }
    private static @Nullable Level resolve(BlockEntity owner, Level current, String dimension){
        if(current == null) return null;
        if(dimension == null || dimension.isBlank() || current.dimension().location().toString().equals(dimension)) return current;
        return active(owner) ? loadedDimension(current, dimension) : null;
    }
    public static @Nullable Level loadedDimension(Level current, String dimension){
        if(current == null) return null;
        if(dimension == null || dimension.isBlank() || current.dimension().location().toString().equals(dimension)) return current;
        ResourceLocation id = ResourceLocation.tryParse(dimension);
        return id == null || current.getServer() == null ? null : current.getServer().getLevel(ResourceKey.create(Registries.DIMENSION, id));
    }
}
