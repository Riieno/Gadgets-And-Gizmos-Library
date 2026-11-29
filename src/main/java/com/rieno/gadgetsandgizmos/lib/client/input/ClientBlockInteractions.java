package com.rieno.gadgetsandgizmos.lib.client.input;

import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Predicate;

// Route screen attacks before vanilla can send creative or survival block-breaking input
public final class ClientBlockInteractions{
    private static final Map<ResourceLocation, Predicate<BlockHitResult>> ATTACKS = new LinkedHashMap<>();
    private static boolean registered;
    private ClientBlockInteractions(){}

    public static synchronized void registerAttack(ResourceLocation owner, Predicate<BlockHitResult> handler){
        if(ATTACKS.putIfAbsent(Objects.requireNonNull(owner), Objects.requireNonNull(handler)) != null)
            throw new IllegalStateException("Block attack handler already registered: " + owner);
        if(registered) return;
        registered = true;
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, ClientBlockInteractions::attack);
    }

    private static void attack(InputEvent.InteractionKeyMappingTriggered event){
        var mc = Minecraft.getInstance();
        if(!event.isAttack() || mc.screen != null || mc.player == null || mc.level == null
                || !mc.player.getMainHandItem().isEmpty() || !(mc.hitResult instanceof BlockHitResult hit)) return;
        for(var handler : ATTACKS.values()){
            if(!handler.test(hit)) continue;
            event.setSwingHand(false);
            event.setCanceled(true);
            return;
        }
    }
}
