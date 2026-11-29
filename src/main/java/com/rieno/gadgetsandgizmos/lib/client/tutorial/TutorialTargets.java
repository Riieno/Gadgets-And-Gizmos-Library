package com.rieno.gadgetsandgizmos.lib.client.tutorial;

import com.rieno.gadgetsandgizmos.lib.tutorial.GuidedTutorial;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.components.events.ContainerEventHandler;
import net.minecraft.client.gui.components.events.GuiEventListener;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

// Discover stable widget targets on any screen and resolve highlight data to pixels.
public final class TutorialTargets{
    public static final String WIDGET_PREFIX = "widget/";
    private TutorialTargets(){}

    // Visible widgets are named by their message, with numeric suffixes for repeated labels
    public static Map<String, AbstractWidget> widgets(ContainerEventHandler root){
        var res = new LinkedHashMap<String, AbstractWidget>();
        collect(root, res, 0);
        return res;
    }
    public static Map<String, TutorialRegion> widgetRegions(ContainerEventHandler root){
        var res = new LinkedHashMap<String, TutorialRegion>();
        widgets(root).forEach((id, widget) -> res.put(id, new TutorialRegion(widget.getX(), widget.getY(), widget.getWidth(), widget.getHeight())));
        return res;
    }
    // Current text of a discovered text widget, or null when the target is not a text field
    public static String text(ContainerEventHandler root, String id){
        var widget = widgets(root).get(id);
        if(widget instanceof EditBox field) return field.getValue();
        if(widget instanceof MultiLineEditBox field) return field.getValue();
        return null;
    }
    public static TutorialRegion resolve(Map<String, TutorialRegion> targets, GuidedTutorial.Highlight highlight, int width, int height){
        var found = highlight.target().isBlank() ? null : targets.get(highlight.target());
        if(found != null && !found.empty()) return found;
        if(highlight.region() == null) return null;
        if(highlight.anchor() == null) return TutorialRegion.of(highlight.region(), width, height);
        // Anchored regions only show while their anchor target is visible
        var anchor = targets.get(highlight.anchor());
        if(anchor == null || anchor.empty()) return null;
        var rel = TutorialRegion.of(highlight.region(), anchor.width(), anchor.height());
        return new TutorialRegion(anchor.x() + rel.x(), anchor.y() + rel.y(), rel.width(), rel.height());
    }
    // Smallest target that fully contains a region, used to anchor drawn regions
    public static Map.Entry<String, TutorialRegion> container(Map<String, TutorialRegion> targets, TutorialRegion region){
        Map.Entry<String, TutorialRegion> best = null;
        for(var entry : targets.entrySet()){
            var val = entry.getValue();
            if(val.empty() || region.x() < val.x() || region.y() < val.y() || region.right() > val.right() || region.bottom() > val.bottom()) continue;
            if(best == null || (long)val.width()*val.height() < (long)best.getValue().width()*best.getValue().height()) best = entry;
        }
        return best;
    }
    // Pick the smallest target under the pointer, preferring named host targets on ties
    public static Map.Entry<String, TutorialRegion> at(Map<String, TutorialRegion> targets, double x, double y){
        Map.Entry<String, TutorialRegion> best = null;
        for(var entry : targets.entrySet()){
            var region = entry.getValue();
            if(region.empty() || !region.contains(x, y)) continue;
            if(best == null || (long)region.width()*region.height() < (long)best.getValue().width()*best.getValue().height()) best = entry;
        }
        return best;
    }
    public static String slug(String text){
        String res = text.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "_").replaceAll("^_+|_+$", "");
        return res.length() > 48 ? res.substring(0, 48) : res;
    }
    private static void collect(ContainerEventHandler parent, Map<String, AbstractWidget> res, int depth){
        if(depth > 8) return;
        for(GuiEventListener child : parent.children()){
            if(child instanceof AbstractWidget widget && widget.visible && widget.getWidth() > 0 && widget.getHeight() > 0){
                String base = slug(widget.getMessage().getString());
                if(base.isEmpty()) base = slug(widget.getClass().getSimpleName());
                if(base.isEmpty()) base = "widget";
                String id = WIDGET_PREFIX + base;
                for(int idx = 2; res.containsKey(id); idx++) id = WIDGET_PREFIX + base + "_" + idx;
                res.put(id, widget);
            }
            if(child instanceof ContainerEventHandler nested) collect(nested, res, depth + 1);
        }
    }
}
