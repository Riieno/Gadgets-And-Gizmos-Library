package com.rieno.gadgetsandgizmos.lib.compat.computercraft;

import com.rieno.gadgetsandgizmos.lib.control.ComputeResources;
import com.rieno.gadgetsandgizmos.lib.control.UpgradeModule;
import com.rieno.gadgetsandgizmos.lib.script.ScriptStorageCapacity;
import dan200.computercraft.api.lua.*;
import dan200.computercraft.api.peripheral.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;

// Mount a live compute cluster's physical media on each attached native computer
public final class ComputeStoragePeripheral implements IDynamicPeripheral{
    private static final Map<BlockEntity, ComputeStoragePeripheral> LIVE = new IdentityHashMap<>();
    private static boolean installed;
    private static final String[] METHODS = {"getDisks", "getMountPath", "getFreeSpace", "getCapacity", "getDiskLabel", "setDiskLabel"};
    private record Mounted(String path, AtomicBoolean active){}
    private final BlockEntity owner;
    private final Supplier<List<UpgradeModule>> modules;
    private final com.rieno.gadgetsandgizmos.lib.control.ComputeVolumeCache media = new com.rieno.gadgetsandgizmos.lib.control.ComputeVolumeCache();
    private final Map<IComputerAccess, Map<UUID, Mounted>> attached = new IdentityHashMap<>();
    private final Set<IComputerAccess> requested = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private List<ComputeResources.Volume> volumes = List.of();
    private ComputeStoragePeripheral(BlockEntity owner, Supplier<List<UpgradeModule>> modules){ this.owner = owner; this.modules = modules; }
    public static ComputeStoragePeripheral of(BlockEntity owner, Supplier<List<UpgradeModule>> modules){
        if(owner.getLevel() == null || owner.getLevel().isClientSide) return null;
        if(!installed){
            installed = true;
            NeoForge.EVENT_BUS.addListener(ComputeStoragePeripheral::tick);
            NeoForge.EVENT_BUS.addListener(ComputeStoragePeripheral::stop);
        }
        return LIVE.computeIfAbsent(owner, ignored -> new ComputeStoragePeripheral(owner, modules));
    }
    private static void tick(ServerTickEvent.Post event){
        for(var peripheral : List.copyOf(LIVE.values())){
            if(peripheral.owner.getLevel() == null || peripheral.owner.getLevel().getServer() != event.getServer()) continue;
            if(peripheral.owner.isRemoved()){ peripheral.close(); LIVE.remove(peripheral.owner); }
            else if(!peripheral.attached.isEmpty()) peripheral.refresh();
        }
    }
    private static void stop(ServerStoppedEvent event){
        for(var peripheral : List.copyOf(LIVE.values())) if(peripheral.owner.getLevel() != null && peripheral.owner.getLevel().getServer() == event.getServer()){
            peripheral.close(); LIVE.remove(peripheral.owner);
        }
    }
    @Override public String getType(){ return "compute_module"; }
    @Override public Object getTarget(){ return owner; }
    @Override public boolean equals(IPeripheral other){ return other instanceof ComputeStoragePeripheral peripheral && peripheral.owner == owner; }
    @Override public String[] getMethodNames(){ return METHODS.clone(); }
    @Override public void attach(IComputerAccess computer){
        requested.add(computer);
        server(() -> { if(requested.contains(computer) && !owner.isRemoved()){ attached.computeIfAbsent(computer, ignored -> new LinkedHashMap<>()); refresh(); } });
    }
    @Override public void detach(IComputerAccess computer){
        requested.remove(computer);
        server(() -> {
            var mounts = attached.remove(computer); if(mounts == null) return;
            mounts.values().forEach(mounted -> { mounted.active().set(false); unmount(computer, mounted.path()); });
        });
    }
    private void server(Runnable action){
        var server = owner.getLevel() == null ? null : owner.getLevel().getServer();
        if(server == null || server.isSameThread()) action.run(); else server.execute(action);
    }
    private static void unmount(IComputerAccess computer, String path){ try{ computer.unmount(path); }catch(RuntimeException ignored){} }
    private void close(){ for(var computer : List.copyOf(attached.keySet())) detach(computer); volumes = List.of(); media.invalidate(); }
    public void refresh(){
        try{
            volumes = owner.isRemoved() || owner.getLevel() == null || owner.getLevel().getServer() == null ? List.of()
                    : media.get(owner.getLevel().getServer(), modules);
        }catch(IOException ex){ volumes = List.of(); }
        Set<UUID> desired = new HashSet<>(); volumes.forEach(volume -> desired.add(volume.id()));
        for(var entry : attached.entrySet()){
            var computer = entry.getKey(); var mounts = entry.getValue(); boolean changed = false;
            if(!requested.contains(computer)) continue;
            for(var id : List.copyOf(mounts.keySet())) if(!desired.contains(id)){
                var removed = mounts.remove(id); removed.active().set(false); unmount(computer, removed.path()); changed = true;
            }
            for(var volume : volumes) if(!mounts.containsKey(volume.id())) try{
                var active = new AtomicBoolean(true);
                String base = "compute_" + Long.toUnsignedString(owner.getBlockPos().asLong(), 16) + "_" + ComputeResources.mountPath(volumes, volume);
                String path = computer.mountWritable(base, PortableMediaMount.connected(volume.storage(), () -> active.get() && requested.contains(computer)));
                if(path != null){ mounts.put(volume.id(), new Mounted(path, active)); changed = true; }
            }catch(IOException | RuntimeException ignored){}
            if(changed && requested.contains(computer)) try{ computer.queueEvent("compute_storage_changed", computer.getAttachmentName()); }catch(RuntimeException ignored){}
        }
    }
    @Override public MethodResult callMethod(IComputerAccess computer, ILuaContext context, int method, IArguments arguments) throws LuaException{
        Object[] args = arguments.getAll();
        return context.executeMainThreadTask(() -> {
            try{ return call(computer, METHODS[method], args); }
            catch(Exception ex){ throw new LuaException(ex.getMessage() == null ? "Storage is unavailable" : ex.getMessage()); }
        });
    }
    private Object[] call(IComputerAccess computer, String method, Object[] args) throws Exception{
        refresh();
        if(method.equals("getDisks")){
            List<Map<String, Object>> disks = new ArrayList<>();
            for(var volume : volumes){
                var data = new LinkedHashMap<String, Object>(); data.put("id", volume.id().toString()); data.put("label", volume.label());
                data.put("removable", volume.removable()); data.put("capacity", volume.capacity()); data.put("freeSpace", ScriptStorageCapacity.of(volume.storage(), "").freeSpace());
                String path = path(computer, volume); if(path != null) data.put("path", path); disks.add(data);
            }
            return new Object[]{disks};
        }
        if((method.equals("getFreeSpace") || method.equals("getCapacity")) && (args.length == 0 || args[0] == null)){
            long total = 0; for(var volume : volumes){ var disk = ScriptStorageCapacity.of(volume.storage(), ""); total += method.equals("getFreeSpace") ? disk.freeSpace() : disk.capacity(); }
            return new Object[]{total};
        }
        var volume = select(computer, args.length == 0 ? null : args[0]);
        if(method.equals("getMountPath")) return new Object[]{path(computer, volume)};
        var bindings = ComputeResources.driveMethods(volume, path(computer, volume));
        return bindings.call(method, method.equals("setDiskLabel") ? Arrays.asList(args.length > 1 ? args[1] : null) : List.of());
    }
    private ComputeResources.Volume select(IComputerAccess computer, Object key) throws IOException{
        for(int idx = 0; idx < volumes.size(); idx++){
            var volume = volumes.get(idx);
            if(key instanceof Number number && number.doubleValue() == idx + 1 || key instanceof String text && (text.equals(volume.id().toString()) || text.equals(path(computer, volume)))) return volume;
        }
        throw new IOException("Choose a disk by its index, media ID, or mount path");
    }
    private String path(IComputerAccess computer, ComputeResources.Volume volume){
        var mounts = attached.get(computer); var mounted = mounts == null ? null : mounts.get(volume.id()); return mounted == null ? null : mounted.path();
    }
}
