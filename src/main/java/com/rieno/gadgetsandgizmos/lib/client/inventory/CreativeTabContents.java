package com.rieno.gadgetsandgizmos.lib.client.inventory;

import com.rieno.gadgetsandgizmos.lib.mixin.CreativeTabContentsAccess;
import net.minecraft.client.Minecraft;

// Rebuild cached creative entries after a consumer changes feature availability
public final class CreativeTabContents{
    private CreativeTabContents(){}
    public static void refresh(){
        Minecraft mc = Minecraft.getInstance();
        if(!mc.isRunning()) return;
        mc.execute(() -> {
            var parameters = CreativeTabContentsAccess.gg$parameters();
            if(parameters != null) CreativeTabContentsAccess.gg$build(parameters);
        });
    }
}
