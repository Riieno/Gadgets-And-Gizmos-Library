package com.rieno.gadgetsandgizmos.lib.client.tutorial;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import org.joml.Matrix4fc;
import org.joml.Vector3f;
import java.util.LinkedHashMap;
import java.util.Map;

// Capture what the sandbox actually draws, including controls outside the event listener tree.
public final class TutorialRenderTargets{
    public static final String PREFIX = "draw/";
    public static final String STABLE_PREFIX = "draw/stable/";
    public static boolean preferred(String id){ return !id.startsWith(PREFIX) || id.startsWith(STABLE_PREFIX); }
    public record Recording(Map<String, TutorialRegion> regions, Map<AbstractWidget, TutorialRegion> widgets){
        public static final Recording EMPTY = new Recording(Map.of(), Map.of());
    }
    private static final ThreadLocal<Frame> CURRENT = new ThreadLocal<>();
    private static final StackWalker WALKER = StackWalker.getInstance();
    private static final class Frame{
        final GuiGraphics graphics;
        final TutorialRegion viewport;
        final Map<String, TutorialRegion> regions = new LinkedHashMap<>();
        final Map<AbstractWidget, TutorialRegion> widgets = new LinkedHashMap<>();
        final Map<String, Integer> counts = new LinkedHashMap<>();
        TutorialRegion scissor;
        Frame(GuiGraphics graphics, int width, int height){
            this.graphics = graphics;
            viewport = new TutorialRegion(0, 0, width, height);
        }
    }
    private TutorialRenderTargets(){}

    // The scope ends before the tutorial layer draws, so authoring controls never become sandbox targets.
    public static Recording capture(GuiGraphics graphics, int width, int height, Runnable draw){
        var prev = CURRENT.get();
        var frame = new Frame(graphics, width, height);
        CURRENT.set(frame);
        try{ draw.run(); }
        finally{ if(prev == null) CURRENT.remove(); else CURRENT.set(prev); }
        return new Recording(new LinkedHashMap<>(frame.regions), new LinkedHashMap<>(frame.widgets));
    }
    public static boolean active(){ return CURRENT.get() != null; }

    // Stable named controls take precedence over the automatic painted fallback.
    public static void named(String id, TutorialRegion region){
        var frame = CURRENT.get();
        if(frame == null || id == null || id.isBlank()) return;
        var clipped = visible(frame, region);
        frame.regions.put(id, clipped);
    }
    public static void named(GuiGraphics graphics, String id, double x, double y, double width, double height){
        var frame = CURRENT.get();
        if(frame == null || frame.graphics != graphics || width <= 0 || height <= 0) return;
        named(id, transformed(graphics.pose().last().pose(), x, y, width, height));
    }
    public static void widget(GuiGraphics graphics, AbstractWidget widget){
        var frame = CURRENT.get();
        if(frame == null || frame.graphics != graphics || !widget.visible) return;
        var region = visible(frame, transformed(graphics.pose().last().pose(), widget.getX(), widget.getY(), widget.getWidth(), widget.getHeight()));
        frame.widgets.put(widget, region);
    }
    public static void scissor(GuiGraphics graphics, ScreenRectangle rect){
        var frame = CURRENT.get();
        if(frame == null || frame.graphics != graphics) return;
        frame.scissor = rect == null ? null : new TutorialRegion(rect.left(), rect.top(), rect.width(), rect.height());
    }
    public static void painted(GuiGraphics graphics, String kind, double x, double y, double width, double height){
        var frame = CURRENT.get();
        if(frame == null || frame.graphics != graphics || width <= 0 || height <= 0) return;
        // Identify the drawing call, never its coordinates, so moving or scaling it preserves the target id.
        String site = WALKER.walk(stack -> stack.filter(entry -> !entry.getClassName().equals(TutorialRenderTargets.class.getName())
                && !entry.getClassName().equals(GuiGraphics.class.getName()))
                .limit(8).map(entry -> entry.getClassName() + "." + entry.getMethodName() + ":" + entry.getLineNumber())
                .reduce((first, next) -> first + "/" + next).orElse(kind));
        String base = PREFIX + kind + "/" + Integer.toUnsignedString(site.hashCode(), 36);
        int idx = frame.counts.merge(base, 1, Integer::sum);
        String stableSite = WALKER.walk(stack -> stack.filter(entry -> {
            String owner = entry.getClassName();
            return !owner.startsWith("net.minecraft.") && !owner.startsWith("com.rieno.gadgetsandgizmos.lib.client.tutorial.")
                    && !owner.startsWith("com.rieno.guidedtutorials.client.") && !owner.equals("com.rieno.gadgetsandgizmos.lib.tutorial.TutorialIsolation")
                    && !owner.equals("com.rieno.guidedtutorials.tutorial.TutorialIsolation")
                    && !owner.startsWith("java.") && !owner.startsWith("jdk.") && !owner.startsWith("org.spongepowered.");
        }).limit(4).map(entry -> entry.getClassName() + "." + entry.getMethodName() + ":" + entry.getLineNumber())
                .reduce((first, next) -> first + "/" + next).orElse(kind));
        String stable = STABLE_PREFIX + kind + "/" + Integer.toUnsignedString(stableSite.hashCode(), 36);
        int stableIdx = frame.counts.merge(stable, 1, Integer::sum);
        var region = visible(frame, transformed(graphics.pose().last().pose(), x, y, width, height));
        if(region.width() < 3 || region.height() < 3) return;
        frame.regions.put(stable + (stableIdx == 1 ? "" : "/" + stableIdx), region);
        frame.regions.put(base + (idx == 1 ? "" : "/" + idx), region);
    }
    // Transform all four corners, including mirrored and rotated controls.
    public static TutorialRegion transformed(Matrix4fc pose, double x, double y, double width, double height){
        float left = Float.POSITIVE_INFINITY, top = Float.POSITIVE_INFINITY, right = Float.NEGATIVE_INFINITY, bottom = Float.NEGATIVE_INFINITY;
        var point = new Vector3f();
        for(int corner = 0; corner < 4; corner++){
            pose.transformPosition((float)(x + ((corner & 1) == 0 ? 0 : width)), (float)(y + ((corner & 2) == 0 ? 0 : height)), 0, point);
            left = Math.min(left, point.x); top = Math.min(top, point.y);
            right = Math.max(right, point.x); bottom = Math.max(bottom, point.y);
        }
        return new TutorialRegion(Math.round(left), Math.round(top), Math.max(0, Math.round(right) - Math.round(left)), Math.max(0, Math.round(bottom) - Math.round(top)));
    }
    private static TutorialRegion visible(Frame frame, TutorialRegion region){
        var clipped = intersect(region, frame.viewport);
        return frame.scissor == null ? clipped : intersect(clipped, frame.scissor);
    }
    public static TutorialRegion intersect(TutorialRegion first, TutorialRegion second){
        int left = Math.max(first.x(), second.x()), top = Math.max(first.y(), second.y());
        return new TutorialRegion(left, top, Math.min(first.right(), second.right()) - left, Math.min(first.bottom(), second.bottom()) - top);
    }
}
