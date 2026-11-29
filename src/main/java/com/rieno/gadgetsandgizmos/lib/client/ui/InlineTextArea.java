package com.rieno.gadgetsandgizmos.lib.client.ui;

/*--------------------------------------------------------##---------------------------------------------------------

=======================================================================================================================
                                                        IMPORTS
=======================================================================================================================

------------------------------------------------------------##-----------------------------------------------------*/

import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import org.lwjgl.glfw.GLFW;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

// Edit wrapped multi-line text in place, drawn with the host's own font, color and line spacing so editing looks like
// the finished text. Enter adds a line; Escape or a click outside finishes.
public final class InlineTextArea{

    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                        CONSTANTS
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    // One wrapped line as a character range of the full text
    public record Line(int start, int end){}
    private final Font font;
    private final Consumer<String> changed;
    private final Runnable finished;
    private final StringBuilder text;
    private final int maximumLength;
    private int x, y, width, lineHeight = 10, visibleLines = 1, color = 0xFFFFFFFF, selectionColor = 0x803B6EA8;
    private int cursor, anchor, scroll;
    private boolean open = true, dragging;

    public InlineTextArea(Font font, String initial, int maximumLength, Consumer<String> changed, Runnable finished){
        this.font = font;
        this.text = new StringBuilder(initial == null ? "" : initial);
        this.maximumLength = Math.max(1, maximumLength);
        this.changed = changed == null ? val -> {} : changed;
        this.finished = finished == null ? () -> {} : finished;
        cursor = anchor = text.length();
    }

    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                        FUNCTIONS
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    // Word-wrap text at a pixel width; explicit line breaks are kept and long words are split
    public static List<Line> wrap(Font font, String text, int width){
        var res = new ArrayList<Line>();
        int limit = Math.max(8, width), start = 0;
        while(start <= text.length()){
            int lineEnd = text.indexOf('\n', start);
            if(lineEnd < 0) lineEnd = text.length();
            int pos = start;
            while(true){
                int end = pos, lastSpace = -1;
                while(end < lineEnd && font.width(text.substring(pos, end + 1)) <= limit){
                    if(text.charAt(end) == ' ') lastSpace = end;
                    end++;
                }
                if(end >= lineEnd){ res.add(new Line(pos, lineEnd)); break; }
                int split = lastSpace > pos ? lastSpace : Math.max(pos + 1, end);
                res.add(new Line(pos, split));
                pos = lastSpace > pos ? split + 1 : split;
            }
            start = lineEnd + 1;
            if(lineEnd == text.length()) break;
        }
        return res;
    }
    public static List<String> wrapText(Font font, String text, int width){
        return wrap(font, text, width).stream().map(line -> text.substring(line.start(), line.end())).toList();
    }

    // Place the editor exactly over the host's text block
    public void setBounds(int x, int y, int width, int lineHeight, int visibleLines){
        this.x = x; this.y = y; this.width = Math.max(8, width);
        this.lineHeight = Math.max(font.lineHeight, lineHeight); this.visibleLines = Math.max(1, visibleLines);
        keepCursorVisible();
    }
    public void setColors(int color, int selectionColor){ this.color = color; this.selectionColor = selectionColor; }
    public boolean isOpen(){ return open; }
    public String value(){ return text.toString(); }
    public boolean contains(double mx, double my){ return mx >= x && mx < x + width && my >= y && my < y + visibleLines*lineHeight; }
    public int scroll(){ return scroll; }

    public void render(GuiGraphics graphics){
        if(!open) return;
        var lines = wrap(font, value(), width);
        int from = Math.min(cursor, anchor), to = Math.max(cursor, anchor);
        for(int row = 0; row < visibleLines && scroll + row < lines.size(); row++){
            var line = lines.get(scroll + row);
            int top = y + row*lineHeight;
            int selStart = Math.max(from, line.start()), selEnd = Math.min(to, line.end());
            if(selStart < selEnd){
                int left = x + font.width(text.substring(line.start(), selStart)), right = x + font.width(text.substring(line.start(), selEnd));
                graphics.fill(left, top - 1, right, top + font.lineHeight, selectionColor);
            }
            graphics.drawString(font, text.substring(line.start(), line.end()), x, top, color, false);
        }
        if((Util.getMillis()/500) % 2 == 0){
            int[] caret = position(lines, cursor);
            int row = caret[0] - scroll;
            if(row >= 0 && row < visibleLines){
                int cx = x + caret[1], cy = y + row*lineHeight;
                graphics.fill(cx, cy - 1, cx + 1, cy + font.lineHeight, color);
            }
        }
    }

    // A click outside finishes editing and is left for the owner
    public boolean mouseClicked(double mx, double my, int button){
        if(!open) return false;
        if(!contains(mx, my)){ finish(); return false; }
        if(button == GLFW.GLFW_MOUSE_BUTTON_LEFT){
            cursor = index(mx, my);
            if(!net.minecraft.client.gui.screens.Screen.hasShiftDown()) anchor = cursor;
            dragging = true;
        }
        return true;
    }
    public boolean mouseDragged(double mx, double my){
        if(!open || !dragging) return false;
        cursor = index(mx, my);
        keepCursorVisible();
        return true;
    }
    public void mouseReleased(){ dragging = false; }
    public boolean mouseScrolled(double amount){
        if(!open) return false;
        int lines = wrap(font, value(), width).size();
        scroll = Math.clamp(scroll - (int)Math.signum(amount), 0, Math.max(0, lines - visibleLines));
        return true;
    }

