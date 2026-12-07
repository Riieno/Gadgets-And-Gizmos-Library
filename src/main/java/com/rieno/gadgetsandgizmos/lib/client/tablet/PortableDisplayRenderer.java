package com.rieno.gadgetsandgizmos.lib.client.tablet;

import com.rieno.gadgetsandgizmos.lib.client.ui.DisplayFramePreview;
import com.rieno.gadgetsandgizmos.lib.client.render.GuiPoseScissor;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;

// Display a host-supplied media frame with an output selector and normalized wireless input.
public final class PortableDisplayRenderer implements TabletAppClientRenderer{
    private static final TabletLayout CANVAS = new TabletLayout(320, 180);
    private static final TabletLayout.Rect HEADER = new TabletLayout.Rect(8, 24, 304, 13);
    private static final TabletLayout.Rect VIEW = new TabletLayout.Rect(8, 41, 304, 122);
    private static final TabletLayout.Rect POPUP = new TabletLayout.Rect(48, 39, 264, 124);
    private static final int ROW_HEIGHT = 13;
    private final PaintedCardArtwork artwork;

    public PortableDisplayRenderer(){ this(null); }
    public PortableDisplayRenderer(ResourceLocation atlas){ artwork = atlas == null ? null : new PaintedCardArtwork(atlas); }
    public static final class State implements TabletAppClientState{
        private boolean selecting;
        private boolean terminalFocused;
        private int offset;
        private String prompt = "";
        private CompoundTag choices;
        private int choiceOffset;
        private long lastPoll;
    }
    @Override public boolean ownsTabletSurface(){ return true; }
    @Override public TabletAppClientState createScreenState(){ return new State(); }
    @Override public void render(TabletAppClientContext ctx, TabletAppClientState raw){
        var state = (State)raw; var bounds = bounds(ctx); var graphics = ctx.graphics();
        long now = net.minecraft.Util.getMillis();
        if(now - state.lastPoll >= 250){ state.lastPoll = now; ctx.actions().send("refresh", ""); }
        var prompt = ctx.data().getCompound("DisplayPrompt");
        if(!prompt.isEmpty() && !prompt.getString("Token").equals(state.prompt)){
            state.prompt = prompt.getString("Token");
            if(prompt.contains("Options")){ state.choices = prompt.copy(); state.choiceOffset = 0; }
            else ctx.ui().editText(prompt.getString("Label"), prompt.getString("Value"), 256,
                    text -> ctx.actions().send("display_input", "text|" + prompt.getDouble("X") + "|" + prompt.getDouble("Y") + "|0|" + text));
        }
        graphics.pose().pushPose();
        try{
            graphics.pose().translate(bounds.left(), bounds.top(), 0); graphics.pose().scale((float)bounds.scaleX(), (float)bounds.scaleY(), 1);
            if(artwork == null) graphics.fill(6, 24, 314, 165, 0xFF101318);
            else{
                artwork.background(graphics);
                artwork.button(graphics, HEADER.left(), HEADER.top(), 39, HEADER.height());
                artwork.button(graphics, 49, HEADER.top(), 263, HEADER.height(), 0xE2B65A);
            }
            graphics.drawString(ctx.font(), Component.translatable("gadgetsngizmos.text.portable_display_back"), 11, 26, 0xFFFFFFFF, false);
            var outputs = ctx.data().getList("DisplayOutputs", Tag.TAG_COMPOUND); String selected = ctx.data().getString("SelectedOutput"); String label = "Select ACC Display output";
            for(Tag tag : outputs){ var row = (CompoundTag)tag; if(row.getString("Id").equals(selected)) label = row.getString("Name"); }
            graphics.drawString(ctx.font(), ctx.font().plainSubstrByWidth(label + " v", 255), 53, 26, 0xFFFFD581, false);
            try(var clip = GuiPoseScissor.push(graphics, VIEW.left(), VIEW.top(), VIEW.left() + VIEW.width(), VIEW.top() + VIEW.height())){
                DisplayFramePreview.draw(graphics, ctx.font(), ctx.data().getCompound("DisplayFrame"), VIEW.left(), VIEW.top(), VIEW.width(), VIEW.height());
            }
            if(state.choices != null){
                graphics.pose().translate(0, 0, 240); graphics.fill(POPUP.left(), POPUP.top(), POPUP.left() + POPUP.width(), POPUP.top() + POPUP.height(), 0xFF252B35);
                var options = state.choices.getList("Options", Tag.TAG_COMPOUND);
                for(int idx = state.choiceOffset; idx < Math.min(options.size(), state.choiceOffset + 9); idx++)
                    graphics.drawString(ctx.font(), ctx.font().plainSubstrByWidth(options.getCompound(idx).getString("Label"), 260), 52, 43 + (idx - state.choiceOffset) * ROW_HEIGHT, 0xFFFFFFFF, false);
            }
            if(state.selecting){
                graphics.pose().translate(0, 0, 250); graphics.fill(POPUP.left(), POPUP.top(), POPUP.left() + POPUP.width(), POPUP.top() + POPUP.height(), 0xFF252B35);
                for(int idx = state.offset; idx < Math.min(outputs.size(), state.offset + 9); idx++){
                    var row = outputs.getCompound(idx); graphics.drawString(ctx.font(), ctx.font().plainSubstrByWidth(row.getString("Name"), 260), 52, 43 + (idx - state.offset) * ROW_HEIGHT,
                            row.getString("Id").equals(selected) ? 0xFFFFD581 : 0xFFFFFFFF, false);
                }
                if(outputs.isEmpty()) graphics.drawString(ctx.font(), "No ACC Display outputs", 52, 43, 0xFFAAAAAA, false);
            }
        }finally{ graphics.pose().popPose(); }
    }
    @Override public boolean mouseClicked(TabletAppClientContext ctx, TabletAppClientState raw, double mouseX, double mouseY, int button){
        var state = (State)raw; var bounds = bounds(ctx); double x = (mouseX - bounds.left()) / bounds.scaleX(), y = (mouseY - bounds.top()) / bounds.scaleY();
        if(HEADER.contains(x, y)){
            if(x < 48){
                state.selecting = false; state.choices = null; state.terminalFocused = false;
                ctx.actions().send("display_close", "");
            }else state.selecting = !state.selecting;
            return true;
        }
        if(state.choices != null){
            int idx = state.choiceOffset + (int)Math.floor((y - 43) / ROW_HEIGHT); var options = state.choices.getList("Options", Tag.TAG_COMPOUND);
            if(POPUP.contains(x, y) && idx >= 0 && idx < options.size())
                ctx.actions().send("display_input", "text|" + state.choices.getDouble("X") + "|" + state.choices.getDouble("Y") + "|0|" + options.getCompound(idx).getString("Key"));
            state.choices = null; return true;
        }
        if(state.selecting){
            int idx = state.offset + (int)Math.floor((y - 43) / ROW_HEIGHT); var rows = ctx.data().getList("DisplayOutputs", Tag.TAG_COMPOUND);
            if(POPUP.contains(x, y) && idx >= 0 && idx < rows.size()) ctx.actions().send("select_display", rows.getCompound(idx).getString("Id"));
            state.selecting = false; return true;
        }
        boolean handled = pointer(ctx, x, y, "click", button == 1 && ctx.ui().projected() ? 0 : button);
        state.terminalFocused = handled && "terminal".equals(ctx.data().getCompound("DisplayFrame").getCompound("Content").getCompound("External").getString("Format"));
        return handled;
    }
    @Override public boolean mouseDragged(TabletAppClientContext ctx, TabletAppClientState raw, double x, double y, int button, double dx, double dy){
        var bounds = bounds(ctx); return pointer(ctx, (x - bounds.left()) / bounds.scaleX(), (y - bounds.top()) / bounds.scaleY(), "drag", button);
    }
    @Override public boolean mouseScrolled(TabletAppClientContext ctx, TabletAppClientState raw, double x, double y, double dx, double dy){
        var state = (State)raw;
        if(state.choices != null){ state.choiceOffset = Math.clamp(state.choiceOffset - (int)Math.signum(dy), 0, Math.max(0, state.choices.getList("Options", Tag.TAG_COMPOUND).size() - 9)); return true; }
        if(state.selecting){ state.offset = Math.clamp(state.offset - (int)Math.signum(dy), 0, Math.max(0, ctx.data().getList("DisplayOutputs", Tag.TAG_COMPOUND).size() - 9)); return true; }
        if(state.terminalFocused){ var bounds = bounds(ctx); return pointer(ctx, (x - bounds.left()) / bounds.scaleX(), (y - bounds.top()) / bounds.scaleY(), "scroll", -(int)Math.signum(dy)); }
        return false;
    }
    @Override public boolean mouseReleased(TabletAppClientContext ctx, TabletAppClientState raw, double x, double y, int button){
        if(!((State)raw).terminalFocused) return false;
        ctx.actions().send("display_input", "release|0.5|0.5|" + button); return true;
    }
    @Override public boolean keyPressed(TabletAppClientContext ctx, TabletAppClientState raw, int key, int scan, int modifiers){
        var state = (State)raw;
        if(key == org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE){ state.terminalFocused = false; return false; }
        if(!state.terminalFocused || key < 0 || key > 512) return false;
        ctx.actions().send("display_input", "key|0.5|0.5|" + key); return true;
    }
    @Override public boolean keyReleased(TabletAppClientContext ctx, TabletAppClientState raw, int key, int scan, int modifiers){
        if(!((State)raw).terminalFocused || key < 0 || key > 512) return false;
        ctx.actions().send("display_input", "key_up|0.5|0.5|" + key); return true;
    }
    @Override public boolean chatTyped(TabletAppClientContext ctx, TabletAppClientState raw, char ch, int modifiers){
        if(!((State)raw).terminalFocused || ch < 32 || ch > 255) return false;
        ctx.actions().send("display_input", "char|0.5|0.5|" + (int)ch); return true;
    }
    private static boolean pointer(TabletAppClientContext ctx, double x, double y, String action, int button){
        var frame = ctx.data().getCompound("DisplayFrame");
        if(!VIEW.contains(x, y)) return false;
        var point = DisplayFramePreview.point(frame, VIEW.width(), VIEW.height(), x - VIEW.left(), y - VIEW.top());
        if(point == null || point[0] < 0 || point[0] >= 1 || point[1] < 0 || point[1] >= 1) return false;
        ctx.actions().send("display_input", action + "|" + point[0] + "|" + point[1] + "|" + button); return true;
    }
    private static TabletLayout.Bounds bounds(TabletAppClientContext ctx){ return CANVAS.stretch(ctx.surface().left(), ctx.surface().top(), ctx.surface().width(), ctx.surface().height()); }
}
