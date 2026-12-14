package com.rieno.gadgetsandgizmos.lib.client.compat;

import com.mojang.logging.LogUtils;
import net.minecraft.client.gui.screens.Screen;
import java.util.Arrays;

// Use FTB's own exclusion API without requiring FTB Library to be installed.
public final class FtbLibraryScreens{
    private FtbLibraryScreens(){}

    @SafeVarargs
    public static boolean excludeSidebar(Class<? extends Screen>... screens){
        try{
            Class<?> api = Class.forName("dev.ftb.mods.ftblibrary.api.client.FTBLibraryClientApi");
            api.getMethod("addSidebarScreenBlacklist", String[].class).invoke(api.getMethod("get").invoke(null),
                    (Object)Arrays.stream(screens).map(Class::getName).toArray(String[]::new));
            return true;
        }catch(ClassNotFoundException ignored){
            return false;
        }catch(ReflectiveOperationException | LinkageError err){
            LogUtils.getLogger().warn("Could not exclude projected screens from the FTB sidebar", err);
            return false;
        }
    }
}
