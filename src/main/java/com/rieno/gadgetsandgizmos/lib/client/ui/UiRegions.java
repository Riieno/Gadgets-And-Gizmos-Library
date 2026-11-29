package com.rieno.gadgetsandgizmos.lib.client.ui;

import com.rieno.gadgetsandgizmos.lib.client.tutorial.TutorialRegion;
import net.minecraft.client.gui.GuiGraphics;
import org.joml.Vector3f;
import java.util.ArrayDeque;
import java.util.LinkedHashMap;
import java.util.Map;

// Lets modals and widgets name their parts while they draw, so tools such as guided tutorials can highlight and target
// them without copying their layout. Marks outside a recording cost nothing.
public final class UiRegions{
    private record Frame(String prefix, Map<String, TutorialRegion> regions, Map<String, String> texts){}
    // What a draw marked: named regions, and the current text of the text fields among them
    public record Recording(Map<String, TutorialRegion> regions, Map<String, String> texts){
        public static final Recording EMPTY = new Recording(Map.of(), Map.of());
    }
    private static final ArrayDeque<Frame> FRAMES = new ArrayDeque<>();
    private UiRegions(){}

    // Draw something and collect what it marks, keyed <prefix> for the whole element and <prefix>/<name> for its parts
    public static Map<String, TutorialRegion> record(String prefix, Runnable draw){ return capture(prefix, draw).regions(); }
    // As record, also keeping the text of every field marked with markText
    public static Recording capture(String prefix, Runnable draw){
        var frame = new Frame(prefix, new LinkedHashMap<>(), new LinkedHashMap<>());
        FRAMES.push(frame);
        try{ draw.run(); }
        finally{ FRAMES.pop(); }
        return new Recording(frame.regions(), frame.texts());
    }
    public static boolean recording(){ return !FRAMES.isEmpty(); }

    // Name a part drawn at local coordinates under the current pose; a blank name names the whole element
    public static void mark(GuiGraphics graphics, String name, double x, double y, double width, double height){
        if(FRAMES.isEmpty() || width <= 0 || height <= 0) return;
        var pose = graphics.pose().last().pose();
        var first = pose.transformPosition((float)x, (float)y, 0, new Vector3f());
        var second = pose.transformPosition((float)(x + width), (float)(y + height), 0, new Vector3f());
        var frame = FRAMES.peek();
        String key = name == null || name.isEmpty() ? frame.prefix() : frame.prefix() + "/" + name;
        int left = Math.round(Math.min(first.x, second.x)), top = Math.round(Math.min(first.y, second.y));
        frame.regions().putIfAbsent(key, new TutorialRegion(left, top, Math.max(1, Math.round(Math.abs(second.x - first.x))),
                Math.max(1, Math.round(Math.abs(second.y - first.y)))));
    }
    // Name a text field and record its current text, so tutorials can require what the player types into it
    public static void markText(GuiGraphics graphics, String name, double x, double y, double width, double height, String text){
        if(FRAMES.isEmpty()) return;
        mark(graphics, name, x, y, width, height);
        var frame = FRAMES.peek();
        frame.texts().put(name == null || name.isEmpty() ? frame.prefix() : frame.prefix() + "/" + name, text == null ? "" : text);
    }

    // A stable name for a label, such as an entry in a list
    public static String slug(String text){ return com.rieno.gadgetsandgizmos.lib.client.tutorial.TutorialTargets.slug(text); }
}
