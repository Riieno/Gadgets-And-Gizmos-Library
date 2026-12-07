package com.rieno.gadgetsandgizmos.lib.sound;

import com.rieno.gadgetsandgizmos.lib.device.WirelessDevices;
import com.rieno.gadgetsandgizmos.lib.graph.GraphSoundPlayback;
import com.rieno.gadgetsandgizmos.lib.media.*;
import com.rieno.gadgetsandgizmos.lib.network.SpatialSoundPayload;
import com.rieno.gadgetsandgizmos.lib.physics.WorldSpaces;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.network.PacketDistributor;
import java.util.*;

// Share movable speaker identity, wireless playback and optional native CC audio.
public class WirelessSpeakerBlockEntity extends BlockEntity implements WirelessAudioOutput{
    public static final String ITEM_DATA = "gadgetsngizmos:wireless_device";
    private UUID deviceId = UUID.randomUUID();
    private UUID mediaSourceId;
    private MediaPlaybackState media = MediaPlaybackState.EMPTY;
    private Object peripheral;
    private boolean peripheralChecked;
    private final Set<String> sounds = new HashSet<>();
    public WirelessSpeakerBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state){ super(type, pos, state); }
    public UUID deviceId(){ return deviceId; }
    public static UUID itemId(ItemStack stack){
        var tag = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getCompound(ITEM_DATA);
        return tag.hasUUID("Id") ? tag.getUUID("Id") : null;
    }
    public static UUID ensureItemId(ItemStack stack){
        UUID id = itemId(stack);
        if(id == null){ id = UUID.randomUUID(); writeItem(stack, id); }
        return id;
    }
    public static void writeItem(ItemStack stack, UUID id){
        var tag = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        var device = new CompoundTag(); device.putUUID("Id", id); tag.put(ITEM_DATA, device);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
    }
    public void restore(ItemStack stack){
        UUID id = itemId(stack); if(id != null) deviceId = id; setChanged();
    }
    public void tick(){
        if(level == null) return;
        if(level.isClientSide){
            // Bound outputs share one decoder and timeline with their tablet.
            if(mediaSourceId != null && media.discId() != null)
                MediaSources.observe(mediaSourceId, media, WorldSpaces.toWorldPosition(this, worldPosition.getCenter()), false);
            return;
        }
        var server = level.getServer(); if(server == null) return;
        var devices = WirelessDevices.get(server); devices.observe(deviceId, this);
        var device = devices.device(deviceId);
        UUID sourceId = device == null ? null : device.tabletId();
        var next = sourceId == null ? MediaPlaybackState.EMPTY : WirelessMedia.state(server, sourceId);
        if(!Objects.equals(mediaSourceId, sourceId) || !media.equals(next)){
            mediaSourceId = sourceId;
            media = next;
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 2);
        }
        if(peripheral != null) invokePeripheral("update");
    }
    // Optional types are created only when the CC integration actually requests the capability.
    public Object peripheral(){
        if(!peripheralChecked){
            peripheralChecked = true;
            try{ peripheral = Class.forName("com.rieno.gadgetsandgizmos.lib.compat.computercraft.ExternalSpeakerPeripheral")
                    .getConstructor(BlockEntity.class).newInstance(this); }
            catch(ReflectiveOperationException | LinkageError ignored){}
        }
        return peripheral;
    }
    private void invokePeripheral(String method){
        try{ peripheral.getClass().getMethod(method).invoke(peripheral); }
        catch(ReflectiveOperationException | LinkageError ignored){}
    }
    @Override public void play(String playbackId, GraphSoundPlayback.Settings settings, boolean stop, boolean updateOnly){
        ServerLevel serverLevel = com.rieno.gadgetsandgizmos.lib.physics.SableLevelApi.serverLevel(level);
        if(serverLevel == null) return;
        String id = playbackId + ":speaker:" + deviceId;
        if(stop) sounds.remove(playbackId); else sounds.add(playbackId);
        var local = worldPosition.getCenter(); var world = WorldSpaces.toWorldPosition(this, local);
        var payload = new SpatialSoundPayload(id, stop ? "" : settings.sound(), world.x, world.y, world.z,
                settings.volume(), settings.pitch(), settings.loop(), stop, WorldSpaces.containingId(this), local.x, local.y, local.z, updateOnly);
        if(stop || updateOnly) PacketDistributor.sendToPlayersInDimension(serverLevel, payload);
        else PacketDistributor.sendToPlayersNear(serverLevel, null, world.x, world.y, world.z, Math.max(32, settings.volume() * 16), payload);
    }
    @Override public void setRemoved(){
        if(level != null && !level.isClientSide){
            var empty = new GraphSoundPlayback.Settings("", false, 0, 0, 0, 0, 1, false);
            for(String id : Set.copyOf(sounds)) play(id, empty, true, false);
            if(peripheral != null) invokePeripheral("stop");
        }
        super.setRemoved();
    }
    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider provider){
        super.saveAdditional(tag, provider); tag.putUUID("DeviceId", deviceId);
    }
    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider provider){
        super.loadAdditional(tag, provider); if(tag.hasUUID("DeviceId")) deviceId = tag.getUUID("DeviceId");
        mediaSourceId = tag.hasUUID("MediaSourceId") ? tag.getUUID("MediaSourceId") : null;
        media = tag.contains("Media") ? MediaPlaybackState.fromTag(tag.getCompound("Media")) : MediaPlaybackState.EMPTY;
    }
    @Override public CompoundTag getUpdateTag(HolderLookup.Provider provider){
        var tag = super.getUpdateTag(provider); tag.putUUID("DeviceId", deviceId); tag.put("Media", media.toTag());
        if(mediaSourceId != null) tag.putUUID("MediaSourceId", mediaSourceId);
        return tag;
    }
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket(){ return ClientboundBlockEntityDataPacket.create(this); }
}
