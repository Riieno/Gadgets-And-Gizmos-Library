package com.rieno.gadgetsandgizmos.lib.client.ui;

import com.rieno.gadgetsandgizmos.lib.scm.ScmPidTuning;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Supplier;
import static com.rieno.gadgetsandgizmos.lib.scm.ScmPidTuning.*;

// Share gain controls and a draggable second-order pole plot across SCM hosts
public final class ScmPidPanel{
    @FunctionalInterface public interface NumberEditor{ void edit(String label, double current, Consumer<Double> accept); }
    @FunctionalInterface public interface ButtonPainter{
        void draw(GuiGraphics graphics, int x, int y, int width, String label, int mouseX, int mouseY, boolean selected, boolean dropdown);
    }
    @FunctionalInterface public interface PanelPainter{ void draw(GuiGraphics graphics, int x, int y, int width, int height); }
    public record Theme(int text, int muted, int accent, int panel, int border, int hover, int canvas){}
    private final Font font;
    private final Supplier<ScmPidTuning> tuning;
    private final Supplier<CompoundTag> telemetry;
    private final Runnable changed;
    private final NumberEditor editor;
    private Loop loop = Loop.ANGULAR_RECOVERY;
    private int axis, scroll, x, y, width, height, dragging = -1;
    private boolean poles;
    private double range = 5, first = -1, second = -1, imaginary;
    private Theme theme = new Theme(0xFFE0EDF4, 0xFF91A9B8, 0xFF91D9FF, 0xFF233546, 0xFF405467, 0xFF38536A, 0xFF081017);
    private ButtonPainter buttonPainter;
    private PanelPainter panelPainter;
    private ChoiceDropdown selector;
    public ScmPidPanel(Font font, Supplier<ScmPidTuning> tuning, Supplier<CompoundTag> telemetry, Runnable changed, NumberEditor editor){
        this.font = font; this.tuning = tuning; this.telemetry = telemetry; this.changed = changed; this.editor = editor;
    }
    // Hosts supply their existing sidebar palette and painted controls
    public void theme(Theme theme, ButtonPainter buttons, PanelPainter panels){
        this.theme = theme; buttonPainter = buttons; panelPainter = panels;
    }
    public boolean dropdownOpen(){ return selector != null && selector.isOpen(); }
    public void closeDropdown(){ if(selector != null) selector.close(); }
    public void renderDropdown(GuiGraphics graphics, int mx, int my){ if(selector != null) selector.render(graphics, mx, my); }
    public boolean keyPressed(int key){ return selector != null && selector.keyPressed(key); }
    public boolean charTyped(char ch){ return selector != null && selector.charTyped(ch); }
    public void render(GuiGraphics graphics, int x, int y, int width, int height, int mouseX, int mouseY){
        this.x = x; this.y = y; this.width = width; this.height = height;
        scroll = Math.clamp(scroll, 0, Math.max(0, contentHeight() - height));
        graphics.enableScissor(x, y, x + width, y + height);
        int top = y - scroll + 40;
        panel(graphics, x, top - 40, width, 50);
        text(graphics, "Configure PID", x + 10, top - 30, theme.text());
        text(graphics, "Control loop gains and pole placement", x + 10, top - 12, theme.muted());
        button(graphics, x, top + 18, width, label(loop), mouseX, mouseY, false, true);
        for(int idx = 0; idx < 3; idx++) button(graphics, x + idx * width / 3, top + 40, width / 3 - 2,
                String.valueOf("XYZ".charAt(idx)), mouseX, mouseY, axis == idx, false);
        var data = sample();
        text(graphics, data.isEmpty() ? "Waiting for this control loop" : data.getBoolean("Active") ? "Live calculated gains" : "Last calculated (inactive)", x, top + 64, theme.muted());
        for(var gain : Gain.values()){
            int row = top + 80 + gain.ordinal() * 48;
            var val = tuning.get().override(loop, axis, gain);
            text(graphics, gain + " live: " + format(data.getDouble("Live" + gain)), x, row, theme.text());
            button(graphics, x + width - 62, row - 3, 62, val.enabled() ? "Override" : "Live", mouseX, mouseY, val.enabled(), false);
            button(graphics, x, row + 12, width, gain + " = " + format(val.enabled() ? val.value() : data.getDouble("Live" + gain)) + "  (edit)", mouseX, mouseY);
        }
        button(graphics, x, top + 228, width, poles ? "Hide pole placement" : "Show pole placement", mouseX, mouseY);
        int summaryY = top + 254;
        if(poles){
            if(dragging < 0) readPoles();
            int plotTop = top + 284;
            text(graphics, "Drag poles: Re < 0, Im +/-", x, top + 252, theme.muted());
            text(graphics, velocityLoop() ? "Rate pole sets I/D to zero" : "PD design sets I to zero", x, top + 265, theme.muted());
            graphics.fill(x, plotTop, x + width, plotTop + 100, theme.canvas());
            graphics.renderOutline(x, plotTop, width, 100, theme.border());
            graphics.fill(x, plotTop + 50, x + width, plotTop + 51, theme.border());
            graphics.fill(x + width - 2, plotTop, x + width - 1, plotTop + 100, theme.border());
            drawPole(graphics, first, imaginary, plotTop);
            drawPole(graphics, second, -imaginary, plotTop);
            text(graphics, format(first) + (imaginary > 0 ? " +/- " + format(imaginary) + "i" : ", " + format(second)), x, plotTop + 105, theme.accent());
            text(graphics, "-" + format(range) + " < Re < 0", x, plotTop + 118, theme.muted());
            summaryY = plotTop + 142;
        }
        text(graphics, "All loops: P / I / D", x, summaryY, theme.accent());
        int row = summaryY + 16;
        for(var control : Loop.values()) for(int idx = 0; idx < 3; idx++){
            var sample = telemetry.get().getCompound(key(control, idx));
            String name = shortLabel(control) + " " + "XYZ".charAt(idx);
            text(graphics, name + ": " + (sample.isEmpty() ? "idle" : format(sample.getDouble("P")) + "/" + format(sample.getDouble("I")) + "/" + format(sample.getDouble("D"))), x, row, control == loop && idx == axis ? theme.accent() : theme.muted());
            row += 13;
        }
        graphics.disableScissor();
        if(contentHeight() > height){
            int track = Math.max(1, height - 4), thumb = Math.max(12, track * height / contentHeight());
            int pos = y + 2 + scroll * (track - thumb) / Math.max(1, contentHeight() - height);
            graphics.fill(x + width - 2, pos, x + width, pos + thumb, theme.accent());
        }
        renderDropdown(graphics, mouseX, mouseY);
    }
    public boolean mouseClicked(double mx, double my, int button){
        if(dropdownOpen()) return selector.mouseClicked(mx, my, button);
        if(button != 0 || !inside(mx, my, x, y, width, height)) return false;
        int top = y - scroll + 40;
        if(inside(mx, my, x, top + 18, width, 18)){
            selector = new ChoiceDropdown(font, new ChoiceDropdown.Colors(theme.panel(), theme.border(), theme.text(), theme.muted(), theme.accent(), theme.hover()));
            var window = net.minecraft.client.Minecraft.getInstance().getWindow();
            selector.open("PID control loop", java.util.Arrays.stream(Loop.values())
                    .map(value -> new ChoiceDropdown.Option(value.name(), label(value), net.minecraft.world.item.ItemStack.EMPTY)).toList(),
                    x, top + 18, width, 18, window.getGuiScaledWidth(), window.getGuiScaledHeight(), option -> loop = Loop.valueOf(option.value()));
            return true;
        }
        if(inside(mx, my, x, top + 40, width, 18)){ axis = Math.clamp((int)(mx - x) * 3 / Math.max(1, width), 0, 2); return true; }
        for(var gain : Gain.values()){
            int row = top + 80 + gain.ordinal() * 48;
            var val = tuning.get().override(loop, axis, gain);
            if(inside(mx, my, x + width - 62, row - 3, 62, 18)){
                tuning.get().set(loop, axis, gain, !val.enabled(), tuning.get().configured(loop, axis, gain) ? val.value() : sample().getDouble("Live" + gain));
                changed.run(); return true;
            }
            if(inside(mx, my, x, row + 12, width, 18)){
                Loop selectedLoop = loop; int selectedAxis = axis;
                editor.edit(label(loop) + " " + "XYZ".charAt(axis) + " " + gain,
                        val.enabled() ? val.value() : sample().getDouble("Live" + gain), number -> {
                            tuning.get().set(selectedLoop, selectedAxis, gain, true, number); changed.run();
                        }); return true;
            }
        }
        if(inside(mx, my, x, top + 228, width, 18)){ poles = !poles; return true; }
        if(poles && inside(mx, my, x, top + 284, width, 100)){
            readPoles(); double real = real(mx);
            dragging = imaginary > 0 ? (my < top + 334 ? 0 : 1) : Math.abs(real - first) <= Math.abs(real - second) ? 0 : 1;
            movePole(mx, my); return true;
        }
        int summaryY = top + (poles ? 426 : 254) + 16;
        if(my >= summaryY){
            int idx = (int)(my - summaryY) / 13;
            if(idx >= 0 && idx < Loop.values().length * 3){ loop = Loop.values()[idx / 3]; axis = idx % 3; scroll = 0; }
        }
        return true;
    }
    public boolean mouseDragged(double mx, double my){ if(dragging < 0) return false; movePole(mx, my); return true; }
    public void mouseReleased(){
        if(dragging < 0) return;
        dragging = -1; changed.run();
    }
    public boolean mouseScrolled(double mx, double my, double amount){
        if(dropdownOpen()) return selector.mouseScrolled(mx, my, amount);
        if(!inside(mx, my, x, y, width, height)) return false;
        scroll = Math.clamp(scroll - (int)Math.round(amount * 22), 0, Math.max(0, contentHeight() - height)); return true;
    }
    private void movePole(double mx, double my){
        double real = real(mx), imag = Math.abs((y - scroll + 374 - my) / 50 * range * .5);
        if(velocityLoop()){
            first = second = real; imaginary = 0;
            tuning.get().set(loop, axis, Gain.P, true, -real); tuning.get().set(loop, axis, Gain.I, true, 0); tuning.get().set(loop, axis, Gain.D, true, 0);
            return;
        }
        if(imag < range * .035) imag = 0;
        if(imag > 0){ first = second = real; imaginary = Math.min(Math.sqrt(1_000_000 - real * real), Math.min(range * .5, imag)); }
        else{
            imaginary = 0;
            first = Math.clamp(first, -990, -.001); second = Math.clamp(second, -990, -.001);
            if(dragging == 0) first = real; else second = real;
        }
        tuning.get().poles(loop, axis, first, second, imaginary);
    }
    private double real(double mx){ return -Math.clamp((x + width - 1 - mx) / Math.max(1, width - 2) * range, .001, Math.min(990, range)); }
    private void readPoles(){
        var data = sample();
        double p = tuning.get().resolve(loop, axis, Gain.P, data.isEmpty() ? 1 : data.getDouble("LiveP"));
        double d = tuning.get().resolve(loop, axis, Gain.D, data.isEmpty() ? 2 : data.getDouble("LiveD"));
        if(velocityLoop()){
            first = second = -p; imaginary = 0; range = Math.max(1, p * 1.5); return;
        }
        double discriminant = d * d - 4 * p;
        imaginary = discriminant < 0 ? Math.sqrt(-discriminant) / 2 : 0;
        first = -d / 2 + (discriminant > 0 ? Math.sqrt(discriminant) / 2 : 0);
        second = -d / 2 - (discriminant > 0 ? Math.sqrt(discriminant) / 2 : 0);
        range = Math.max(1, Math.max(Math.abs(first), Math.max(Math.abs(second), imaginary * 2)) * 1.5);
    }
    private void drawPole(GuiGraphics graphics, double real, double imag, int top){
        int px = x + width - 1 + (int)(real / range * (width - 2)), py = top + 50 - (int)(imag / range * 100);
        graphics.drawString(font, "x", px - 2, py - 4, theme.accent(), false);
    }
    private CompoundTag sample(){ return telemetry.get().getCompound(key(loop, axis)); }
    private boolean velocityLoop(){ return loop == Loop.LINEAR_VELOCITY || loop == Loop.ANGULAR_VELOCITY; }
    private int contentHeight(){ return 40 + (poles ? 426 : 254) + 16 + Loop.values().length * 3 * 13 + 8; }
    private void text(GuiGraphics graphics, String text, int x, int y, int color){ graphics.drawString(font, font.plainSubstrByWidth(text, Math.max(1, width - 4)), x, y, color, false); }
    private void button(GuiGraphics graphics, int x, int y, int width, String text, int mx, int my){
        button(graphics, x, y, width, text, mx, my, false, false);
    }
    private void button(GuiGraphics graphics, int x, int y, int width, String text, int mx, int my, boolean selected, boolean dropdown){
        if(buttonPainter != null){ buttonPainter.draw(graphics, x, y, width, text, mx, my, selected, dropdown); return; }
        graphics.fill(x, y, x + width, y + 18, inside(mx, my, x, y, width, 18) ? theme.hover() : theme.panel());
        graphics.renderOutline(x, y, width, 18, selected ? theme.accent() : theme.border());
        if(dropdown) GuiDropdownControl.drawContents(graphics, font, text, x, y, width, 18, 1,
                new GuiDropdownControl.Colors(theme.panel(), theme.border(), theme.text(), theme.accent()));
        else graphics.drawCenteredString(font, font.plainSubstrByWidth(text, Math.max(1, width - 4)), x + width / 2, y + 5,
                selected ? theme.accent() : theme.text());
    }
    private void panel(GuiGraphics graphics, int x, int y, int width, int height){
        if(panelPainter != null) panelPainter.draw(graphics, x, y, width, height);
        else{
            graphics.fill(x, y, x + width, y + height, theme.panel());
            graphics.renderOutline(x, y, width, height, theme.border());
        }
    }
    private static boolean inside(double mx, double my, int x, int y, int width, int height){ return mx >= x && mx < x + width && my >= y && my < y + height; }
    private static String label(Loop loop){ return loop.name().replace('_', ' ').toLowerCase(Locale.ROOT); }
    private static String shortLabel(Loop loop){ return (loop.ordinal() < 3 ? "Lin " : "Ang ") + switch(loop.ordinal() % 3){ case 0 -> "Pos"; case 1 -> "PD"; default -> "Vel"; }; }
    private static String format(double val){ return String.format(Locale.ROOT, "%.3g", val); }
}
