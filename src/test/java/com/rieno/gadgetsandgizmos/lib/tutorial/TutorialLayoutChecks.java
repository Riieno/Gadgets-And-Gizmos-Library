package com.rieno.gadgetsandgizmos.lib.tutorial;

import com.rieno.gadgetsandgizmos.lib.client.tutorial.TutorialOverlay;
import com.rieno.gadgetsandgizmos.lib.client.tutorial.TutorialRegion;
import com.rieno.gadgetsandgizmos.lib.client.tutorial.TutorialRenderTargets;
import com.rieno.gadgetsandgizmos.lib.client.tutorial.TutorialTargets;
import com.rieno.gadgetsandgizmos.lib.mixin.TutorialGraphicsMixin;
import com.rieno.gadgetsandgizmos.lib.mixin.TutorialWidgetMixin;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.events.AbstractContainerEventHandler;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;
import org.objectweb.asm.AnnotationVisitor;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.HashSet;

public final class TutorialLayoutChecks{
    private static int checks;
    private TutorialLayoutChecks(){}

    public static void main(String[] args){ run(); }

    public static void run(){
        TutorialRuntimeChecks.run();
        com.rieno.gadgetsandgizmos.lib.client.tutorial.TutorialScreenContextChecks.run();
        var handle = new TutorialRegion(10, 20, 300, 160);
        check(TutorialOverlay.resizeHandle(handle, 307, 177), "Players can grab the bottom-right resize handle");
        check(!TutorialOverlay.resizeHandle(handle, 300, 150) && !TutorialOverlay.resizeHandle(handle, 311, 180), "Resize handles exclude buttons and points outside the bubble");
        int[][] viewports = {{320, 240}, {480, 270}, {640, 360}, {854, 480}, {960, 540}, {1280, 720}, {1920, 1080}};
        var centre = new TutorialRegion(430, 230, 100, 80).relative(960, 540);
        var left = new TutorialRegion(12, 20, 100, 40).relative(960, 540);
        var right = new TutorialRegion(848, 480, 100, 40).relative(960, 540);
        var bubble = new GuidedTutorial.Bubble("auto", null, null, null).withGuiSize(300, 160);
        for(var viewport : viewports){
            int width = viewport[0], height = viewport[1];
            check(TutorialRegion.of(centre, width, height).equals(new TutorialRegion((width - 100)/2, (height - 80)/2, 100, 80)), "Centred regions keep GUI size");
            check(TutorialRegion.of(left, width, height).equals(new TutorialRegion(12, 20, 100, 40)), "Top-left offsets stay fixed");
            check(TutorialRegion.of(right, width, height).equals(new TutorialRegion(width - 112, height - 60, 100, 40)), "Bottom-right offsets stay fixed");
            check(TutorialOverlay.bubbleWidth(bubble, width) == 300, "Authored bubble widths survive GUI scale and resolution changes");
            check(TutorialOverlay.bubbleHeight(bubble, 30, height) == 160, "Authored heights remain fixed even when text needs scrolling");
        }
        check(TutorialOverlay.bubbleWidth(bubble.withGuiSize(600, 200), 320) == 316, "Oversized bubbles fit the available viewport");
        check(bubble.withSide("left").withPosition(0.2, 0.3).widthInGui() == 300 && bubble.withPosition(0.2, 0.3).heightInGui() == 160, "Moving and changing sides preserve authored size");
        check(bubble.withGuiSize(300, null).heightInGui() == null, "Fit to text clears authored height");
        var legacy = new GuidedTutorial.Bubble("fixed", 0.5, 0.5, 0.3, 0.25);
        check(legacy.widthInGui() == 288 && legacy.heightInGui() == 135, "Legacy dimensions have a stable logical reference");
        var edge = new TutorialRegion(3839, 2159, 1, 1);
        check(TutorialRegion.of(edge.relative(3840, 2160), 3840, 2160).equals(edge), "Small regions round-trip without expansion");

        var targets = new LinkedHashMap<String, TutorialRegion>();
        targets.put("panel", new TutorialRegion(100, 100, 200, 100));
        var captured = TutorialTargets.capture(targets, new TutorialRegion(120, 110, 40, 20), true, 960, 540);
        targets.put("panel", new TutorialRegion(300, 200, 400, 200));
        check(TutorialTargets.resolve(targets, captured, 1280, 720).equals(new TutorialRegion(340, 220, 80, 40)), "Regions follow moving and scaled anchors");
        check(TutorialTargets.resolve(Map.of(), captured, 960, 540) == null, "Missing anchors never show stale highlights");
        var sidebar = new LinkedHashMap<String, TutorialRegion>();
        sidebar.put("sidebar", new TutorialRegion(0, 34, 196, 506));
        var row = TutorialTargets.capture(sidebar, new TutorialRegion(12, 80, 100, 20), true, 960, 540);
        sidebar.put("sidebar", new TutorialRegion(0, 34, 196, 686));
        check(TutorialTargets.resolve(sidebar, row, 1280, 720).equals(new TutorialRegion(12, 80, 100, 20)), "Docked panel regions preserve fixed-size control offsets");
        var fixed = TutorialTargets.capture(Map.of(), new TutorialRegion(430, 230, 100, 80), true, 960, 540);
        check(fixed.region().reference() != null, "Unanchored captures store their authoring reference");
        var step = new GuidedTutorial.Step("layout", "Layout", "", null, null, List.of(fixed), bubble, null, null, null, null, null);
        var data = new GuidedTutorial(2, "Layout", ResourceLocation.parse("example:layout"), null, null, null, null, null, null, List.of(step));
        check(GuidedTutorial.fromJson(data.toJson()).steps().getFirst().equals(step), "Pixel sizes and region references survive export and reload");

        check(TutorialRenderTargets.transformed(new Matrix4f().translate(100, 50, 0).scale(2, 3, 1), 10, 5, 20, 10)
                .equals(new TutorialRegion(120, 65, 40, 30)), "Rendered targets use the complete GUI transform");
        check(TutorialRenderTargets.transformed(new Matrix4f().rotateZ((float)Math.PI/2), 0, 0, 20, 10)
                .equals(new TutorialRegion(-10, 0, 10, 20)), "Rotated targets include all four corners");
        check(TutorialRenderTargets.intersect(new TutorialRegion(10, 10, 40, 40), new TutorialRegion(20, 20, 20, 10))
                .equals(new TutorialRegion(20, 20, 20, 10)), "Clipping excludes hidden parts of controls");
        check(TutorialRenderTargets.intersect(new TutorialRegion(0, 0, 10, 10), new TutorialRegion(20, 20, 10, 10)).empty(), "Fully clipped controls have no pickable area");
        var recording = TutorialRenderTargets.capture(null, 100, 100, () -> {
            TutorialRenderTargets.named("outer", new TutorialRegion(0, 0, 100, 100));
            var nested = TutorialRenderTargets.capture(null, 20, 20, () -> TutorialRenderTargets.named("nested", new TutorialRegion(0, 0, 30, 30)));
            check(nested.regions().get("nested").equals(new TutorialRegion(0, 0, 20, 20)), "Nested captures use their own viewport");
            TutorialRenderTargets.scissor(null, new ScreenRectangle(10, 10, 20, 20));
            TutorialRenderTargets.named("clipped", new TutorialRegion(0, 0, 100, 100));
            TutorialRenderTargets.named("hidden", new TutorialRegion(50, 50, 10, 10));
        });
        check(recording.regions().get("clipped").equals(new TutorialRegion(10, 10, 20, 20)) && recording.regions().get("hidden").empty(), "Named targets respect scissor clipping");
        check(recording.regions().containsKey("outer") && !recording.regions().containsKey("nested") && !TutorialRenderTargets.active(), "Capture scopes restore their parent and never leak into overlay rendering");
        try{ TutorialRenderTargets.capture(null, 100, 100, () -> { throw new IllegalStateException("test"); }); }
        catch(IllegalStateException expected){}
        check(!TutorialRenderTargets.active(), "Failed draws release the capture scope");
        verifyInjectors(GuiGraphics.class, TutorialGraphicsMixin.class);
        verifyInjectors(AbstractWidget.class, TutorialWidgetMixin.class);
        verifyInjectors(net.minecraft.client.gui.screens.Screen.class, com.rieno.gadgetsandgizmos.lib.mixin.TutorialKeyModifiersMixin.class);

        var root = new Group();
        var group = root;
        for(int idx = 0; idx < 32; idx++){ var next = new Group(); group.children.add(next); group = next; }
        var button = new Widget("Deep");
        group.children.add(button); group.children.add(root);
        check(TutorialTargets.widgets(root).get("widget/deep") == button, "Nested widgets have no depth limit and cycles terminate");
        var first = new Widget("Same"); first.visible = false;
        var second = new Widget("Same");
        root.children.add(first); root.children.add(second);
        check(TutorialTargets.widgets(root).get("widget/same_2") == second, "Hidden siblings do not renumber visible targets");
        first.visible = true;
        check(TutorialTargets.widgets(root).get("widget/same_2") == second, "Showing a sibling preserves target identity");
        var rendered = new TutorialRegion(200, 100, 80, 40);
        check(TutorialTargets.widgetRegions(root, Map.of(button, rendered)).get("widget/deep").equals(rendered), "Rendered widget transforms override raw layout coordinates");
        check(TutorialTargets.widgetRegions(root, Map.of()).isEmpty(), "Widgets not rendered are not selectable through their stale raw bounds");
        var detached = new Widget("Detached");
        check(TutorialTargets.widgetRegions(root, Map.of(detached, rendered)).get("widget/detached").equals(rendered), "Rendered controls outside the event tree are targetable");
        var collision = new Widget("Same 2"); root.children.add(collision);
        check(TutorialTargets.widgets(root).values().containsAll(List.of(first, second, collision)), "Repeated labels cannot overwrite another widget id");
        var picks = new LinkedHashMap<String, TutorialRegion>();
        picks.put("draw/fill/test", new TutorialRegion(10, 10, 38, 18));
        picks.put("canvas", new TutorialRegion(0, 0, 960, 540));
        picks.put("save", new TutorialRegion(9, 9, 40, 20));
        check(TutorialTargets.at(picks, 20, 15).getKey().equals("save"), "A control wins over its painted interior");
        picks.remove("save");
        check(TutorialTargets.at(picks, 20, 15).getKey().equals("draw/fill/test"), "Custom painted controls remain pickable inside large panels");
        System.out.println("Tutorial layout checks passed: " + checks);
    }
    private static void check(boolean condition, String message){ checks++; if(!condition) throw new AssertionError(message); }
    private static void verifyInjectors(Class<?> target, Class<?> mixin){
        var methods = new HashSet<String>();
        try(var input = target.getResourceAsStream(target.getSimpleName() + ".class")){
            new ClassReader(input).accept(new ClassVisitor(Opcodes.ASM9){
                @Override public MethodVisitor visitMethod(int access, String name, String descriptor, String signature, String[] exceptions){
                    methods.add(name + descriptor); return null;
                }
            }, ClassReader.SKIP_CODE);
        }catch(java.io.IOException err){ throw new AssertionError(err); }
        try(var input = mixin.getResourceAsStream(mixin.getSimpleName() + ".class")){
            new ClassReader(input).accept(new ClassVisitor(Opcodes.ASM9){
                @Override public MethodVisitor visitMethod(int access, String name, String descriptor, String signature, String[] exceptions){
                    return new MethodVisitor(Opcodes.ASM9){
                        @Override public AnnotationVisitor visitAnnotation(String descriptor, boolean visible){
                            if(!descriptor.equals("Lorg/spongepowered/asm/mixin/injection/Inject;")) return null;
                            return new AnnotationVisitor(Opcodes.ASM9){
                                @Override public AnnotationVisitor visitArray(String name){
                                    if(!name.equals("method")) return null;
                                    return new AnnotationVisitor(Opcodes.ASM9){
                                        @Override public void visit(String name, Object value){
                                            String selector = value.toString();
                                            check(methods.contains(selector) || methods.stream().anyMatch(method -> method.startsWith(selector + "(")), "Mixin target exists: " + selector);
                                        }
                                    };
                                }
                            };
                        }
                    };
                }
            }, ClassReader.SKIP_CODE);
        }catch(java.io.IOException err){ throw new AssertionError(err); }
    }
    private static final class Group extends AbstractContainerEventHandler{
        final List<GuiEventListener> children = new ArrayList<>();
        @Override public List<? extends GuiEventListener> children(){ return children; }
    }
    private static final class Widget extends AbstractWidget{
        Widget(String label){ super(10, 10, 40, 20, Component.literal(label)); }
        @Override protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float delta){}
        @Override protected void updateWidgetNarration(NarrationElementOutput output){}
    }
}
