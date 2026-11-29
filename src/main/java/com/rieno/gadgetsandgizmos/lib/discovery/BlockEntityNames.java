package com.rieno.gadgetsandgizmos.lib.discovery;

import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;

// Apply names through native contracts before retaining a generic discovery label
public final class BlockEntityNames{
    public static final String PERSISTENT_KEY = "CreateThrustersControllerLabel";
    private BlockEntityNames(){}

    public static boolean apply(@Nullable BlockEntity target, @Nullable String name){
        if(target == null || target.getLevel() == null) return false;
        String val = name == null || name.isBlank() ? null : name.strip();
        if(target instanceof INamedBlockEntity named){
            named.setCustomName(val);
        }else if(!invoke(target, String.class, val)
                && !invoke(target, Component.class, val == null ? Component.empty() : Component.literal(val))){
            if(val == null) target.getPersistentData().remove(PERSISTENT_KEY);
            else target.getPersistentData().putString(PERSISTENT_KEY, val);
        }
        target.setChanged();
        target.getLevel().sendBlockUpdated(target.getBlockPos(), target.getBlockState(), target.getBlockState(), 3);
        return true;
    }
    private static boolean invoke(BlockEntity target, Class<?> type, @Nullable Object val){
        try{
            target.getClass().getMethod("setCustomName", type).invoke(target, val);
            return true;
        }catch(ReflectiveOperationException ignored){ return false; }
    }
}
