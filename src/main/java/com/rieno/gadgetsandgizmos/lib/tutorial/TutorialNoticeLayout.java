package com.rieno.gadgetsandgizmos.lib.tutorial;

import java.util.function.IntUnaryOperator;

// Fit every wrapped line and the acknowledgement row inside the available GUI, including oversized GUI scales.
public record TutorialNoticeLayout(int width, int height, int lines, float scale, int x, int y){
    public static TutorialNoticeLayout fit(int viewportWidth, int viewportHeight, int titleWidth, IntUnaryOperator wrappedLines){
        if(viewportWidth < 1 || viewportHeight < 1) throw new IllegalArgumentException("A notice needs a visible viewport");
        int width = Math.max(titleWidth + 28, Math.max(280, Math.min(520, viewportWidth - 12)));
        int lines = Math.max(1, wrappedLines.applyAsInt(width - 20)), height = 70 + lines*10;
        float scale = (float)Math.min(1, Math.min(Math.max(1, viewportWidth - 8)/(double)width, Math.max(1, viewportHeight - 8)/(double)height));
        return new TutorialNoticeLayout(width, height, lines, scale,
                Math.round((viewportWidth/scale - width)/2), Math.round((viewportHeight/scale - height)/2));
    }
}
