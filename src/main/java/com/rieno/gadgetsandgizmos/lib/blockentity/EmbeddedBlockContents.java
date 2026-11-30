package com.rieno.gadgetsandgizmos.lib.blockentity;

import com.rieno.gadgetsandgizmos.lib.nbt.BlockEntitySnapshots;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

// Preserve a mounted backing and its live component independently of the host's own data
public final class EmbeddedBlockContents{
    private final BlockEntity owner;
    private final Runnable changed;
    private BlockState state;
    private BlockState material;
    private CompoundTag data;
    private BlockEntity preview;
    private boolean restoring;

    public EmbeddedBlockContents(BlockEntity owner, Runnable changed){
        this.owner = owner;
        this.changed = changed;
    }

    public @Nullable BlockState state(){ return state; }
    public @Nullable BlockState material(){ return material; }
    public boolean restoring(){ return restoring; }

    public @Nullable EmbeddedBlockShapes.Snapshot shapeSnapshot(net.minecraft.world.phys.Vec3 offset){
        return EmbeddedBlockShapes.snapshot(state, data, offset);
    }

    public @Nullable BlockEntity preview(){
        if(preview == null && state != null && data != null && owner.getLevel() != null)
            preview = BlockEntitySnapshots.create(owner.getLevel(), owner.getBlockPos(), state, data);
        EmbeddedBlockEntities.register(owner, preview);
        return preview;
    }

    public void set(@Nullable BlockState state, @Nullable BlockState material, @Nullable CompoundTag data){
        this.state = state;
        this.material = state == null ? null : material;
        this.data = state == null || data == null ? null : data.copy();
        preview = null;
        changed.run();
    }

    public void update(BlockEntity child){
        state = child.getBlockState();
        data = EmbeddedBlockEntities.snapshot(child, false);
        preview = child;
        changed.run();
    }

    public void write(CompoundTag tag, HolderLookup.Provider provider, boolean clientPacket){
        if(state == null) return;
        tag.put("MountedBacking", NbtUtils.writeBlockState(state));
        if(material != null) tag.put("MountedBackingMaterial", NbtUtils.writeBlockState(material));
        var current = preview;
        if(current != null && current.getLevel() != null) data = EmbeddedBlockEntities.snapshot(current, false);
        if(data != null) tag.put("MountedBackingEntity", clientPacket && current != null
                ? EmbeddedBlockEntities.snapshot(current, true) : data.copy());
    }

    public void read(CompoundTag tag, HolderLookup.Provider provider){
        var previousState = state;
        var previous = preview;
        var blocks = provider.lookupOrThrow(net.minecraft.core.registries.Registries.BLOCK);
        state = tag.contains("MountedBacking") ? NbtUtils.readBlockState(blocks, tag.getCompound("MountedBacking")) : null;
        material = tag.contains("MountedBackingMaterial") ? NbtUtils.readBlockState(blocks, tag.getCompound("MountedBackingMaterial")) : null;
        data = tag.contains("MountedBackingEntity") ? tag.getCompound("MountedBackingEntity").copy() : null;
        if(previous != null && owner.getLevel() != null && owner.getLevel().isClientSide
                && java.util.Objects.equals(previousState, state) && data != null){
            previous.handleUpdateTag(data.copy(), provider);
            preview = previous;
        }else{
            if(previous != null) previous.setRemoved();
            preview = null;
        }
    }

    public boolean restore(){
        var level = owner.getLevel();
        if(level == null || level.isClientSide || state == null) return false;
        if(preview != null) data = EmbeddedBlockEntities.snapshot(preview, false);
        restoring = true;
        boolean restored = BlockEntityContentsDrops.preserve(owner, () -> level.setBlock(owner.getBlockPos(), state, 3));
        if(restored && data != null){
            var entity = level.getBlockEntity(owner.getBlockPos());
            if(entity != null) entity.loadWithComponents(data.copy(), level.registryAccess());
        }
        restoring = false;
        return restored;
    }
}
