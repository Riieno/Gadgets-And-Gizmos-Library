package com.rieno.gadgetsandgizmos.lib.tutorial;

import net.minecraft.resources.ResourceLocation;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

// Exercise screen ownership independently of a game window, plus the render-layer and reset integration contracts.
public final class TutorialPopupChecks{
    private static int checks;
    public static void main(String[] args) throws Exception{
        ordering(); concurrentRegistration(); interruption(); canceledOpen(); cancellation(); failedFactory(); history(); rendering();
        System.out.println("Tutorial popup queue, depth and reset checks passed: " + checks);
    }
    private static void concurrentRegistration() throws Exception{
        var queue = new PopupSequence<Object>(1);
        var accepted = new AtomicInteger();
        var writers = new ArrayList<Thread>();
        for(int thread = 0; thread < 8; thread++){
            var writer = new Thread(() -> {
                for(int index = 0; index < 16; index++) if(queue.enqueue("mod:notice_" + index, 0, parent -> new Object())) accepted.incrementAndGet();
            });
            writers.add(writer); writer.start();
        }
        for(var writer : writers) writer.join();
        check(accepted.get() == 16 && queue.size() == 16, "Concurrent mod registrations retain exactly one request per id");
        var synchronizedRegister = new boolean[1];
        try(var input = TutorialPopupChecks.class.getClassLoader().getResourceAsStream("com/rieno/gadgetsandgizmos/lib/client/tutorial/VersionedPopups.class")){
            new ClassReader(input).accept(new ClassVisitor(Opcodes.ASM9){
                @Override public MethodVisitor visitMethod(int access, String name, String descriptor, String signature, String[] exceptions){
                    if(name.equals("register") && descriptor.contains(";I)")) synchronizedRegister[0] = (access & Opcodes.ACC_SYNCHRONIZED) != 0;
                    return null;
                }
            }, ClassReader.SKIP_CODE);
        }
        check(synchronizedRegister[0], "Parallel mod loading cannot install duplicate popup listeners");
    }
    private static void ordering(){
        var queue = new PopupSequence<Object>(3);
        Object menu = new Object(), a = new Object(), b = new Object(), urgent = new Object();
        check(queue.enqueue("z:notice", 0, parent -> b), "The first request is accepted");
        check(queue.enqueue("a:notice", 0, parent -> a), "Different mods can enqueue notices");
        check(!queue.enqueue("a:notice", 100, parent -> b), "Duplicate requests cannot replace their first owner");
        queue.enqueue("urgent:notice", 10, parent -> urgent);
        check(queue.next(menu, true, false) == null && queue.next(menu, true, false) == null, "Menu replacement screens get a settling interval");
        check(queue.next(menu, true, false) == urgent, "Explicit priority determines the first notice");
        for(int tick = 0; tick < 20; tick++) check(queue.next(urgent, true, false) == null, "An active popup is never stacked or preempted");
        check(!queue.complete(new Object()) && queue.size() == 3, "An unrelated screen cannot acknowledge a notice");
        check(queue.complete(urgent), "The visible notice can finish");
        check(settle(queue, menu) == a, "Resource ids give equal-priority notices deterministic order");
        queue.complete(a);
        check(settle(queue, menu) == b, "The remaining notice appears after acknowledgement");
        queue.complete(b);
        check(queue.size() == 0 && settle(queue, menu) == null, "Finished requests do not replay without another enqueue");
        var late = new PopupSequence<Object>(1);
        late.enqueue("a:notice", 0, parent -> a); late.next(menu, true, false);
        late.enqueue("b:urgent", 100, parent -> urgent);
        check(late.next(a, true, false) == null, "Late high-priority registrations wait for the visible notice");
        late.complete(a);
        check(late.next(menu, true, false) == urgent, "Late registrations retain their priority for the next opening");
    }
    private static void interruption(){
        var queue = new PopupSequence<Object>(3);
        Object menu = new Object(), foreign = new Object();
        var creates = new AtomicInteger();
        queue.enqueue("a:notice", 0, parent -> { creates.incrementAndGet(); return new Object(); });
        queue.enqueue("b:notice", 0, parent -> new Object());
        Object first = settle(queue, menu);
        check(queue.active(first), "The first popup owns the foreground");
        check(queue.next(foreign, false, false) == null && queue.size() == 2, "A custom screen interrupts without consuming the notice");
        for(int tick = 0; tick < 20; tick++) check(queue.next(foreign, false, false) == null, "An unrelated custom screen stays in control");
        check(queue.active(first), "The interrupted instance is still recognized if another mod returns to it");
        check(queue.next(first, false, false) == null && creates.get() == 1, "Returning directly to the same popup does not recreate it");
        check(queue.complete(first) && queue.size() == 1, "A directly restored popup acknowledges exactly once");
        check(!queue.complete(first), "Repeated acknowledgement cannot consume the next notice");
        check(settle(queue, menu) != null, "The next mod's notice still appears");

        var retry = new PopupSequence<Object>(3);
        retry.enqueue("a:notice", 0, parent -> new Object());
        Object abandoned = settle(retry, menu);
        retry.next(foreign, false, false);
        Object restored = settle(retry, menu);
        check(restored != null && restored != abandoned, "Returning to a menu rebuilds the interrupted popup against the current parent");
        check(!retry.complete(abandoned), "A stale replaced instance cannot complete the rebuilt popup");
        check(retry.complete(restored), "The rebuilt popup completes normally");
    }
    private static void canceledOpen(){
        var queue = new PopupSequence<Object>(3);
        Object menu = new Object(), replacement = new Object();
        queue.enqueue("a:notice", 0, parent -> new Object());
        Object canceled = settle(queue, menu);
        check(queue.next(replacement, false, false) == null && queue.size() == 1, "A mod canceling or replacing setScreen leaves the request pending");
        check(settle(queue, menu) != canceled, "A canceled opening is retried after the replacement closes");

        var delayed = new PopupSequence<Object>(3);
        delayed.enqueue("a:notice", 0, parent -> new Object());
        delayed.next(menu, true, false); delayed.next(menu, true, false);
        check(delayed.next(menu, true, true) == null, "Loading overlays and registered busy guards prevent opening");
        check(delayed.next(menu, true, false) == null && delayed.next(menu, true, false) == null, "Clearing a guard starts a fresh settling interval");
        check(delayed.next(menu, true, false) != null, "The notice appears once the menu remains unblocked");
        var changing = new PopupSequence<Object>(3);
        changing.enqueue("a:notice", 0, parent -> new Object());
        for(int tick = 0; tick < 20; tick++) check(changing.next(new Object(), true, false) == null, "Repeated menu replacements never steal the foreground");
    }
    private static void cancellation(){
        var queue = new PopupSequence<Object>(3);
        Object menu = new Object();
        queue.enqueue("a:notice", 0, parent -> new Object());
        queue.next(menu, true, false);
        check(queue.cancel("a:notice") && queue.size() == 0, "Manual reset can discard a waiting definition");
        Object refreshed = new Object();
        queue.enqueue("a:notice", 0, parent -> refreshed);
        check(settle(queue, menu) == refreshed, "Reset requeues the freshly loaded definition");
        queue.next(new Object(), false, false);
        check(queue.cancel("a:notice") && settle(queue, menu) == null, "Canceled interrupted requests do not reappear");
    }
    private static void failedFactory(){
        var queue = new PopupSequence<Object>(1);
        Object menu = new Object(), valid = new Object();
        queue.enqueue("a:broken", 0, parent -> { throw new IllegalArgumentException("Invalid notice"); });
        queue.enqueue("b:valid", 0, parent -> valid);
        try{ queue.next(menu, true, false); throw new AssertionError("Expected invalid factory"); }
        catch(IllegalArgumentException expected){ checks++; }
        check(queue.size() == 1 && queue.next(menu, true, false) == valid, "A broken mod's notice does not block other mods");
    }
    private static void history() throws Exception{
        var file = Files.createTempDirectory("tutorial-popup-reset-checks").resolve("history.json");
        var history = new VersionedPopupHistory(file);
        var id = ResourceLocation.parse("createthrusters:popup/changes.json");
        var other = ResourceLocation.parse("other:popup/changes.json");
        history.acknowledge("player", id, "2.2.0"); history.acknowledge("player", id, "2.1.0");
        history.acknowledge("player", other, "2.2.0"); history.acknowledge("another-player", id, "2.2.0");
        history.forget("player", id, "2.2.0");
        check(!new VersionedPopupHistory(file).seen("player", id, "2.2.0"), "Manual reset persists across restarts");
        check(history.seen("player", id, "2.1.0") && history.seen("player", other, "2.2.0")
                && history.seen("another-player", id, "2.2.0"), "Reset preserves unrelated versions, mods and players");
    }
    private static void rendering() throws Exception{
        var render = calls("client/tutorial/TutorialNoticeScreen", "render");
        check(index(render, "GuiRenderLayer.pushFlattened") < index(render, "Screen.render"), "Parent widgets and items render inside a flattened background layer");
        check(index(render, "Screen.render") < index(render, "GuiRenderLayer.close")
                && index(render, "GuiRenderLayer.close") < index(render, "GuiRenderLayer.push"), "Buffered parent geometry is flushed before the raised foreground begins");
        check(index(render, "GuiRenderLayer.push") < index(render, "GuiGraphics.fill")
                && index(render, "GuiGraphics.fill") < index(render, "TutorialOverlay.drawBubble"), "Both dimming and the bubble render above the parent");
        var close = calls("client/tutorial/TutorialNoticeScreen", "onClose");
        check(index(close, "TutorialPopups.complete") < index(close, "Runnable.run"), "The queue is completed before callbacks can open another screen");
        var reset = calls("client/tutorial/VersionedPopups", "reset");
        check(index(reset, "TutorialPopups.isMenu") < index(reset, "VersionedPopupHistory.forget"), "Manual resets are scoped to the main menu");
        check(index(reset, "TutorialPopups.cancel") >= 0 && index(reset, "Set.remove") >= 0, "Reset clears queued definitions and the session seen cache");
        var shortcut = calls("client/tutorial/VersionedPopups", "lambda$register$");
        check(index(shortcut, "Screen.hasControlDown") >= 0 && index(shortcut, "Screen.hasShiftDown") >= 0
                && index(shortcut, "TutorialPopups.isMenu") >= 0 && index(shortcut, "VersionedPopups.resetAll") >= 0, "The reset shortcut requires both modifiers and an eligible menu");
    }
    private static List<String> calls(String suffix, String method) throws Exception{
        var calls = new ArrayList<String>();
        try(var input = TutorialPopupChecks.class.getClassLoader().getResourceAsStream("com/rieno/gadgetsandgizmos/lib/" + suffix + ".class")){
            if(input == null) throw new AssertionError("Missing compiled class: " + suffix);
            new ClassReader(input).accept(new ClassVisitor(Opcodes.ASM9){
                @Override public MethodVisitor visitMethod(int access, String name, String descriptor, String signature, String[] exceptions){
                    if(!name.equals(method) && !name.startsWith(method)) return null;
                    return new MethodVisitor(Opcodes.ASM9){
                        @Override public void visitMethodInsn(int opcode, String owner, String name, String descriptor, boolean iface){
                            calls.add(owner.substring(owner.lastIndexOf('/') + 1) + "." + name);
                        }
                    };
                }
            }, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        }
        return calls;
    }
    private static int index(List<String> calls, String method){
        int found = calls.indexOf(method);
        if(found < 0) throw new AssertionError("Missing call: " + method + " in " + calls);
        return found;
    }
    private static Object settle(PopupSequence<Object> queue, Object menu){
        Object next = null;
        for(int tick = 0; tick < 3; tick++){
            var candidate = queue.next(menu, true, false);
            if(candidate != null){ check(next == null, "Only one popup opens per settling interval"); next = candidate; }
        }
        return next;
    }
    private static void check(boolean value, String message){ checks++; if(!value) throw new AssertionError(message); }
}
