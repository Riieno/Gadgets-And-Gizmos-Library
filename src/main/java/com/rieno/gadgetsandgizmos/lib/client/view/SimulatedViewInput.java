package com.rieno.gadgetsandgizmos.lib.client.view;

import com.mojang.blaze3d.platform.InputConstants;
import com.rieno.gadgetsandgizmos.lib.GadgetsNGizmosLibrary;
import com.rieno.gadgetsandgizmos.lib.compat.OptionalSubscriber;
import com.rieno.gadgetsandgizmos.lib.physics.WorldSpaces;
import com.rieno.gadgetsandgizmos.lib.view.ViewInteractionContext;
import dev.simulated_team.simulated.content.blocks.throttle_lever.ThrottleLeverBlockEntity;
import dev.simulated_team.simulated.content.blocks.throttle_lever.ThrottleLeverClientGripHandler;
import dev.simulated_team.simulated.events.SimulatedCommonClientEvents;
import dev.simulated_team.simulated.util.click_interactions.InteractCallback;
import dev.simulated_team.simulated.util.hold_interaction.HoldInteractionManager;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;

// Forward camera interaction to Simulated only when its native input system is installed
@OptionalSubscriber(modid = GadgetsNGizmosLibrary.MOD_ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class SimulatedViewInput implements ViewInteractionClient.InputHandler{
    @SubscribeEvent
    public static void setup(FMLClientSetupEvent evt){ evt.enqueueWork(() -> ViewInteractionClient.register(new SimulatedViewInput())); }
    @Override
    public boolean use(boolean down){
        var mc = Minecraft.getInstance();
        if(mc.player == null || mc.level == null) return false;
        var cursor = ViewInteractionContext.cursor(mc.player);
        if(down && cursor != null){
            var ref = cursor.target().reference();
            var lever = WorldSpaces.find(mc.level, ref.subLevelId(), ref.blockPos(), WorldSpaces.SearchMode.ANY, ThrottleLeverBlockEntity.class);
            if(lever != null) ThrottleLeverClientGripHandler.tickGrip(lever);
        }
        var key = mc.options.keyUse.getKey();
        var input = key.getType() == InputConstants.Type.MOUSE ? InteractCallback.Input.mouse(key.getValue())
                : key.getType() == InputConstants.Type.SCANCODE ? InteractCallback.Input.key(-1, key.getValue())
                : InteractCallback.Input.key(key.getValue(), 0);
        return SimulatedCommonClientEvents.onBeforeMouseInput(input, 0, down ? 1 : 0).cancelled();
    }
    @Override public boolean captured(){ return HoldInteractionManager.isActive(); }
    @Override public boolean scroll(double horizontal, double vertical){ return SimulatedCommonClientEvents.onMouseScroll(horizontal, vertical).cancelled(); }
    @Override
    public boolean key(int key, int scanCode, int action, int modifiers){
        if(SimulatedCommonClientEvents.onBeforeMouseInput(InteractCallback.Input.key(key, scanCode), modifiers, action).cancelled()) return true;
        SimulatedCommonClientEvents.onAfterKeyPress(key, scanCode, action, modifiers);
        return false;
    }
    @Override
    public boolean mouse(int button, int action, int modifiers){
        if(SimulatedCommonClientEvents.onBeforeMouseInput(InteractCallback.Input.mouse(button), modifiers, action).cancelled()) return true;
        SimulatedCommonClientEvents.onAfterMouseInput(button, action, modifiers);
        return false;
    }
    @Override
    public void release(){
        if(!HoldInteractionManager.isActive()) return;
        for(var handler : dev.simulated_team.simulated.index.SimClickInteractions.CLICK_INTERACTION_ENTRIES){
            if(handler instanceof dev.simulated_team.simulated.util.hold_interaction.BlockHoldInteraction hold && hold.isActive()) hold.release();
        }
        HoldInteractionManager.stop();
    }
}
