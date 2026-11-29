package com.rieno.gadgetsandgizmos.lib.control;

import com.rieno.gadgetsandgizmos.lib.script.PortableMedia;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import java.io.IOException;
import java.util.*;

// Sample the actual media files for standalone, packed and embedded upgrade modules
public final class ComputeMediaIndicators{
    private static final Set<UpgradeModule> TRACKED = Collections.newSetFromMap(new WeakHashMap<>());
    private static boolean installed;
    private ComputeMediaIndicators(){}
    public static synchronized void track(UpgradeModule module){
        if(!installed){ installed = true; NeoForge.EVENT_BUS.addListener(ComputeMediaIndicators::tick); }
        TRACKED.add(module);
    }
    private static synchronized void tick(ServerTickEvent.Post event){
        if(event.getServer().getTickCount() % 20 != 0) return;
        for(var module : List.copyOf(TRACKED)){
            if(!(module instanceof BlockEntity entity) || entity.getLevel() == null || entity.getLevel().getServer() != event.getServer()) continue;
            if(entity.isRemoved() || UpgradeModuleConnections.find(entity.getLevel(), entity.getBlockPos()) != module){ TRACKED.remove(module); continue; }
            refresh(module);
        }
    }
    public static int status(long used, long capacity){ return used >= capacity * .95D ? 2 : used >= capacity * .75D ? 1 : 0; }
    public static int color(int status){ return status >= 2 ? 0xFFFF3838 : status == 1 ? 0xFFFFA020 : 0xFF44E060; }
    public static void refresh(UpgradeModule module){
        if(!module.enabled() || !(module instanceof BlockEntity entity) || entity.getLevel() == null || entity.getLevel().getServer() == null) return;
        for(int layer = 0; layer < module.inventories().size(); layer++) for(int slot = 0; slot < module.inventories().get(layer).getSlots(); slot++){
            var stack = module.inventories().get(layer).getStackInSlot(slot); int fill = 0;
            if(stack.getItem() instanceof ComputeUpgradeItem item && item.media() && item.enabled()) try{
                var disk = PortableMedia.open(entity.getLevel().getServer(), PortableMedia.id(stack), item.capacity(),
                        item.kind() == ComputeUpgradeItem.Kind.MINIDISK ? com.rieno.gadgetsandgizmos.lib.script.ScriptMediaDirectories.Kind.MINIDISK
                                : com.rieno.gadgetsandgizmos.lib.script.ScriptMediaDirectories.Kind.SSD);
                fill = status(disk.used(), disk.capacity());
            }catch(IOException ex){ fill = 2; }
            module.mediaUsage(layer, slot, fill);
        }
    }
}
