package com.rieno.gadgetsandgizmos.lib.device;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.saveddata.SavedData;
import java.lang.ref.WeakReference;
import java.util.*;

// Persist device identity and tablet ownership independently of either item's position.
public final class WirelessDevices extends SavedData{
    private static final Factory<WirelessDevices> FACTORY = new Factory<>(WirelessDevices::new, WirelessDevices::load);
    private final Map<UUID, Device> devices = new LinkedHashMap<>();
    private final Map<UUID, Set<String>> hosts = new LinkedHashMap<>();
    private final Map<UUID, WeakReference<BlockEntity>> loaded = new HashMap<>();
    public record Device(UUID id, UUID tabletId, String type, String name){}
    public static WirelessDevices get(MinecraftServer server){
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, "gadgetsngizmos_wireless_devices");
    }
    public boolean bind(UUID deviceId, UUID tabletId, String type, String name){
        if(deviceId == null || tabletId == null || type == null || name == null) return false;
        if(devices.values().stream().filter(device -> tabletId.equals(device.tabletId()) && !device.id().equals(deviceId)).count() >= 128) return false;
        Device next = new Device(deviceId, tabletId, type, name);
        if(!next.equals(devices.put(deviceId, next))) setDirty();
        return true;
    }
    public Device device(UUID id){ return devices.get(id); }
    public List<Device> devices(UUID tabletId){ return devices.values().stream().filter(device -> tabletId.equals(device.tabletId())).toList(); }
    public boolean unbind(UUID deviceId, UUID tabletId){
        Device device = devices.get(deviceId);
        if(device == null || !device.tabletId().equals(tabletId)) return false;
        devices.remove(deviceId); setDirty(); return true;
    }
    public void hosts(UUID tabletId, Set<String> identities){
        Set<String> next = Set.copyOf(identities);
        if(next.equals(hosts.getOrDefault(tabletId, Set.of()))) return;
        if(next.isEmpty()) hosts.remove(tabletId); else hosts.put(tabletId, next);
        setDirty();
    }
    public List<Device> forHost(String host){
        return devices.values().stream().filter(device -> hosts.getOrDefault(device.tabletId(), Set.of()).contains(host)).toList();
    }
    public void observe(UUID id, BlockEntity block){ loaded.put(id, new WeakReference<>(block)); }
    public BlockEntity loaded(UUID id){
        var ref = loaded.get(id); var block = ref == null ? null : ref.get();
        if(block == null || block.isRemoved() || block.getLevel() == null || !block.getLevel().hasChunkAt(block.getBlockPos())){
            loaded.remove(id); return null;
        }
        return block;
    }
    @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider provider){
        ListTag rows = new ListTag();
        for(Device device : devices.values()){
            var row = new CompoundTag(); row.putUUID("Id", device.id()); row.putUUID("Tablet", device.tabletId());
            row.putString("Type", device.type()); row.putString("Name", device.name()); rows.add(row);
        }
        tag.put("Devices", rows); var groups = new CompoundTag();
        hosts.forEach((id, values) -> { var list = new ListTag(); values.forEach(value -> list.add(StringTag.valueOf(value))); groups.put(id.toString(), list); });
        tag.put("Hosts", groups); return tag;
    }
    private static WirelessDevices load(CompoundTag tag, HolderLookup.Provider provider){
        var store = new WirelessDevices();
        for(Tag raw : tag.getList("Devices", Tag.TAG_COMPOUND)){
            var row = (CompoundTag)raw;
            if(row.hasUUID("Id") && row.hasUUID("Tablet")) store.devices.put(row.getUUID("Id"), new Device(row.getUUID("Id"), row.getUUID("Tablet"), row.getString("Type"), row.getString("Name")));
        }
        var groups = tag.getCompound("Hosts");
        for(String key : groups.getAllKeys()){
            try{ Set<String> values = new LinkedHashSet<>(); groups.getList(key, Tag.TAG_STRING).forEach(value -> values.add(value.getAsString())); store.hosts.put(UUID.fromString(key), Set.copyOf(values)); }
            catch(IllegalArgumentException ignored){}
        }
        return store;
    }
}
