package com.rieno.gadgetsandgizmos.lib.create;

import com.simibubi.create.api.connectivity.ConnectivityHandler;
import com.simibubi.create.content.logistics.vault.ItemVaultBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import com.rieno.gadgetsandgizmos.lib.access.LoadedBlockEntities;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

// Recover custom vault connectivity after placement, transfer and chunk loading
public class ConnectedVaultBlockEntity extends ItemVaultBlockEntity{
    // Bumped by every load, unload, removal and reform so cached memberships stay valid between those events
    private static long membershipRevision;
    private List<? extends ConnectedVaultBlockEntity> memberCache = List.of();
    private long memberCacheRevision = Long.MIN_VALUE;
    private Class<?> memberCacheType;

    public ConnectedVaultBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state){
        super(type, pos, state);
        setLazyTickRate(20);
        updateConnectivity = true;
    }

    @Override
    public void initialize(){
        super.initialize();
        queueNearbyControllers();
        MultiblockRenderUpdates.refresh(this);
        membershipChanged();
    }

    // Removal and chunk unloads both reach this from Create's final setRemoved
    @Override
    public void invalidate(){
        super.invalidate();
        membershipChanged();
    }

    @Override
    public void notifyMultiUpdated(){
        super.notifyMultiUpdated();
        membershipChanged();
    }

    @Override
    public void removeController(boolean keepContents){
        super.removeController(keepContents);
        membershipChanged();
    }

    // Report a membership change to cached multiblocks and to the server's container networks
    protected void membershipChanged(){
        membershipRevision++;
        if(level != null && !level.isClientSide) com.rieno.gadgetsandgizmos.lib.inventory.ContainerStorageNetworks.invalidate();
    }

    // Get this multiblock's loaded members of one type, walking the structure only after a membership event
    @SuppressWarnings("unchecked")
    public <T extends ConnectedVaultBlockEntity> List<T> loadedMembers(Class<T> type, int limit){
        ConnectedVaultBlockEntity root = getControllerBE() instanceof ConnectedVaultBlockEntity loaded ? loaded : this;
        if(root.memberCacheRevision != membershipRevision || root.memberCacheType != type){
            root.memberCache = root.walkMembers(type, limit);
            root.memberCacheRevision = membershipRevision;
            root.memberCacheType = type;
        }
        return (List<T>)root.memberCache;
    }

    private <T extends ConnectedVaultBlockEntity> List<T> walkMembers(Class<T> type, int limit){
        List<T> members = new ArrayList<>();
        if(level == null){
            if(type.isInstance(this)) members.add(type.cast(this));
            return List.copyOf(members);
        }
        BlockPos controller = getController();
        ArrayDeque<BlockPos> pending = new ArrayDeque<>();
        Set<BlockPos> visited = new HashSet<>();
        pending.add(controller);
        while(!pending.isEmpty() && members.size() < limit){
            BlockPos pos = pending.removeFirst();
            if(!visited.add(pos) || !level.isLoaded(pos)) continue;
            ConnectedVaultBlockEntity member = getLoadedMember(pos);
            if(!type.isInstance(member) || !controller.equals(member.getController())) continue;
            members.add(type.cast(member));
            for(Direction face : Direction.values()) pending.add(pos.relative(face));
        }
        if(members.isEmpty() && type.isInstance(this)) members.add(type.cast(this));
        return List.copyOf(members);
    }

    // Rebuild neighbouring surfaces when received controller data changes their connections
    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket){
        BlockPos prevController = getController();
        int prevWidth = getWidth();
        int prevHeight = getHeight();
        super.read(tag, registries, clientPacket);
        if(!prevController.equals(getController()) || prevWidth != getWidth() || prevHeight != getHeight()){
            MultiblockRenderUpdates.refresh(this);
            membershipChanged();
        }
    }

    // A saved controller may arrive after its members; never create an empty replacement
    @Override
    public ItemVaultBlockEntity getControllerBE(){
        return isController() ? this : getLoadedMember(getController());
    }

    // Read only block entities already installed in a loaded chunk
    protected ConnectedVaultBlockEntity getLoadedMember(BlockPos pos){
        var entity = LoadedBlockEntities.get(level, pos);
        return entity instanceof ConnectedVaultBlockEntity member && member.getType() == getType() ? member : null;
    }

    @Override
    public void lazyTick(){
        super.lazyTick();
        if(level == null || level.isClientSide) return;
        if(!isController() && level.isLoaded(getController()) && getLoadedMember(getController()) == null){
            if(!level.getBlockState(getController()).is(getBlockState().getBlock())) removeController(true);
        }
        if(isController() && getWidth() == 1 && getHeight() == 1) queueNearbyControllers();
    }

    // Wait for saved block entities as well as chunks before rebuilding a controller
    @Override
    protected void updateConnectivity(){
        if(level == null || level.isClientSide) return;
        if(isController()){
            BlockPos opposite = getMainConnectionAxis() == Direction.Axis.X
                    ? worldPosition.offset(Math.max(1, getHeight()) - 1, Math.max(1, getWidth()) - 1, Math.max(1, getWidth()) - 1)
                    : worldPosition.offset(Math.max(1, getWidth()) - 1, Math.max(1, getWidth()) - 1, Math.max(1, getHeight()) - 1);
            if(!level.hasChunksAt(worldPosition, opposite)) return;
            for(BlockPos pos : BlockPos.betweenClosed(worldPosition, opposite)){
                if(!memberAvailable(pos)) return;
                for(Direction face : Direction.values()) if(!memberAvailable(pos.relative(face))) return;
            }
        }
        updateConnectivity = false;
        if(!isController()) return;
        // Keep custom types on Create's typed connectivity path when other mods redirect the base vault
        ConnectivityHandler.formMulti(this);
    }

    private boolean memberAvailable(BlockPos pos){
        return !level.hasChunkAt(pos) || !level.getBlockState(pos).is(getBlockState().getBlock()) || getLoadedMember(pos) != null;
    }

    // Defer formation until the placed or loaded block entities are available
    private void queueNearbyControllers(){
        if(level == null || level.isClientSide) return;
        queueController(worldPosition);
        for(Direction face : Direction.values()) queueController(worldPosition.relative(face));
    }

    private void queueController(BlockPos pos){
        if(!level.isLoaded(pos)) return;
        var member = getLoadedMember(pos);
        if(member == null || member.getMainConnectionAxis() != getMainConnectionAxis()
                || !level.isLoaded(member.getController())) return;
        if(member.getControllerBE() instanceof ConnectedVaultBlockEntity root && root.getType() == getType()){
            root.updateConnectivity = true;
        }
    }
}
