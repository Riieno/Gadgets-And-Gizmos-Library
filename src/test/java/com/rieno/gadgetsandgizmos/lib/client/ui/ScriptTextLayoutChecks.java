package com.rieno.gadgetsandgizmos.lib.client.ui;

import com.mojang.blaze3d.font.GlyphInfo;
import com.rieno.gadgetsandgizmos.lib.script.ScriptTextLayout;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.font.FontSet;
import net.minecraft.resources.ResourceLocation;

import java.util.function.IntToDoubleFunction;

// Check native fractional font metrics and the editor's hit testing without opening a game window.
public final class ScriptTextLayoutChecks{
    private static int checks;
    private ScriptTextLayoutChecks(){}

    public static void main(String[] args) throws Exception{
        var integer = ScriptTextLayout.line("a\tb\t", point -> 6);
        check(integer.x(1) == 6 && integer.x(2) == 24 && integer.x(3) == 30 && integer.width() == 48,
                "Integer font metrics retain four-column tab stops");
        check(integer.column(2) == 4 && integer.column(4) == 8 && integer.text().equals("a\tb\t"),
                "Tab layout preserves source text and logical columns");

        Font mono = font(point -> 5.375);
        String wrap = "local bearing = peripheral.wrap(\"Servo Bearing North Linker Plane\")";
        checkLine(mono, wrap);
        checkLine(mono, "local bearing = peripheral.wrap(\"" + "Servo Bearing North Linker Plane ".repeat(80) + "\")");
        checkLine(font(point -> 5.4F), "x".repeat(8192));
        checkLine(font(point -> point == 'i' ? 2.25 : point == 'W' ? 8.75 : 4.125), "WiWi local wide = peripheral.wrap(\"WiWi\")");

        var layout = ScriptTextRenderer.layout(mono, wrap);
        int quote = wrap.lastIndexOf('"');
        check(layout.offset(layout.exactX(quote + 1)) == quote + 1, "Clicking after the closing quote resolves to that character boundary");
        check(layout.offset(layout.exactWidth()) == wrap.length(), "Clicking after the closing parenthesis resolves to the end of the line");
        check(mono.width("x") * wrap.length() - layout.width() > 20, "The fixture exposes cumulative per-character rounding");
        check(layout.width() == mono.width(wrap), "Editor scroll width rounds the complete line once");

        var tabs = ScriptTextRenderer.layout(mono, "    \tx\t\t");
        check(close(tabs.exactX(5), 43) && close(tabs.exactX(7), 64.5) && close(tabs.exactWidth(), 86),
                "Fractional tabs advance to the next stop even after exactly four spaces");
        check(tabs.column(5) == 8 && tabs.column(7) == 12 && tabs.column(8) == 16,
                "Fractional tab positioning retains logical columns");
        var unicode = ScriptTextRenderer.layout(mono, "a\uD83D\uDE00b");
        check(close(unicode.exactWidth(), 16.125) && unicode.column(4) == 3,
                "Supplementary code points use one glyph advance");
        for(double x = 0; x <= unicode.exactWidth(); x += 0.25){
            check(unicode.offset(x) != 2, "Mouse positions never split a surrogate pair");
        }
        check(ScriptTextRenderer.layout(mono, "").width() == 0 && ScriptTextRenderer.layout(mono, "").offset(100) == 0,
                "Empty lines retain a single valid caret position");
        checkEditorClicks(mono, wrap);
        checkEditorClicks(mono, "local bearing = peripheral.wrap(\"" + "Long Peripheral Name ".repeat(24) + "\")");
        checkEditorClicks(mono, "\tlocal bearing\t= peripheral.wrap(\"name\")");
        System.out.println("Script text layout checks passed: " + checks);
    }

    private static void checkLine(Font font, String source){
        var layout = ScriptTextRenderer.layout(font, source);
        for(int offset = 0; offset <= source.length(); offset++){
            double expected = font.getSplitter().stringWidth(source.substring(0, offset));
            check(close(layout.exactX(offset), expected), "Every caret position matches Minecraft's unrounded advance");
        }
        check(layout.width() == font.width(source), "Long-line scroll width matches the native font");
        for(int offset = 0; offset < source.length(); offset++){
            double left = layout.exactX(offset), right = layout.exactX(offset + 1), middle = (left + right) / 2;
            check(layout.offset(middle - 0.01) == offset && layout.offset(middle + 0.01) == offset + 1,
                    "Nearest-character hit tests use the same fractional glyph bounds");
        }
    }

    private static void checkEditorClicks(Font font, String source) throws Exception{
        var editor = new CodeEditor(font, ignored -> {});
        editor.bounds(0, 0, 1200, 240);
        editor.source(source);
        var position = CodeEditor.class.getDeclaredMethod("position", double.class, double.class);
        position.setAccessible(true);
        var horizontal = CodeEditor.class.getDeclaredField("horizontal");
        horizontal.setAccessible(true);
        var layout = ScriptTextRenderer.layout(font, source);
        for(int scroll : new int[]{0, 113}){
            horizontal.setInt(editor, scroll);
            for(int offset : new int[]{source.indexOf('"'), source.lastIndexOf('"'), source.lastIndexOf('"') + 1, source.length()}){
                if(layout.exactX(offset) < scroll) continue;
                double x = 32 + layout.exactX(offset) - scroll;
                check((int)position.invoke(editor, x, 8D) == offset,
                        "Editor clicks stay aligned at quotes and parentheses, including after horizontal scrolling");
            }
        }
        check(editor.source().equals(source), "Measuring and clicking never inserts spaces into the source");
    }

    private static Font font(IntToDoubleFunction advance){
        var set = new FontSet(null, ResourceLocation.parse("layout_checks:fractional")){
            @Override public GlyphInfo getGlyphInfo(int point, boolean filter){
                return (GlyphInfo.SpaceGlyphInfo)() -> (float)advance.applyAsDouble(point);
            }
        };
        return new Font(ignored -> set, false);
    }

    private static boolean close(double actual, double expected){ return Math.abs(actual - expected) < 0.00001; }
    private static void check(boolean value, String message){ if(!value) throw new AssertionError(message); checks++; }
}
