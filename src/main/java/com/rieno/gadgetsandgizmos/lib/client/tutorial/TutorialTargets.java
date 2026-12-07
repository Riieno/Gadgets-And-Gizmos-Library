package com.rieno.gadgetsandgizmos.lib.client.tutorial;

import com.rieno.gadgetsandgizmos.lib.tutorial.GuidedTutorial;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.components.events.ContainerEventHandler;
import net.minecraft.client.gui.components.events.GuiEventListener;
import java.util.ArrayDeque;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

// Discover stable widget targets on any screen and resolve highlight data to pixels.
public final class TutorialTargets{
    public static final String WIDGET_PREFIX = "widget/";
    private static final java.util.regex.Pattern TRANSIENT_ID = java.util.regex.Pattern.compile("(?i)[0-9a-f]{8}[-_][0-9a-f]{4}[-_][0-9a-f]{4}[-_][0-9a-f]{4}[-_][0-9a-f]{12}|[0-9a-f]{32}");
    public static boolean transientId(String value){ return value != null && TRANSIENT_ID.matcher(value).find(); }
    private TutorialTargets(){}

    // Visible widgets are named by their message, with numeric suffixes for repeated labels
    public static Map<String, AbstractWidget> widgets(ContainerEventHandler root){
        var res = new LinkedHashMap<String, AbstractWidget>();
        collect(root, res);
        return res;
    }
    public static Map<String, TutorialRegion> widgetRegions(ContainerEventHandler root){
        return widgetRegions(root, null);
    }
    // A completed render contains only the visible portions, including widgets outside the listener tree.
    public static Map<String, TutorialRegion> widgetRegions(ContainerEventHandler root, Map<AbstractWidget, TutorialRegion> rendered){
        var res = new LinkedHashMap<String, TutorialRegion>();
        var discovered = widgets(root);
        var seen = Collections.newSetFromMap(new IdentityHashMap<AbstractWidget, Boolean>());
        var ids = new HashSet<>(discovered.keySet());
        discovered.forEach((id, widget) -> {
            seen.add(widget);
            var region = rendered == null ? new TutorialRegion(widget.getX(), widget.getY(), widget.getWidth(), widget.getHeight()) : rendered.get(widget);
            if(region != null && !region.empty()) res.put(id, region);
        });
        if(rendered != null) rendered.forEach((widget, region) -> {
            if(!seen.add(widget) || !widget.visible || region.empty()) return;
            res.put(widgetId(widget, ids), region);
        });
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
        if(best != null && best.getKey().startsWith(TutorialRenderTargets.PREFIX)){
            long limit = (long)best.getValue().width()*best.getValue().height()*4;
            Map.Entry<String, TutorialRegion> named = null;
            for(var entry : targets.entrySet()){
                var region = entry.getValue();
                long area = (long)region.width()*region.height();
                if(entry.getKey().startsWith(TutorialRenderTargets.PREFIX) || !region.contains(x, y) || area > limit) continue;
                if(named == null || area < (long)named.getValue().width()*named.getValue().height()) named = entry;
            }
            if(named != null) best = named;
        }
        return best;
    }
    // Store a drawn region against its live containing target, or against the viewport's nearest edge or centre.
    public static GuidedTutorial.Highlight capture(Map<String, TutorialRegion> targets, TutorialRegion region, boolean anchored, int width, int height){
        var parent = anchored ? container(targets, region) : null;
        if(parent == null) return new GuidedTutorial.Highlight("", region.relative(width, height));
        var box = parent.getValue();
        var local = new TutorialRegion(region.x() - box.x(), region.y() - box.y(), region.width(), region.height());
        boolean docked = box.x() <= 0 || box.y() <= 0 || box.right() >= width || box.bottom() >= height;
        var rect = docked ? local.relative(box.width(), box.height()) : local.fraction(box.width(), box.height());
        return new GuidedTutorial.Highlight("", rect, null, null, null, parent.getKey());
    }
    public static String slug(String text){
        String res = text.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "_").replaceAll("^_+|_+$", "");
        return res.length() > 48 ? res.substring(0, 48) : res;
    }
    private static void collect(ContainerEventHandler root, Map<String, AbstractWidget> res){
        var seen = Collections.newSetFromMap(new IdentityHashMap<GuiEventListener, Boolean>());
        var pending = new ArrayDeque<GuiEventListener>();
        var ids = new HashSet<String>();
        pending.add(root);
        while(!pending.isEmpty()){
            var child = pending.removeLast();
            if(!seen.add(child)) continue;
            if(child instanceof AbstractWidget widget){
                String id = widgetId(widget, ids);
                if(!widget.visible) continue;
                if(widget.getWidth() > 0 && widget.getHeight() > 0) res.put(id, widget);
            }
            if(child instanceof ContainerEventHandler nested){
                var children = nested.children();
                for(int idx = children.size() - 1; idx >= 0; idx--) pending.add(children.get(idx));
            }
        }
    }
    private static String widgetId(AbstractWidget widget, java.util.Set<String> ids){
        String base = slug(widget.getMessage().getString());
        if(base.isEmpty()) base = slug(widget.getClass().getSimpleName());
        if(base.isEmpty()) base = "widget";
        String id = WIDGET_PREFIX + base;
        for(int idx = 2; !ids.add(id); idx++) id = WIDGET_PREFIX + base + "_" + idx;
        return id;
    }
}
