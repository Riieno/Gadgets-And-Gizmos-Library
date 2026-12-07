package com.rieno.gadgetsandgizmos.lib.blockentity;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.lang.ref.WeakReference;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

// Resolve and synchronize live components nested inside another block entity
public final class EmbeddedBlockEntities{
    private static final Map<BlockEntity, WeakReference<BlockEntity>> OWNERS = Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<BlockEntity, Boolean> LOADS = new WeakHashMap<>();
    private static final Set<BlockEntity> SAVING = Collections.newSetFromMap(new IdentityHashMap<>());
    private EmbeddedBlockEntities(){}

    // Enumerate the physical host and its logical components without following cycles
    public static java.util.List<BlockEntity> components(BlockEntity entity){
        var components = new java.util.ArrayList<BlockEntity>();
        Set<BlockEntity> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        for(int depth = 0; entity != null && depth < 32 && seen.add(entity); depth++){
            components.add(entity);
            entity = entity instanceof EmbeddedBlockEntityProvider provider ? provider.getEmbeddedBlockEntityPreview() : null;
        }
        return java.util.List.copyOf(components);
    }

    public static BlockEntity findBlock(BlockEntity entity, String blockId){
        var id = net.minecraft.resources.ResourceLocation.tryParse(blockId == null ? "" : blockId);
        if(id == null) return null;
        for(var component : components(entity)){
            if(id.equals(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(component.getBlockState().getBlock()))) return component;
        }
        return null;
    }

    public static <T> T find(BlockEntity entity, Class<T> type){
        if(entity == null || type == null) return null;
        if(type.isInstance(entity)) return type.cast(entity);
        if(!(entity instanceof EmbeddedBlockEntityProvider rootProvider)) return null;
        var child = rootProvider.getEmbeddedBlockEntityPreview();
        if(child == null || child == entity) return null;
        if(type.isInstance(child)) return type.cast(child);
        Set<BlockEntity> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        seen.add(entity); entity = child;
        for(int depth = 1; entity != null && depth < 32 && seen.add(entity); depth++){
            if(type.isInstance(entity)) return type.cast(entity);
            entity = entity instanceof EmbeddedBlockEntityProvider provider ? provider.getEmbeddedBlockEntityPreview() : null;
        }
        return null;
    }

    public static void register(BlockEntity owner, BlockEntity child){
        if(child == null || child == owner) return;
        synchronized(OWNERS){ OWNERS.put(child, new WeakReference<>(owner)); }
        var level = owner.getLevel();
        if(!(child instanceof Tickable) || level == null || !level.isClientSide && level.getServer() == null) return;
        synchronized(LOADS){
            if(LOADS.containsKey(child)) return;
            LOADS.put(child, false);
        }
        BlockEntityThreadTasks.enqueue(level, () -> {
            boolean loaded = false;
            try{
                if(owner.isRemoved() || child.isRemoved() || owner.getLevel() != level || child.getLevel() != level
                        || owner(child) != owner || !(owner instanceof EmbeddedBlockEntityProvider provider)
                        || provider.getEmbeddedBlockEntityPreview() != child) return;
                child.onLoad();
                loaded = true;
            }finally{
                synchronized(LOADS){
                    if(loaded) LOADS.put(child, true);
                    else LOADS.remove(child);
                }
            }
        });
    }

    public static BlockEntity owner(BlockEntity child){
        var ref = OWNERS.get(child);
        return ref == null ? null : ref.get();
    }

    // Return true when the owning host has saved and synchronized this component
    public static boolean save(BlockEntity child){
        BlockEntity owner = owner(child);
        if(!(owner instanceof EmbeddedBlockEntityProvider provider) || child.getLevel() == null
                || owner.isRemoved() || provider.getEmbeddedBlockEntityPreview() != child
                || child.getLevel().isClientSide || !SAVING.add(child)) return false;
        try{ provider.updateEmbeddedBlockEntity(child); }
        finally{ SAVING.remove(child); }
        return true;
    }

    public static CompoundTag snapshot(BlockEntity child, boolean clientPacket){
        var data = clientPacket ? child.getUpdateTag(child.getLevel().registryAccess())
                : child.saveWithFullMetadata(child.getLevel().registryAccess());
        BlockEntity.addEntityType(data, child.getType());
        return data;
    }

    public static net.minecraft.world.phys.Vec3 offset(BlockEntity child){
        var owner = owner(child);
        return owner instanceof EmbeddedBlockEntityProvider provider ? provider.embeddedBlockOffset() : net.minecraft.world.phys.Vec3.ZERO;
    }

    // Tick opted-in components while static backing blocks retain their original snapshot behaviour
    public static void tick(BlockEntity owner){
        if(!(owner instanceof EmbeddedBlockEntityProvider provider)) return;
        var child = provider.getEmbeddedBlockEntityPreview();
        if(child instanceof Tickable tickable) tickable.tickEmbedded();
    }

    public interface Tickable{
        void tickEmbedded();
    }
}
