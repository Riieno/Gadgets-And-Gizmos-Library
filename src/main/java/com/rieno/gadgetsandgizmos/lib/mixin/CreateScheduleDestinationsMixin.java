package com.rieno.gadgetsandgizmos.lib.mixin;

import com.rieno.gadgetsandgizmos.lib.create.schedule.ScheduleDestinationPackets;
import com.rieno.gadgetsandgizmos.lib.create.schedule.ScheduleDestinationProvider;
import com.simibubi.create.content.trains.schedule.DestinationSuggestions;
import com.simibubi.create.content.trains.schedule.IScheduleInput;
import com.simibubi.create.content.trains.schedule.ScheduleScreen;
import net.createmod.catnip.data.IntAttached;
import net.neoforged.neoforge.network.PacketDistributor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

// Reuse Create's typing, selection and wildcard handling with item-provided destinations
@Mixin(value = ScheduleScreen.class, remap = false)
public abstract class CreateScheduleDestinationsMixin{
    @Shadow private DestinationSuggestions destinationSuggestions;
    @Unique private final List<IntAttached<String>> gadgetsngizmos$destinations = new ArrayList<>();
    @Unique private UUID gadgetsngizmos$requestToken;

    @Inject(method = "init", at = @At("TAIL"))
    private void gadgetsngizmos$requestDestinations(CallbackInfo callback){
        ScheduleScreen screen = (ScheduleScreen)(Object)this;
        if(!(screen.getMenu().contentHolder.getItem() instanceof ScheduleDestinationProvider)
                || gadgetsngizmos$requestToken != null) return;
        gadgetsngizmos$requestToken = UUID.randomUUID();
        ScheduleDestinationPackets.clientHandler(response -> {
            if(screen.getMenu().containerId != response.containerId()
                    || !response.token().equals(gadgetsngizmos$requestToken)) return;
            gadgetsngizmos$destinations.clear();
            for(var destination : response.destinations()) gadgetsngizmos$destinations.add(
                    IntAttached.with(destination.distance(), destination.name()));
            if(destinationSuggestions != null){
                ((CreateDestinationSuggestionsAccess)destinationSuggestions).gadgetsngizmos$previous(null);
                destinationSuggestions.updateCommandInfo();
            }
        });
        PacketDistributor.sendToServer(new ScheduleDestinationPackets.Request(
                screen.getMenu().containerId, gadgetsngizmos$requestToken));
    }

    @Inject(method = "getViableStations", at = @At("HEAD"), cancellable = true)
    private void gadgetsngizmos$customDestinations(IScheduleInput field,
            CallbackInfoReturnable<List<IntAttached<String>>> callback){
        ScheduleScreen screen = (ScheduleScreen)(Object)this;
        if(screen.getMenu().contentHolder.getItem() instanceof ScheduleDestinationProvider)
            callback.setReturnValue(gadgetsngizmos$destinations);
    }

    @Inject(method = "removed", at = @At("TAIL"))
    private void gadgetsngizmos$releaseDestinations(CallbackInfo callback){
        if(gadgetsngizmos$requestToken == null) return;
        gadgetsngizmos$requestToken = null;
        ScheduleDestinationPackets.clientHandler(response -> {});
    }
}
