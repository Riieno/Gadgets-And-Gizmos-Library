package com.rieno.gadgetsandgizmos.lib.client.tutorial;

import com.rieno.gadgetsandgizmos.lib.tutorial.GuidedTutorial;
import com.rieno.gadgetsandgizmos.lib.tutorial.TutorialProgress;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import java.util.List;
import java.util.Objects;

// Play a data-driven tutorial over its sandbox: dim unfocused areas, outline targets and gate input to the focus.
public class TutorialPlayer implements TutorialLayer{
    // Completion and skipping are reported once; interruptions report whether the sandbox failed
    public interface Listener{
        void finished(TutorialPlayer player, boolean completed);
        default void interrupted(TutorialPlayer player, boolean failed){}
        // The player completed the tutorial and chose a follow-up; listeners that cannot chain just finish
        default void continueWith(TutorialPlayer player, ResourceLocation next){ finished(player, true); }
    }
    private final ResourceLocation id;
    private final GuidedTutorial tutorial;
    private final Listener listener;
    private final TutorialProgress progress;
    private TutorialSandboxScreen screen;
    private List<TutorialOverlay.Focus> focus = List.of();
    private TutorialRegion bubble, back, skip, next;
    private int dragX = -1, dragY, grabX, grabY, scroll, maxScroll;
    private boolean dragging, resizing, confirmSkip, done, ready;
    private Integer userWidth, userHeight;
    // Follow-ups offered after the last step, or null while the tutorial is still running
    private List<java.util.Map.Entry<GuidedTutorial.Next, GuidedTutorial>> choices;
    private List<TutorialRegion> choiceButtons = List.of();
    private TutorialRegion doneButton;

    public TutorialPlayer(ResourceLocation id, GuidedTutorial tutorial, Listener listener){
        this.id = id; this.tutorial = Objects.requireNonNull(tutorial); this.listener = Objects.requireNonNull(listener);
        progress = new TutorialProgress(tutorial, GuidedTutorials::shows);
    }
    public ResourceLocation id(){ return id; }
    public GuidedTutorial tutorial(){ return tutorial; }
    public TutorialProgress progress(){ return progress; }
    @Override public void attached(TutorialSandboxScreen screen){
        this.screen = screen;
        enter();
    }

