package com.rieno.gadgetsandgizmos.lib.control;

import com.rieno.gadgetsandgizmos.lib.color.ColorRamp;

import java.util.ArrayList;
import java.util.List;

// Fit resource labels and native widget bars into a single or connected half-height display
public final class ComputeMonitorLayout{
    public static final int PIXELS_PER_BLOCK = 192;
    public static final int BORDER = 24;
    public static final int HEIGHT = PIXELS_PER_BLOCK / 2 - 2 * BORDER;
    private static final ColorRamp USAGE = new ColorRamp(List.of(0xFF44E060, 0xFFB8DE40, 0xFFFFD740, 0xFFFFA020, 0xFFFF3838));
    private ComputeMonitorLayout(){}

    public static int width(int columns){ return Math.max(1, columns) * PIXELS_PER_BLOCK - 2 * BORDER; }

    public static int usageColor(double amount){
        double value = Double.isFinite(amount) ? Math.clamp(amount, 0, 1) : 0;
        return USAGE.sample(Math.floor(value * 20) / 20);
    }

    public record Bar(double x, double y, double width, double height){}
    public record Gauge(Bar bar, double labelX, double labelY, double labelWidth, boolean vertical){}

    public static List<Gauge> gauges(int columns, int count){
        return gauges(columns, count, width(columns), HEIGHT);
    }

    public static List<Gauge> gauges(int columns, int count, int canvasWidth, int canvasHeight){
        if(count < 1) return List.of();
        var result = new ArrayList<Gauge>();
        double width = canvasWidth;
        double top = 12, available = Math.max(24, canvasHeight - top);
        for(int index = 0; index < count; index++){
            if(columns <= 1){
                double row = available / count;
                double height = Math.min(10, row - 3);
                result.add(new Gauge(new Bar(72, top + index * row + (row - height) / 2, width - 72, height),
                        0, top + index * row + (row - 8) / 2, 68, false));
            }else{
                double cell = width / count;
                result.add(new Gauge(new Bar(index * cell + 2, top, 8, available),
                        index * cell + 16, top + (available - 8) / 2, cell - 20, true));
            }
        }
        return List.copyOf(result);
    }
}
