package com.rieno.gadgetsandgizmos.lib.client.input;

import com.mojang.blaze3d.platform.InputConstants;
import com.rieno.gadgetsandgizmos.lib.control.PlayerHeldKeys;
import com.rieno.gadgetsandgizmos.lib.network.HeldKeysPayload;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;
import java.util.LinkedHashSet;
import java.util.Set;

@EventBusSubscriber(modid = "gadgetsngizmos", value = Dist.CLIENT)
public final class HeldKeysClient{
    private static Set<String> previous = Set.of();
    private static Object connection;
    private static int ticks;
    private HeldKeysClient(){}
    @SubscribeEvent public static void tick(ClientTickEvent.Post evt){
        var mc = Minecraft.getInstance();
        if(connection != mc.getConnection()){ connection = mc.getConnection(); previous = Set.of(); ticks = 0; }
        if(mc.player == null || connection == null) return;
        Set<String> keys = new LinkedHashSet<>();
        if(mc.isWindowActive() && mc.screen == null && PlayerHeldKeys.enabled(mc.player)){
            long window = mc.getWindow().getWindow();
            for(int key = GLFW.GLFW_KEY_SPACE; key <= GLFW.GLFW_KEY_LAST && keys.size() < HeldKeysPayload.MAX_KEYS; key++){
                if(GLFW.glfwGetKey(window, key) == GLFW.GLFW_PRESS) keys.add(InputConstants.Type.KEYSYM.getOrCreate(key).getName());
            }
        }
        if(!keys.equals(previous) || !keys.isEmpty() && ++ticks >= 10){
            PacketDistributor.sendToServer(new HeldKeysPayload(keys)); previous = Set.copyOf(keys); ticks = 0;
        }
    }
}
