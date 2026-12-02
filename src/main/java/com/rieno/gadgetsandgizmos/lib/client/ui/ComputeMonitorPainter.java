package com.rieno.gadgetsandgizmos.lib.client.ui;

import com.rieno.gadgetsandgizmos.lib.control.ComputeMonitorLayout;
import com.rieno.gadgetsandgizmos.lib.control.ComputeMonitorSnapshot;
import com.rieno.gadgetsandgizmos.lib.display.HudStyleCatalog;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;

// Paint the same resource monitor on decorative slabs and controller-selected native displays
public final class ComputeMonitorPainter{
    private ComputeMonitorPainter(){}
    public static void draw(HudWidgetRenderer.Canvas canvas, Font font, ComputeMonitorSnapshot snapshot, int columns, int width, int height){
        canvas.text(Component.literal("COMPUTE / " + snapshot.modules()), 0, 0, .8F, 0xFFB7D9DE);
        if(snapshot.metrics().isEmpty()){
            canvas.text(Component.literal(snapshot.active() ? "No upgrades installed" : "Overclocking inactive"), 0, Math.min(25, height - 8), .8F, 0xFF9DB0B7);
            return;
        }
        var gauges = ComputeMonitorLayout.gauges(columns, snapshot.metrics().size(), width, height);
        for(int index = 0; index < gauges.size(); index++){
            var gauge = gauges.get(index);
            var metric = snapshot.metrics().get(index);
            double percentage = metric.percent() / 100D;
            int color = ComputeMonitorLayout.usageColor(percentage);
            int highlight = ComputeMonitorLayout.usageColor(Math.min(1, percentage + .10));
            var palette = new HudControlRenderer.Palette(0, color, highlight, 0xA02B3D48, 0, 0, 2, 1);
            var bar = gauge.bar();
            HudControlRenderer.progress(canvas, new HudControlRenderer.Rect(bar.x(), bar.y(), bar.width(), bar.height()),
                    palette, HudStyleCatalog.ProgressStyle.GRADIENT_ROUNDED, metric.fill(), gauge.vertical());
            String percent = metric.percent() == 0 && metric.used() > 0 && metric.capacity() > 0
                    ? String.format(java.util.Locale.ROOT, "%.2f", metric.used() * 100D / metric.capacity()) : String.valueOf(metric.percent());
            String label = metric.resource() == ComputeMonitorSnapshot.Resource.TEMPERATURE
                    ? String.format(java.util.Locale.ROOT, "TEMP: %.1f C", metric.used() / 100D)
                    : metric.resource().name() + ": " + percent + "%";
            if(metric.resource() == ComputeMonitorSnapshot.Resource.CPU || metric.resource() == ComputeMonitorSnapshot.Resource.RAM){
                if(metric.effectiveCapacity() > metric.capacity() && metric.capacity() > 0)
                    label = metric.resource().name() + ": " + percent + "% / " + metric.limitPercent() + "%";
            }
            float labelScale = (float)Math.min(.85D, gauge.labelWidth() / Math.max(1, font.width(label)));
            canvas.text(Component.literal(label), gauge.labelX(), gauge.labelY(), labelScale, color);
        }
    }
}
