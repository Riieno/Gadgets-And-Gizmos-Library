package com.rieno.gadgetsandgizmos.lib.inventory;

import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;

// Resolve local storage for block entities that cannot implement LocalResourceStorage themselves
public final class LocalResourceStorages{
    private static final List<Function<BlockEntity, LocalResourceStorage>> PROVIDERS = new CopyOnWriteArrayList<>();
    private LocalResourceStorages(){}

    // Register an adapter which returns null for block entities it does not own
    public static void register(Function<BlockEntity, LocalResourceStorage> provider){
        PROVIDERS.add(Objects.requireNonNull(provider, "provider"));
    }

    // Get the block entity's own local storage, or an adapter registered for it
    public static LocalResourceStorage find(BlockEntity target){
        if(target == null) return null;
        if(target instanceof LocalResourceStorage storage) return storage;
        for(var provider : PROVIDERS){
            var res = provider.apply(target);
            if(res != null) return res;
        }
        return null;
    }

    public static boolean has(BlockEntity target){ return find(target) != null; }
}
