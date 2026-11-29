package com.rieno.gadgetsandgizmos.lib.mixin;

import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

// Access vanilla's cached creative inventory contents on the client
@Mixin(CreativeModeTabs.class)
public interface CreativeTabContentsAccess{
    @Accessor("CACHED_PARAMETERS")
    static CreativeModeTab.ItemDisplayParameters gg$parameters(){ throw new UnsupportedOperationException(); }
    @Invoker("buildAllTabContents")
    static void gg$build(CreativeModeTab.ItemDisplayParameters parameters){ throw new UnsupportedOperationException(); }
}
