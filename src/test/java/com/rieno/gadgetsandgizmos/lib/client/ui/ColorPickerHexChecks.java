package com.rieno.gadgetsandgizmos.lib.client.ui;

import com.mojang.blaze3d.font.GlyphInfo;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.font.FontSet;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.concurrent.atomic.AtomicInteger;

// Exercise the real inline field and picker callbacks without an OpenGL window.
public final class ColorPickerHexChecks{
    private static int checks;
    private static final Font FONT = font();
    private ColorPickerHexChecks(){}

    public static void main(String[] args) throws Exception{
        for(String text : new String[]{"#abcdef", "ABCDEF", "#80a1b2c3", "FF102030", "#00123456"}){
            var changed = new ArrayList<Integer>();
            var accepted = new AtomicInteger();
            var picker = picker(0xFF334455, changed, accepted, new AtomicInteger());
            clickHex(picker);
            type(picker, text);
            int expected = (int)Long.parseLong(text.replace("#", ""), 16);
            if(text.replace("#", "").length() == 6) expected |= 0xFF000000;
            check(!changed.isEmpty() && changed.getLast() == expected, "Complete RGB/ARGB entries update the live preview: " + text);
            check(editor(picker).isValid(), "Complete hex values validate");
            check(field(editor(picker)).getValue().equals(text), "Live preview preserves the draft while typing alpha digits");
            check(get(picker, "alphaText").equals(Integer.toString(expected >>> 24)), "Hex alpha updates the opacity field");
            picker.keyPressed(GLFW.GLFW_KEY_ENTER, 0, 0);
            check(picker.isOpen() && editor(picker) == null && accepted.get() == 0, "Enter completes inline editing before accepting the picker");
            picker.keyPressed(GLFW.GLFW_KEY_ENTER, 0, 0);
            check(!picker.isOpen() && accepted.get() == 1 && changed.getLast() == expected, "A second Enter accepts the chosen exact colour");
        }

        var changed = new ArrayList<Integer>();
        var accepted = new AtomicInteger();
        var cancelled = new AtomicInteger();
        var picker = picker(0x80336699, changed, accepted, cancelled);
        clickHex(picker);
        type(picker, "#123");
        check(changed.isEmpty() && !editor(picker).isValid(), "Incomplete input does not publish a partial colour");
        picker.accept();
        check(picker.isOpen() && editor(picker).isOpen() && accepted.get() == 0, "Incomplete values prevent picker acceptance");
        check(editor(picker).mouseClicked(-10, -10, 0) && editor(picker).isOpen(), "Invalid inline input consumes outside clicks");
        type(picker, "456");
        check(changed.getLast() == 0xFF123456, "An incomplete draft can be finished normally");
        picker.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0);
        check(picker.isOpen() && editor(picker) == null && changed.getLast() == 0x80336699, "Escape restores the colour from before inline editing");
        picker.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0);
        check(!picker.isOpen() && cancelled.get() == 1 && accepted.get() == 0, "A second Escape cancels the complete picker");

        changed.clear();
        picker = picker(0xFF334455, changed, new AtomicInteger(), new AtomicInteger());
        clickHex(picker);
        var field = field(editor(picker));
        field.insertText("#12GGFF");
        check(field.getValue().equals("#334455") && changed.isEmpty(), "Invalid pasted characters leave the existing colour intact");
        field.insertText("#112233");
        check(changed.getLast() == 0xFF112233, "Pasted hex replaces the selected field using native text editing");
        field.setCursorPosition(3);
        field.setHighlightPos(4);
        field.insertText("0");
        check(field.getValue().equals("#110233") && changed.getLast() == 0xFF110233, "Replacing a selected digit updates exactly that channel");
        field.setCursorPosition(field.getValue().length());
        field.setHighlightPos(0);
        field.insertText("#80112233");
        Object bounds = get(picker, "bounds");
        picker.mouseClicked(coordinate(bounds, "hueX") + 2, coordinate(bounds, "hueY") + 10, 0);
        picker.mouseReleased(0, 0, 0);
        check(editor(picker) == null && (changed.getLast() >>> 24) == 0x80, "Hue controls remain usable and preserve typed opacity after inline editing");

        picker = picker(0xFF334455, new ArrayList<>(), new AtomicInteger(), new AtomicInteger());
        var texture = new ColorPickerModal.TextureLayout(new ColorPickerModal.Region(2, 1, 186, 11),
                new ColorPickerModal.Region(14, 30, 100, 100), new ColorPickerModal.Region(143, 30, 14, 100),
                new ColorPickerModal.Region(14, 134, 20, 13), new ColorPickerModal.Region(36, 134, 76, 13),
                new ColorPickerModal.Region(143, 133, 14, 15), new ColorPickerModal.Region(108, 163, 47, 12),
                new ColorPickerModal.Region(169, 163, 14, 12));
        var constructor = get(picker, "bounds").getClass().getDeclaredConstructor(int.class, int.class, int.class,
                int.class, int.class, boolean.class, ColorPickerModal.TextureLayout.class);
        constructor.setAccessible(true);
        set(picker, "bounds", constructor.newInstance(0, 0, 190, 177, 100, false, texture));
        set(picker, "pointerScale", 0.5F);
        set(picker, "pointerLeft", 17);
        set(picker, "pointerTop", 29);
        clickHex(picker);
        check(editor(picker) != null && editor(picker).isOpen(), "Scaled picker coordinates still focus the inline hex field");
        type(picker, "#abcdef");
        double buttonX = (texture.acceptButton().x() + 2) * 0.5 + 17;
        double buttonY = (texture.acceptButton().y() + 2) * 0.5 + 29;
        picker.mouseClicked(buttonX, buttonY, 0);
        check(editor(picker) == null && !picker.isOpen(), "The textured Accept button commits inline input at the same scale");
        picker = picker(0xFF334455, new ArrayList<>(), new AtomicInteger(), new AtomicInteger());
        clickHex(picker);
        picker.cancel();
        check(editor(picker) == null && !picker.isOpen(), "Closing the picker clears its inline editor");

        var completions = new AtomicInteger();
        var inline = new InlineTextEditor(FONT, Component.literal("Text"), "hello", 20, value -> completions.incrementAndGet(), null);
        inline.setBounds(0, 0, 80, 1);
        check(!inline.mouseClicked(100, 100, 0) && !inline.isOpen() && completions.get() == 1,
                "Unvalidated inline editors retain their existing outside-click behaviour");
        System.out.println("Colour picker hex checks passed: " + checks);
    }

    private static ColorPickerModal picker(int color, ArrayList<Integer> changed, AtomicInteger accepted, AtomicInteger cancelled) throws Exception{
        var picker = new ColorPickerModal(color, changed::add, accepted::incrementAndGet, cancelled::incrementAndGet);
        var layout = ColorPickerModal.class.getDeclaredMethod("layout", int.class, int.class);
        layout.setAccessible(true);
        set(picker, "bounds", layout.invoke(null, 640, 480));
        set(picker, "inputFont", FONT);
        return picker;
    }

    private static void clickHex(ColorPickerModal picker) throws Exception{
        Object bounds = get(picker, "bounds");
        float scale = (float)get(picker, "pointerScale");
        double x = (coordinate(bounds, "hexX") + 3) * scale + (int)get(picker, "pointerLeft");
        double y = (coordinate(bounds, "hexY") + 3) * scale + (int)get(picker, "pointerTop");
        picker.mouseClicked(x, y, 0);
    }

    private static void type(ColorPickerModal picker, String text){ for(char point : text.toCharArray()) picker.charTyped(point, 0); }
    private static InlineTextEditor editor(ColorPickerModal picker) throws Exception{ return (InlineTextEditor)get(picker, "hexEditor"); }
    private static EditBox field(InlineTextEditor editor) throws Exception{ return (EditBox)get(editor, "field"); }
    private static int coordinate(Object bounds, String name) throws Exception{
        var method = bounds.getClass().getDeclaredMethod(name);
        method.setAccessible(true);
        return (int)method.invoke(bounds);
    }
    private static Object get(Object object, String name) throws Exception{
        var field = object.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(object);
    }
    private static void set(Object object, String name, Object value) throws Exception{
        var field = object.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(object, value);
    }
    private static Font font(){
        var set = new FontSet(null, ResourceLocation.parse("hex_checks:font")){
            @Override public GlyphInfo getGlyphInfo(int point, boolean filter){ return (GlyphInfo.SpaceGlyphInfo)() -> 5.375F; }
        };
        return new Font(ignored -> set, false);
    }
    private static void check(boolean value, String message){ if(!value) throw new AssertionError(message); checks++; }
}
