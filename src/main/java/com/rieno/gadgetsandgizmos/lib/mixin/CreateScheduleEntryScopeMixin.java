package com.rieno.gadgetsandgizmos.lib.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.rieno.gadgetsandgizmos.lib.create.schedule.ScheduleEntryScopes;
import com.simibubi.create.content.trains.schedule.Schedule;
import com.simibubi.create.content.trains.schedule.ScheduleScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

import java.util.ArrayList;
import java.util.List;

// Offer each schedule only the instruction and condition types scoped to its item
@Mixin(value = ScheduleScreen.class, remap = false)
public abstract class CreateScheduleEntryScopeMixin{
    // Filter the type list in the editor and in its selection callbacks so option indices stay aligned
    @SuppressWarnings({"rawtypes", "unchecked"})
    @ModifyExpressionValue(method = {"startEditing", "lambda$startEditing$4", "lambda$startEditing$5"},
            at = @At(value = "FIELD", target = "Lcom/simibubi/create/content/trains/schedule/Schedule;INSTRUCTION_TYPES:Ljava/util/List;"),
            require = 0, remap = false)
    private List gadgetsngizmos$scopedInstructions(List types){
        return ScheduleEntryScopes.filter(types, gadgetsngizmos$schedule());
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    @ModifyExpressionValue(method = {"startEditing", "lambda$startEditing$4", "lambda$startEditing$5"},
            at = @At(value = "FIELD", target = "Lcom/simibubi/create/content/trains/schedule/Schedule;CONDITION_TYPES:Ljava/util/List;"),
            require = 0, remap = false)
    private List gadgetsngizmos$scopedConditions(List types){
        return ScheduleEntryScopes.filter(types, gadgetsngizmos$schedule());
    }

    // Label filtered options from the full registry so Create keeps its instruction and condition lang keys
    @SuppressWarnings({"rawtypes", "unchecked"})
    @WrapOperation(method = "startEditing", at = @At(value = "INVOKE",
            target = "Lcom/simibubi/create/content/trains/schedule/Schedule;getTypeOptions(Ljava/util/List;)Ljava/util/List;"),
            require = 0, remap = false)
    private List gadgetsngizmos$scopedOptions(List types, Operation<List> original){
        if(types == Schedule.INSTRUCTION_TYPES || types == Schedule.CONDITION_TYPES) return original.call(types);
        List full = Schedule.INSTRUCTION_TYPES.containsAll(types) ? Schedule.INSTRUCTION_TYPES : Schedule.CONDITION_TYPES;
        List<? extends Component> labels = original.call(full);
        List<Component> res = new ArrayList<>(types.size());
        for(int idx = 0; idx < full.size() && idx < labels.size(); idx++)
            if(types.contains(full.get(idx))) res.add(labels.get(idx));
        return res;
    }

    @Unique
    private ItemStack gadgetsngizmos$schedule(){
        return ((ScheduleScreen)(Object)this).getMenu().contentHolder;
    }
}
