package com.rieno.gadgetsandgizmos.lib.mixin;

import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

// Look up any mod's registered container screen so tutorials can build a sandbox instance of it
@Mixin(MenuScreens.class)
public interface MenuScreensInvoker{
    @Invoker("getConstructor")
    static <T extends AbstractContainerMenu> MenuScreens.ScreenConstructor<T, ?> gadgetsngizmos$getConstructor(MenuType<T> type){
        throw new AssertionError();
    }
}
