package com.rieno.gadgetsandgizmos.lib.client.tutorial;

import com.google.gson.JsonObject;
import com.rieno.gadgetsandgizmos.lib.mixin.TutorialScrollWidgetAccess;
import com.rieno.gadgetsandgizmos.lib.mixin.TutorialSliderAccess;
import net.minecraft.client.gui.components.AbstractScrollWidget;
import net.minecraft.client.gui.components.AbstractSelectionList;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Checkbox;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.screens.Screen;

// Capture and restore the widget state of any screen: list and scroll positions, text, checkboxes, cycle buttons and sliders.
// Custom-drawn controls belong to the screen's TutorialHost state; this covers everything built from vanilla widgets.
public final class TutorialScreenState{
    private TutorialScreenState(){}

    public static JsonObject capture(Screen screen){
        var res = new JsonObject();
        TutorialTargets.widgets(screen).forEach((id, widget) -> {
            var entry = new JsonObject();
            if(widget instanceof EditBox field) entry.addProperty("text", field.getValue());
            if(widget instanceof MultiLineEditBox field) entry.addProperty("text", field.getValue());
            if(widget instanceof AbstractScrollWidget scroll) entry.addProperty("scroll", ((TutorialScrollWidgetAccess)scroll).gadgetsngizmos$scrollAmount());
            if(widget instanceof AbstractSelectionList<?> list) entry.addProperty("scroll", list.getScrollAmount());
            if(widget instanceof Checkbox box) entry.addProperty("selected", box.selected());
            if(widget instanceof CycleButton<?> cycle) entry.addProperty("label", cycle.getMessage().getString());
            if(widget instanceof AbstractSliderButton slider) entry.addProperty("value", ((TutorialSliderAccess)slider).gadgetsngizmos$value());
            if(!entry.isEmpty()) res.add(id, entry);
        });
        return res;
    }

    // Restore captured widgets by id; returns how many could not be found or set
    public static int restore(Screen screen, JsonObject state){
        int failed = 0;
        var widgets = TutorialTargets.widgets(screen);
        for(var entry : state.entrySet()){
            var widget = widgets.get(entry.getKey());
            if(widget == null || !entry.getValue().isJsonObject()){ failed++; continue; }
            var data = entry.getValue().getAsJsonObject();
            try{
                if(data.has("text") && widget instanceof EditBox field) field.setValue(data.get("text").getAsString());
                if(data.has("text") && widget instanceof MultiLineEditBox field) field.setValue(data.get("text").getAsString());
                if(data.has("scroll") && widget instanceof AbstractScrollWidget scroll) ((TutorialScrollWidgetAccess)scroll).gadgetsngizmos$setScrollAmount(data.get("scroll").getAsDouble());
                if(data.has("scroll") && widget instanceof AbstractSelectionList<?> list) list.setClampedScrollAmount(data.get("scroll").getAsDouble());
                if(data.has("selected") && widget instanceof Checkbox box && box.selected() != data.get("selected").getAsBoolean()) box.onPress();
                if(data.has("label") && widget instanceof CycleButton<?> cycle){
                    String label = data.get("label").getAsString();
                    for(int idx = 0; idx < 64 && !cycle.getMessage().getString().equals(label); idx++) cycle.onPress();
                }
                if(data.has("value") && widget instanceof AbstractSliderButton slider) ((TutorialSliderAccess)slider).gadgetsngizmos$setValue(data.get("value").getAsDouble());
            }catch(RuntimeException err){ failed++; }
        }
        return failed;
    }
}
