package com.rieno.gadgetsandgizmos.lib.compat.computercraft;

import com.rieno.gadgetsandgizmos.lib.script.ScriptTerminal;
import dan200.computercraft.core.terminal.Terminal;

// Copy native CC terminal cells and palette without modifying their size or colours.
public final class ComputerCraftTerminalColors{
    private ComputerCraftTerminalColors(){}
    public static ScriptTerminal snapshot(Terminal terminal){
        synchronized(terminal){
            ScriptTerminal base = ScriptTerminal.capture(new ScriptTerminal.Access(){
                @Override public int width(){ return terminal.getWidth(); }
                @Override public int height(){ return terminal.getHeight(); }
                @Override public String text(int row){ return terminal.getLine(row).toString(); }
                @Override public String foreground(int row){ return terminal.getTextColourLine(row).toString(); }
                @Override public String background(int row){ return terminal.getBackgroundColourLine(row).toString(); }
                @Override public int color(int idx){ return terminal.getPalette().getRenderColours(15 - idx); }
                @Override public int cursorX(){ return terminal.getCursorX(); }
                @Override public int cursorY(){ return terminal.getCursorY(); }
                @Override public boolean blink(){ return terminal.getCursorBlink(); }
                @Override public int cursorColor(){ return terminal.getTextColour(); }
            });
            return base;
        }
    }
}