    public boolean keyPressed(int key, int modifiers){
        if(!open) return false;
        boolean shift = (modifiers & GLFW.GLFW_MOD_SHIFT) != 0, control = (modifiers & GLFW.GLFW_MOD_CONTROL) != 0;
        var lines = wrap(font, value(), width);
        switch(key){
            case GLFW.GLFW_KEY_ESCAPE -> { finish(); return true; }
            case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> insert("\n");
            case GLFW.GLFW_KEY_BACKSPACE -> { if(!deleteSelection() && cursor > 0){ text.deleteCharAt(cursor - 1); cursor--; anchor = cursor; edited(); } }
            case GLFW.GLFW_KEY_DELETE -> { if(!deleteSelection() && cursor < text.length()){ text.deleteCharAt(cursor); edited(); } }
            case GLFW.GLFW_KEY_LEFT -> move(Math.max(0, cursor - 1), shift);
            case GLFW.GLFW_KEY_RIGHT -> move(Math.min(text.length(), cursor + 1), shift);
            case GLFW.GLFW_KEY_UP, GLFW.GLFW_KEY_DOWN -> {
                int[] at = position(lines, cursor);
                int row = Math.clamp(at[0] + (key == GLFW.GLFW_KEY_UP ? -1 : 1), 0, lines.size() - 1);
                move(column(lines.get(row), at[1]), shift);
            }
            case GLFW.GLFW_KEY_HOME -> move(lines.get(position(lines, cursor)[0]).start(), shift);
            case GLFW.GLFW_KEY_END -> move(lines.get(position(lines, cursor)[0]).end(), shift);
            case GLFW.GLFW_KEY_A -> { if(control){ anchor = 0; cursor = text.length(); } }
            case GLFW.GLFW_KEY_C -> { if(control) Minecraft.getInstance().keyboardHandler.setClipboard(selected()); }
            case GLFW.GLFW_KEY_X -> { if(control){ Minecraft.getInstance().keyboardHandler.setClipboard(selected()); deleteSelection(); } }
            case GLFW.GLFW_KEY_V -> { if(control) insert(Minecraft.getInstance().keyboardHandler.getClipboard().replace("\r", "")); }
            default -> {}
        }
        keepCursorVisible();
        return true;
    }
    public boolean charTyped(char ch, int modifiers){
        if(!open) return false;
        if(ch >= ' ' && ch != 127) insert(String.valueOf(ch));
        keepCursorVisible();
        return true;
    }
    public void finish(){
        if(!open) return;
        open = false;
        finished.run();
    }

    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                        HELPERS
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    private void insert(String val){
        deleteSelection();
        int room = maximumLength - text.length();
        if(room <= 0) return;
        String add = val.length() > room ? val.substring(0, room) : val;
        text.insert(cursor, add);
        cursor += add.length(); anchor = cursor;
        edited();
    }
    private boolean deleteSelection(){
        if(cursor == anchor) return false;
        int from = Math.min(cursor, anchor), to = Math.max(cursor, anchor);
        text.delete(from, to);
        cursor = anchor = from;
        edited();
        return true;
    }
    private String selected(){ return text.substring(Math.min(cursor, anchor), Math.max(cursor, anchor)); }
    private void move(int next, boolean select){ cursor = next; if(!select) anchor = cursor; }
    private void edited(){ changed.accept(value()); }
    private void keepCursorVisible(){
        int row = position(wrap(font, value(), width), cursor)[0];
        if(row < scroll) scroll = row;
        if(row >= scroll + visibleLines) scroll = row - visibleLines + 1;
    }
    // Row and pixel column of a character index
    private int[] position(List<Line> lines, int index){
        for(int row = 0; row < lines.size(); row++){
            var line = lines.get(row);
            boolean next = row + 1 < lines.size() && lines.get(row + 1).start() <= index;
            if(index >= line.start() && index <= line.end() && !next) return new int[]{row, font.width(text.substring(line.start(), index))};
        }
        var last = lines.getLast();
        return new int[]{lines.size() - 1, font.width(text.substring(last.start(), last.end()))};
    }
    private int index(double mx, double my){
        var lines = wrap(font, value(), width);
        int row = Math.clamp((int)((my - y)/lineHeight) + scroll, 0, lines.size() - 1);
        return column(lines.get(row), (int)(mx - x));
    }
    private int column(Line line, int pixels){
        for(int idx = line.start(); idx < line.end(); idx++){
            int left = font.width(text.substring(line.start(), idx)), right = font.width(text.substring(line.start(), idx + 1));
            if(pixels < (left + right)/2) return idx;
        }
        return line.end();
    }
}