    @Override public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta){
        if(screen != null && choices != null && !done){ renderChoices(graphics, mouseX, mouseY); return; }
        if(screen == null || progress.complete()) return;
        var mc = Minecraft.getInstance();
        var font = mc.font;
        var step = progress.step();
        var style = TutorialOverlay.Style.of(tutorial, step);
        int width = screen.width, height = screen.height;
        focus = TutorialOverlay.focus(step, style, screen.targets(), width, height);
        TutorialOverlay.paint(graphics, width, height, style, focus);
        ready = !screen.preparing() && progress.ready(screen::test);

        String counter = (progress.index() + 1) + "/" + progress.count();
        String hint = confirmSkip ? "Press Esc again to skip this tutorial" : ready ? "" : "Complete the highlighted action to continue";
        TutorialRegion anchor = null;
        for(var entry : focus) anchor = anchor == null ? entry.region() : anchor.union(entry.region());
        var layout = TutorialOverlay.layoutBubble(font, step, anchor, counter, !hint.isEmpty(), width, height, dragX, dragY, userWidth, userHeight);
        bubble = layout.bubble();
        maxScroll = layout.maxScroll();
        scroll = Math.clamp(scroll, 0, maxScroll);
        TutorialOverlay.drawBubble(graphics, font, layout, style, step.title(), counter, (progress.index() + 1)/(double)progress.count(),
                scroll, hint, confirmSkip, true, true);
        boolean last = progress.index() + 1 == progress.count();
        boolean manual = step.advance().equals("button") || last;
        var buttons = TutorialOverlay.drawButtons(graphics, font, layout, style, progress.index() > 0, manual ? last ? "Finish" : "Next" : null,
                ready, mouseX, mouseY);
        back = buttons.back(); skip = buttons.skip(); next = buttons.next();
        TutorialOverlay.resizeGrip(graphics, bubble, style, mouseX, mouseY, resizing);
    }

    // Input reaches the sandbox only inside focused areas unless the step allows free interaction
    @Override public boolean accepts(double mouseX, double mouseY){
        if(choices != null || progress.complete() || inside(bubble, mouseX, mouseY)) return false;
        return switch(progress.step().interaction()){
            case "free" -> true;
            case "none" -> false;
            default -> focus.stream().anyMatch(val -> val.region().contains(mouseX, mouseY));
        };
    }
    @Override public boolean acceptsKeys(){ return !progress.complete() && !progress.step().interaction().equals("none"); }

    @Override public boolean mouseClicked(double mouseX, double mouseY, int button){
        if(choices != null){
            if(button != 0 || done) return true;
            for(int idx = 0; idx < choiceButtons.size(); idx++){
                if(!inside(choiceButtons.get(idx), mouseX, mouseY)) continue;
                done = true;
                listener.continueWith(this, choices.get(idx).getKey().id());
                return true;
            }
            if(inside(doneButton, mouseX, mouseY)) finish(true);
            return true;
        }
        if(!inside(bubble, mouseX, mouseY)) { confirmSkip = false; return false; }
        if(button != 0) return true;
        if(TutorialOverlay.resizeHandle(bubble, mouseX, mouseY)){
            resizing = true; grabX = bubble.right() - (int)mouseX; grabY = bubble.bottom() - (int)mouseY;
            dragX = bubble.x(); dragY = bubble.y();
        }else if(inside(next, mouseX, mouseY)) advance();
        else if(inside(back, mouseX, mouseY)) previous();
        else if(inside(skip, mouseX, mouseY)) finish(false);
        else{ dragging = true; grabX = (int)mouseX - bubble.x(); grabY = (int)mouseY - bubble.y(); dragX = bubble.x(); dragY = bubble.y(); }
        return true;
    }
    @Override public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY){
        if(resizing){
            userWidth = Math.clamp((int)Math.round(mouseX + grabX - bubble.x()), 150, Math.max(150, screen.width - 4));
            userHeight = Math.clamp((int)Math.round(mouseY + grabY - bubble.y()), 80, Math.max(80, screen.height - 4));
            return true;
        }
        if(!dragging) return false;
        this.dragX = (int)mouseX - grabX; this.dragY = (int)mouseY - grabY;
        return true;
    }
    @Override public boolean mouseReleased(double mouseX, double mouseY, int button){
        if(!dragging && !resizing) return false;
        dragging = false; resizing = false;
        return true;
    }
    @Override public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY){
        if(choices != null) return true;
        if(!inside(bubble, mouseX, mouseY)) return false;
        scroll = Math.clamp(scroll - (int)Math.signum(scrollY), 0, maxScroll);
        return true;
    }
    @Override public boolean keyPressed(int key, int scan, int modifiers){
        if(choices != null){
            if(key == 256) finish(true);
            return true;
        }
        if(key == 256 && progress.step().require().stream().anyMatch(action -> action.type().equals("keys_pressed")
                && TutorialKeys.matches(key, modifiers, action.target(), action.value()))){ confirmSkip = false; return false; }
        if(key != 256){ confirmSkip = false; return false; }
        if(confirmSkip) finish(false);
        else confirmSkip = true;
        return true;
    }
    @Override public void tick(){
        if(screen == null || done || screen.preparing() || dragging || resizing) return;
        // Every step is hidden by its config conditions, so there is nothing to play
        if(progress.count() == 0){ finish(false); return; }
        if(progress.complete()) return;
        var step = progress.step();
        if(step.advance().equals("auto") && progress.index() + 1 < progress.count() && progress.ready(screen::test)) advance();
    }
    @Override public void closed(Reason reason){
        if(done) return;
        done = true;
        if(reason != Reason.RESTORED) listener.interrupted(this, reason == Reason.FAILED);
    }

    public void advance(){
        if(done || screen.preparing() || !progress.next(screen::test)) return;
        resetBubble();
        if(progress.complete()){ if(!offerFollowUps()) finish(true); }
        else enter();
    }
    public void previous(){
        if(!progress.back()) return;
        resetBubble();
        enter();
    }
    // Prepare the sandbox for the current step from its captured state and setup actions
    private void enter(){
        if(screen == null || done || progress.complete()) return;
        var step = progress.step();
        screen.cancelPreparation();
        screen.clearKeyPresses();
        if(step.prepares()) screen.prepare(step);
    }
    // After the last step, offer the follow-ups that can start from where the player opened this tutorial
    private boolean offerFollowUps(){
        if(screen == null || tutorial.next().isEmpty()) return false;
        var available = GuidedTutorials.followUps(screen.original(), tutorial);
        if(available.isEmpty()) return false;
        choices = List.copyOf(available);
        return true;
    }
    private void renderChoices(GuiGraphics graphics, int mouseX, int mouseY){
        var font = Minecraft.getInstance().font;
        var style = TutorialOverlay.Style.of(tutorial, tutorial.steps().getLast());
        int width = screen.width, height = screen.height;
        TutorialOverlay.paint(graphics, width, height, style, List.of());
        int bw = Math.min(280, width - 20), bh = 46 + (choices.size() + 1)*20;
        bubble = new TutorialRegion((width - bw)/2, Math.max(4, (height - bh)/2), bw, bh);
        TutorialOverlay.panel(graphics, bubble, style);
        int x = bubble.x() + 9, y = bubble.y() + 7, inner = bw - 18;
        graphics.drawString(font, "Tutorial complete", x, y, style.title(), false);
        graphics.drawString(font, font.plainSubstrByWidth("Continue with a follow-up tutorial?", inner), x, y + 15, style.text(), false);
        var regions = new java.util.ArrayList<TutorialRegion>();
        y = bubble.y() + 38;
        for(var choice : choices){
            String label = choice.getKey().label().isEmpty() ? choice.getValue().title() : choice.getKey().label();
            regions.add(TutorialOverlay.button(graphics, font, font.plainSubstrByWidth(label, inner - 8), x, y, inner, true,
                    new TutorialRegion(x, y, inner, 16).contains(mouseX, mouseY), style));
            y += 20;
        }
        choiceButtons = List.copyOf(regions);
        doneButton = TutorialOverlay.button(graphics, font, "Done", x, y, inner, true, new TutorialRegion(x, y, inner, 16).contains(mouseX, mouseY), style);
    }
    @Override public void resized(){ dragging = false; resizing = false; dragX = -1; }
    private void resetBubble(){ dragX = -1; scroll = 0; confirmSkip = false; dragging = false; resizing = false; }
    private void finish(boolean completed){
        if(done) return;
        done = true;
        listener.finished(this, completed);
    }
    private static boolean inside(TutorialRegion region, double x, double y){ return region != null && region.contains(x, y); }
}
