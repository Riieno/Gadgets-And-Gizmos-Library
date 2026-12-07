package com.rieno.gadgetsandgizmos.lib.script;

import java.util.function.IntUnaryOperator;
import java.util.function.IntToDoubleFunction;

// Measure real tab characters at shared tab stops without replacing the stored source
public final class ScriptTextLayout{
    public static final int TAB_COLUMNS = 4;
    private ScriptTextLayout(){}

    public static Line line(String text, IntUnaryOperator glyphWidth){
        return fractionalLine(text, point -> glyphWidth.applyAsInt(point));
    }

    // Retain glyph advances until the complete position is mapped to a pixel.
    public static Line fractionalLine(String text, IntToDoubleFunction glyphAdvance){
        float tabWidth = Math.max(1, (float)glyphAdvance.applyAsDouble(' ')) * TAB_COLUMNS;
        float[] positions = new float[text.length() + 1];
        int[] columns = new int[text.length() + 1];
        float x = 0;
        int column = 0;
        for(int idx = 0; idx < text.length();){
            int point = text.codePointAt(idx), count = Character.charCount(point);
            for(int part = 0; part < count; part++){ positions[idx + part] = x; columns[idx + part] = column; }
            x = point == '\t' ? (float)((Math.floor((x + (double)Math.ulp(x)) / tabWidth) + 1) * tabWidth)
                    : x + Math.max(0, (float)glyphAdvance.applyAsDouble(point));
            column = point == '\t' ? (column / TAB_COLUMNS + 1) * TAB_COLUMNS : column + 1;
            idx += count; positions[idx] = x; columns[idx] = column;
        }
        return new Line(text, positions, columns);
    }

    public static final class Line{
        private final String text;
        private final float[] positions;
        private final int[] columns;
        private Line(String text, float[] positions, int[] columns){ this.text = text; this.positions = positions; this.columns = columns; }
        public String text(){ return text; }
        public int width(){ return (int)Math.ceil(exactWidth()); }
        public int x(int offset){ return (int)Math.round(exactX(offset)); }
        public double exactWidth(){ return positions[text.length()]; }
        public double exactX(int offset){ return positions[Math.clamp(offset, 0, text.length())]; }
        public int column(int offset){ return columns[Math.clamp(offset, 0, text.length())]; }
        public int offset(int x){
            return offset((double)x);
        }
        public int offset(double x){
            for(int idx = 0; idx < text.length();){
                int next = idx + Character.charCount(text.codePointAt(idx));
                if(x < (positions[idx] + positions[next]) / 2.0) return idx;
                idx = next;
            }
            return text.length();
        }
    }
}
