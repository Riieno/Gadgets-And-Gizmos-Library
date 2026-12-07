package com.rieno.gadgetsandgizmos.lib.graph;

import com.rieno.gadgetsandgizmos.lib.color.ColorEffectPreset;
import net.minecraft.nbt.CompoundTag;

import java.lang.management.ManagementFactory;
import java.util.*;

public final class GradientGraphNodeChecks{
    private static int checks;
    private static volatile Object sink;

    public static void main(String[] args){
        for(int index = 0; index < 32; index++){
            var stops = new ArrayList<ColorEffectPreset.Stop>();
            int count = index % 2 == 0 ? 2 : 16;
            for(int stop = 0; stop < count; stop++) stops.add(new ColorEffectPreset.Stop(stop / (float)(count - 1), (stop * 0x123457 + index * 0x10203) & 0xFFFFFF));
            var data = new CompoundTag(); data.put(GradientGraphNode.PRESET, new ColorEffectPreset(ColorEffectPreset.Mode.GRADIENT, 0, stops, false).write());
            var compiled = GradientGraphNode.compile(data); var preset = GradientGraphNode.preset(data);
            Map<String, GraphValue> samples = new LinkedHashMap<>();
            for(int sample = 0; sample < 100; sample++) samples.put(Integer.toString(sample), GraphValue.number(0xFF000000 | preset.samplePosition(sample / 99f)));
            var gradient = GraphValue.map(samples);
            for(double value : new double[]{Double.NEGATIVE_INFINITY, -1, 0, .125, 12.5, 50, 99.99, 100, 101, Double.POSITIVE_INFINITY, Double.NaN}){
                float position = Double.isFinite(value) ? (float)(Math.clamp(value, 0, 100) / 100) : 0;
                int color = 0xFF000000 | preset.samplePosition(position);
                check(compiled.color(value) == color, "Compiled colors preserve clamping, non-finite inputs and interpolation");
                var expected = Map.of("color", GraphValue.number(color), "gradient", gradient);
                check(compiled.execute(value).equals(expected) && GradientGraphNode.execute(data, value).equals(expected), "Both APIs preserve the previous full output");
                check(compiled.gradient() == compiled.execute(value).get("gradient"), "All positions reuse the immutable hundred-sample map");
            }
            data.put(GradientGraphNode.PRESET, new ColorEffectPreset(ColorEffectPreset.Mode.GRADIENT, 0,
                    List.of(new ColorEffectPreset.Stop(0, 0x123456), new ColorEffectPreset.Stop(1, 0x123456)), false).write());
            check(compiled.gradient().equals(gradient), "Compiled presets are independent of later authored mutations");
            check(GradientGraphNode.compile(data).color(50) == 0xFF123456, "Recompilation picks up edited stops");
        }
        var empty = GradientGraphNode.compile(null);
        check(empty.gradient().equals(GradientGraphNode.compile(new CompoundTag()).gradient()), "Missing data preserves the default gradient");
        allocations();
        System.out.println("Compiled gradient checks passed: " + checks + " assertions");
    }

    private static void allocations(){
        var data = new CompoundTag(); var compiled = GradientGraphNode.compile(data);
        for(int iteration = 0; iteration < 100; iteration++){ sink = compiled.execute(iteration); sink = GradientGraphNode.execute(data, iteration); }
        if(!(ManagementFactory.getThreadMXBean() instanceof com.sun.management.ThreadMXBean bean) || !bean.isThreadAllocatedMemorySupported()) return;
        bean.setThreadAllocatedMemoryEnabled(true); long thread = Thread.currentThread().threadId(); long[] bytes = new long[2];
        for(int mode = 0; mode < 2; mode++){
            long before = bean.getThreadAllocatedBytes(thread);
            for(int iteration = 0; iteration < 1000; iteration++) sink = mode == 0 ? compiled.execute(iteration % 101) : GradientGraphNode.execute(data, iteration % 101);
            bytes[mode] = (bean.getThreadAllocatedBytes(thread) - before) / 1000;
        }
        check(bytes[0] * 20 < bytes[1], "Changing gradient positions avoids rebuilding all one hundred samples");
        System.out.println("Compiled gradient bytes/update: " + bytes[0] + " vs " + bytes[1]);
    }

    private static void check(boolean valid, String message){ if(!valid) throw new AssertionError(message); checks++; }
}
