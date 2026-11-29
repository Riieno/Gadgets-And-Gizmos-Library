package com.rieno.gadgetsandgizmos.lib.compat.computercraft;

import com.rieno.gadgetsandgizmos.lib.control.ComputeUpgradeItem;
import com.rieno.gadgetsandgizmos.lib.script.PortableMedia;
import dan200.computercraft.api.media.IMedia;
import net.minecraft.core.HolderLookup;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;

// Adapt removable media without loading ComputerCraft from common item classes
public final class PortableMediaProvider implements IMedia{
    // Keep disabled minidisks recognised so loading a drive never changes its block state; only their data mount is withheld
    public static IMedia of(ItemStack stack){
        return stack.getItem() instanceof ComputeUpgradeItem item && item.kind() == ComputeUpgradeItem.Kind.MINIDISK
                ? new PortableMediaProvider() : null;
    }
    @Override public String getLabel(HolderLookup.Provider provider, ItemStack stack){ return PortableMedia.customLabel(stack); }
    @Override public boolean setLabel(ItemStack stack, String label){ PortableMedia.label(stack, label); return true; }
    @Override public PortableMediaMount createDataMount(ItemStack stack, ServerLevel level){
        var item = (ComputeUpgradeItem)stack.getItem();
        if(!item.enabled()) return null;
        try{
            var storage = PortableMedia.open(level.getServer(), PortableMedia.id(stack), item.capacity(),
                    com.rieno.gadgetsandgizmos.lib.script.ScriptMediaDirectories.Kind.MINIDISK);
            return new PortableMediaMount(new com.rieno.gadgetsandgizmos.lib.script.ScriptAvailableStorage(storage, item::enabled), storage);
        }
        catch(java.io.IOException ex){ throw new IllegalStateException("Cannot open minidisk storage", ex); }
    }
}
