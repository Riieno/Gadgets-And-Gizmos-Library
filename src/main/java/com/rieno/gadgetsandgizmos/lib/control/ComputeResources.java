package com.rieno.gadgetsandgizmos.lib.control;

import com.rieno.gadgetsandgizmos.lib.script.ScriptFileStorage;
import com.rieno.gadgetsandgizmos.lib.script.ScriptAvailableStorage;
import com.rieno.gadgetsandgizmos.lib.script.ScriptEmptyStorage;
import com.rieno.gadgetsandgizmos.lib.script.ScriptMountedStorage;
import com.rieno.gadgetsandgizmos.lib.script.ScriptMethods;
import com.rieno.gadgetsandgizmos.lib.script.PortableMedia;
import net.minecraft.server.MinecraftServer;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

// Aggregate every physical inventory in connected modules, retaining each disk's portable identity
public final class ComputeResources{
    public record Hardware(ComputeUpgradeItem.Kind kind, int tier, long capacity, int cores){
        public Hardware(ComputeUpgradeItem.Kind kind, int tier, long capacity){ this(kind, tier, capacity, 1); }
    }
    public record Volume(UUID id, String label, boolean removable, long capacity, ScriptFileStorage storage){
        @Override public String label(){
            try{ if(storage instanceof com.rieno.gadgetsandgizmos.lib.script.ScriptMediaLabel media){ String current = media.label(); if(current != null) return current; } }
            catch(IOException ignored){}
            return label;
        }
    }
    private ComputeResources(){}
    // Require presence only; ComputeBudget converts the installed capacities into execution and memory limits
    public static List<ComputeUpgradeItem.Kind> missingHardware(List<Hardware> hardware, boolean requiresCpu, boolean requiresRam){
        List<ComputeUpgradeItem.Kind> missing = new ArrayList<>();
        if(requiresCpu && hardware.stream().noneMatch(item -> item.kind() == ComputeUpgradeItem.Kind.CPU)) missing.add(ComputeUpgradeItem.Kind.CPU);
        if(requiresRam && hardware.stream().noneMatch(item -> item.kind() == ComputeUpgradeItem.Kind.RAM)) missing.add(ComputeUpgradeItem.Kind.RAM);
        return List.copyOf(missing);
    }
    public static List<Hardware> hardware(List<UpgradeModule> modules){
        List<Hardware> hardware = new ArrayList<>();
        for(var module : modules) for(var inventory : module.inventories()) for(int slot = 0; slot < inventory.getSlots(); slot++){
            var stack = inventory.getStackInSlot(slot);
            if(module.enabled() && stack.getItem() instanceof ComputeUpgradeItem item && item.enabled()) hardware.add(new Hardware(item.kind(), item.tier(), item.capacity(), item.cores()));
        }
        return List.copyOf(hardware);
    }
    public static List<Volume> volumes(MinecraftServer server, Supplier<List<UpgradeModule>> connected) throws IOException{
        List<Volume> volumes = new ArrayList<>();
        var ordered = new ArrayList<>(connected.get());
        ordered.sort(java.util.Comparator.comparing(module -> module instanceof net.minecraft.world.level.block.entity.BlockEntity entity
                ? entity.getBlockPos() : net.minecraft.core.BlockPos.ZERO));
        for(var module : ordered) for(var inventory : module.inventories()) for(int slot = 0; slot < inventory.getSlots(); slot++){
            if(!module.enabled()) continue;
            int index = slot;
            int layer = module.inventories().indexOf(inventory);
            var stack = inventory.getStackInSlot(slot);
            if(ComputeMedia.accepts(stack)){
                if(!(inventory instanceof net.neoforged.neoforge.items.IItemHandlerModifiable slots)) continue;
                var opened = stack.copy();
                UUID externalId = PortableMedia.id(opened);
                var medium = ComputeMedia.open(server, opened);
                if(!net.minecraft.world.item.ItemStack.isSameItemSameComponents(stack, opened)) slots.setStackInSlot(slot, opened);
                var externalItem = opened.getItem();
                ScriptFileStorage external = new ScriptAvailableStorage(medium.storage(),
                        () -> installed(connected.get(), module, layer, index, externalItem, externalId));
                if(volumes.stream().noneMatch(volume -> volume.id().equals(externalId)))
                    volumes.add(new Volume(externalId, opened.getHoverName().getString(), true, medium.capacity(), external));
                continue;
            }
            if(!(stack.getItem() instanceof ComputeUpgradeItem item) || !item.media() || !item.enabled()) continue;
            UUID id = PortableMedia.id(stack);
            if(volumes.stream().anyMatch(volume -> volume.id().equals(id))) continue;
            ScriptFileStorage storage = new ScriptAvailableStorage(PortableMedia.open(server, id, item.capacity(),
                    item.kind() == ComputeUpgradeItem.Kind.MINIDISK ? com.rieno.gadgetsandgizmos.lib.script.ScriptMediaDirectories.Kind.MINIDISK
                            : com.rieno.gadgetsandgizmos.lib.script.ScriptMediaDirectories.Kind.SSD),
                    () -> installed(connected.get(), module, layer, index, item, id));
            storage = new com.rieno.gadgetsandgizmos.lib.script.ScriptLabelledStorage(storage,
                    () -> PortableMedia.customLabel(installedStack(connected.get(), module, layer, index, item, id)), value -> {
                var current = installedModule(connected.get(), module, layer, index, item, id);
                if(current == null || !(current.inventories().get(layer) instanceof net.neoforged.neoforge.items.IItemHandlerModifiable slots))
                    throw new IllegalStateException("Media labels are unavailable");
                var renamed = slots.getStackInSlot(index).copy(); PortableMedia.label(renamed, value); slots.setStackInSlot(index, renamed);
            });
            volumes.add(new Volume(id, stack.getItem().getName(stack).getString(), item.kind() == ComputeUpgradeItem.Kind.MINIDISK, item.capacity(), storage));
        }
        return List.copyOf(volumes);
    }
    private static boolean installed(List<UpgradeModule> connected, UpgradeModule origin, int layer, int slot, net.minecraft.world.item.Item item, UUID id){
        return installedModule(connected, origin, layer, slot, item, id) != null;
    }
    private static net.minecraft.world.item.ItemStack installedStack(List<UpgradeModule> connected, UpgradeModule origin, int layer, int slot, net.minecraft.world.item.Item item, UUID id){
        var module = installedModule(connected, origin, layer, slot, item, id);
        return module == null ? net.minecraft.world.item.ItemStack.EMPTY : module.inventories().get(layer).getStackInSlot(slot);
    }
    private static UpgradeModule installedModule(List<UpgradeModule> connected, UpgradeModule origin, int layer, int slot, net.minecraft.world.item.Item item, UUID id){
        if(item instanceof ComputeUpgradeItem upgrade && !upgrade.enabled()) return null;
        for(var module : connected){
            boolean same = module == origin || module instanceof net.minecraft.world.level.block.entity.BlockEntity current
                    && origin instanceof net.minecraft.world.level.block.entity.BlockEntity previous
                    && current.getLevel() == previous.getLevel() && current.getBlockPos().equals(previous.getBlockPos());
            if(!same || !module.enabled() || layer >= module.inventories().size()) continue;
            var stack = module.inventories().get(layer).getStackInSlot(slot);
            if(stack.getItem() == item && PortableMedia.matches(stack, id)) return module;
        }
        return null;
    }
    public static String mountPath(List<Volume> volumes, Volume volume){
        if(volume.storage() instanceof com.rieno.gadgetsandgizmos.lib.script.ScriptPooledStorage) return "ssd";
        if(!volume.removable()) return "ssd_" + volume.id().toString().replace("-", "");
        int index = 0;
        for(var candidate : volumes) if(candidate.removable()){
            index++;
            if(candidate.id().equals(volume.id())) return index == 1 ? "disk" : "disk" + index;
        }
        throw new IllegalArgumentException("The disk is not connected");
    }
    public static ScriptMethods driveMethods(Volume volume, String path){
        var methods = new ScriptMethods();
        methods.bind("isDiskPresent", args -> { try{ return new Object[]{volume.storage().exists("")}; }catch(IOException ex){ return new Object[]{false}; } });
        methods.bind("hasData", args -> methods.call("isDiskPresent", List.of()));
        methods.bind("getDiskLabel", args -> {
            volume.storage().exists("");
            return new Object[]{volume.storage() instanceof com.rieno.gadgetsandgizmos.lib.script.ScriptMediaLabel media ? media.label() : volume.label()};
        });
        methods.bind("setDiskLabel", args -> {
            Object value = args.isEmpty() ? null : args.getFirst();
            if(value != null && !(value instanceof String)) throw new IllegalArgumentException("Expected a string or nil");
            if(!(volume.storage() instanceof com.rieno.gadgetsandgizmos.lib.script.ScriptMediaLabel media)) throw new IOException("Media labels are unavailable");
            media.label((String)value); return new Object[0];
        });
        methods.bind("getCapacity", args -> new Object[]{com.rieno.gadgetsandgizmos.lib.script.ScriptStorageCapacity.of(volume.storage(), "").capacity()});
        methods.bind("getFreeSpace", args -> new Object[]{com.rieno.gadgetsandgizmos.lib.script.ScriptStorageCapacity.of(volume.storage(), "").freeSpace()});
        methods.bind("getDiskID", args -> new Object[]{null});
        methods.bind("getMediaId", args -> new Object[]{volume.id().toString()});
        methods.bind("getMountPath", args -> { volume.storage().exists(""); return new Object[]{path}; });
        return methods;
    }
    public static ScriptFileStorage storage(List<Volume> volumes){
        if(volumes.isEmpty()) return null;
        var root = volumes.stream().filter(volume -> !volume.removable()).findFirst();
        var storage = new ScriptMountedStorage(root.<ScriptFileStorage>map(Volume::storage).orElseGet(ScriptEmptyStorage::new));
        for(var volume : volumes) storage.mount(mountPath(volumes, volume), volume.storage());
        return storage;
    }

    // Open a controller's built-in drive, persisted under its own media id and never removable
    public static Volume internalVolume(MinecraftServer server, UUID id, String label, long capacity) throws IOException{
        var storage = PortableMedia.open(server, id, capacity, com.rieno.gadgetsandgizmos.lib.script.ScriptMediaDirectories.Kind.SSD);
        return new Volume(id, label, false, capacity, storage);
    }

    public static List<Volume> pooled(List<Volume> volumes) throws IOException{
        return pooled(volumes, () -> 0L);
    }

    // Pool fixed drives while reserving space a host stores outside the file tree, such as a saved graph
    public static List<Volume> pooled(List<Volume> volumes, java.util.function.LongSupplier reserved) throws IOException{
        var ssds = volumes.stream().filter(volume -> !volume.removable()).toList();
        List<Volume> result = new ArrayList<>();
        if(!ssds.isEmpty()){
            var storage = new com.rieno.gadgetsandgizmos.lib.script.ScriptPooledStorage(ssds.stream().map(Volume::storage).toList(), reserved);
            result.add(new Volume(ssds.getFirst().id(), "SSD", false, storage.capacity(), storage));
        }
        result.addAll(volumes.stream().filter(Volume::removable).toList());
        return List.copyOf(result);
    }
}
