package com.rieno.gadgetsandgizmos.lib.blockentity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

// Provide block entity lifecycle and packet hooks without requiring a machinery mod
public abstract class SyncedBlockEntity extends BlockEntity{
    private boolean initialized, virtual, chunkUnloaded;
    protected int lazyTickRate = 10;
    protected int lazyTickCounter;

    protected SyncedBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state){ super(type, pos, state); }

    // Initialize on the owning tick after the entity has received its level
    public void tick(){
        if(level == null || isRemoved()) return;
        if(!initialized){ initialized = true; initialize(); }
        if(--lazyTickCounter <= 0){ lazyTickCounter = lazyTickRate; lazyTick(); }
    }

    public void initialize(){ chunkUnloaded = false; }
    public void lazyTick(){}
    public void setLazyTickRate(int ticks){ lazyTickRate = Math.max(1, ticks); }
    public void markVirtual(){ virtual = true; }
    public boolean isVirtual(){ return virtual; }
    public boolean isChunkUnloaded(){ return chunkUnloaded; }

    protected void write(CompoundTag tag, HolderLookup.Provider provider, boolean clientPacket){ super.saveAdditional(tag, provider); }
    protected void read(CompoundTag tag, HolderLookup.Provider provider, boolean clientPacket){ super.loadAdditional(tag, provider); }
    public void writeSafe(CompoundTag tag, HolderLookup.Provider provider){ write(tag, provider, false); }
    public final void readClient(CompoundTag tag, HolderLookup.Provider provider){ read(tag, provider, true); }
    public final CompoundTag writeClient(CompoundTag tag, HolderLookup.Provider provider){ write(tag, provider, true); return tag; }

    @Override protected final void saveAdditional(CompoundTag tag, HolderLookup.Provider provider){ write(tag, provider, false); }
    @Override protected final void loadAdditional(CompoundTag tag, HolderLookup.Provider provider){
        if(com.rieno.gadgetsandgizmos.lib.schematic.SchematicPlacementScope.isClientPreview(level)) markVirtual();
        read(tag, provider, false);
    }
    @Override public CompoundTag getUpdateTag(HolderLookup.Provider provider){ return writeClient(new CompoundTag(), provider); }
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket(){ return ClientboundBlockEntityDataPacket.create(this); }
    @Override public void handleUpdateTag(CompoundTag tag, HolderLookup.Provider provider){ readClient(tag, provider); }
    @Override public void onDataPacket(net.minecraft.network.Connection connection,
            ClientboundBlockEntityDataPacket packet, HolderLookup.Provider provider){ readClient(packet.getTag(), provider); }

    // Send complete client state after a server-side mutation
    public void sendData(){
        if(level == null || level.isClientSide) return;
        setChanged();
        level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
    }
    public void notifyUpdate(){ setChanged(); sendData(); }
    public void refreshBlockState(){ if(level != null) setBlockState(level.getBlockState(worldPosition)); }
    public boolean canPlayerUse(Player player){
        if(virtual) return true;
        if(isRemoved() || level == null) return false;
        var position = com.rieno.gadgetsandgizmos.lib.physics.WorldSpaces.toWorldPosition(this, worldPosition.getCenter());
        return com.rieno.gadgetsandgizmos.lib.physics.WorldSpaces.distanceSquared(player.level(), player.position(), position) <= 64;
    }
    public void sendToMenu(RegistryFriendlyByteBuf buf){ buf.writeBlockPos(worldPosition); }

    // Preserve the removal callbacks expected by consumers while keeping chunk unload separate
    public void invalidate(){}
    public void remove(){ invalidate(); }
    public void destroy(){ remove(); }
    @Override public void setRemoved(){ remove(); super.setRemoved(); }
    @Override public void onChunkUnloaded(){ chunkUnloaded = true; super.onChunkUnloaded(); }
}
