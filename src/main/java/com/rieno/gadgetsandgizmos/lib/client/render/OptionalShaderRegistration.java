package com.rieno.gadgetsandgizmos.lib.client.render;

import com.mojang.logging.LogUtils;
import net.minecraft.resources.ResourceLocation;
import java.io.IOException;

// Keep an optional visual effect's compilation failure from aborting the complete client resource reload.
public final class OptionalShaderRegistration{
    @FunctionalInterface public interface Registration{
        void register() throws IOException;
    }
    private OptionalShaderRegistration(){}

    // Callers clear their previous shader before registering, then retain their unavailable-shader render guard on failure.
    public static boolean register(ResourceLocation id, Registration registration){
        java.util.Objects.requireNonNull(id);
        java.util.Objects.requireNonNull(registration);
        try{
            registration.register();
            return true;
        }catch(IOException | RuntimeException ex){
            LogUtils.getLogger().warn("Could not register optional shader {}; its effect is unavailable until the next resource reload", id, ex);
            return false;
        }
    }
}
