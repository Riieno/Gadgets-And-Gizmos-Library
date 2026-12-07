package com.rieno.gadgetsandgizmos.lib.client.tutorial;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.rieno.gadgetsandgizmos.lib.tutorial.GuidedTutorial;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

// Capture the input route from a fresh sandbox to a custom panel, even when the panel is not a separate Screen.
public final class TutorialNavigation{
    public record Point(double x, double y, String argument){}
    private static final Gson GSON = new Gson();
    private static final int LIMIT = 512;
    private final List<GuidedTutorial.Setup> actions = new ArrayList<>();
    private boolean complete = true;

    public void clear(){ actions.clear(); complete = true; }
    public boolean complete(){ return complete; }
    public boolean empty(){ return actions.isEmpty(); }
    public void record(GuidedTutorial.Setup action){
        if(!complete) return;
        if(action.type().equals("type") && !actions.isEmpty() && actions.getLast().type().equals("type")){
            var previous = actions.getLast();
            if(previous.value().length() + action.value().length() > 8192){ complete = false; return; }
            actions.set(actions.size() - 1, new GuidedTutorial.Setup("type", "", previous.value() + action.value()));
            return;
        }
        if(actions.size() >= LIMIT){ complete = false; return; }
        actions.add(action);
    }
    public JsonArray snapshot(){
        if(!complete) return null;
        var result = new JsonArray();
        for(var action : actions){
            var item = new JsonObject();
            item.addProperty("type", action.type()); item.addProperty("target", action.target()); item.addProperty("value", action.value());
            result.add(item);
        }
        return result;
    }
    public static List<GuidedTutorial.Setup> read(JsonArray data){
        if(data.size() > LIMIT) throw new IllegalArgumentException("Navigation exceeds 512 actions");
        var result = new ArrayList<GuidedTutorial.Setup>();
        for(var value : data){
            var item = value.getAsJsonObject();
            String type = item.get("type").getAsString();
            if(!List.of("click", "scroll", "type", "key").contains(type)) throw new IllegalArgumentException("Unsupported navigation action: " + type);
            result.add(new GuidedTutorial.Setup(type, item.get("target").getAsString(), item.get("value").getAsString()));
        }
        return List.copyOf(result);
    }
    // Keep both a named control and its original local click offset, with a viewport fallback for recreated IDs.
    public static GuidedTutorial.Setup point(String type, Map<String, TutorialRegion> targets, double x, double y, String argument, int width, int height){
        var hit = TutorialTargets.at(targets, x, y);
        if(hit != null && TutorialTargets.transientId(hit.getKey())){
            var stable = new java.util.LinkedHashMap<String, TutorialRegion>();
            targets.forEach((id, region) -> { if(id.startsWith(TutorialRenderTargets.STABLE_PREFIX)) stable.put(id, region); });
            var replacement = TutorialTargets.at(stable, x, y);
            if(replacement != null) hit = replacement;
        }
        var data = new JsonObject();
        data.addProperty("argument", argument);
        var region = new TutorialRegion((int)Math.floor(x), (int)Math.floor(y), 1, 1).relative(width, height);
        data.add("point", GSON.toJsonTree(region));
        if(hit != null){
            data.addProperty("target_x", (x - hit.getValue().x())/hit.getValue().width());
            data.addProperty("target_y", (y - hit.getValue().y())/hit.getValue().height());
        }
        return new GuidedTutorial.Setup(type, hit == null ? "screen/viewport" : hit.getKey(), data.toString());
    }
    public static Point resolve(GuidedTutorial.Setup action, Map<String, TutorialRegion> targets, int width, int height){
        var target = targets.get(action.target());
        if(!action.value().stripLeading().startsWith("{")){
            if(target == null || target.empty()) return null;
            return new Point(target.x() + target.width()/2.0, target.y() + target.height()/2.0, action.value());
        }
        try{
            var data = JsonParser.parseString(action.value()).getAsJsonObject();
            String argument = data.get("argument").getAsString();
            if(target != null && !target.empty()){
                double x = data.has("target_x") ? data.get("target_x").getAsDouble() : 0.5;
                double y = data.has("target_y") ? data.get("target_y").getAsDouble() : 0.5;
                if(!Double.isFinite(x) || !Double.isFinite(y) || x < 0 || y < 0 || x > 1 || y > 1) return null;
                return new Point(target.x() + target.width()*x, target.y() + target.height()*y, argument);
            }
            var region = TutorialRegion.of(GSON.fromJson(data.get("point"), GuidedTutorial.Rect.class), width, height);
            if(region.clip(width, height).empty()) return null;
            return new Point(region.x() + 0.5, region.y() + 0.5, argument);
        }catch(RuntimeException ignored){ return null; }
    }
}
