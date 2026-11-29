package com.rieno.gadgetsandgizmos.lib.control;

import com.rieno.gadgetsandgizmos.lib.kinetics.KineticStressCapacity;

// Check loop timing and total SU without starting Minecraft
public final class ServoLoopChecks{
    private static int checks;

    // Exercise the state transitions that enable and stop generated capacity
    public static void main(String[] args){
        for(int period : new int[]{1, 2, 7, 32, 97}){
            var loop = new AlternatingValueLoop(4);
            for(int tick = 0; tick <= period * 4; tick++){
                double angle = (tick / period) % 2 == 0 ? 12.5D : -73.25D;
                check(loop.observe(tick, angle) == (tick == period * 4), "Detect arbitrary angles and periods");
            }
            for(int tick = period * 4 + 1; tick <= period * 5; tick++) loop.observe(tick, 12.5D);
            check(!loop.observe(period * 5 + 1, 12.5D), "Expire a stopped loop");
        }

        var loop = new AlternatingValueLoop(4);
        for(int tick = 0; tick < 100; tick++) check(!loop.observe(tick, 42), "Constant assignments cannot form a loop");
        loop.clear();
        for(int tick = 0; tick < 5; tick++) loop.observe(tick, tick % 2);
        check(loop.observe(4, 0), "Repeated same-tick sampling preserves an active loop");
        check(!loop.observe(4, 1), "Same-tick writes cannot create transitions");

        loop.clear();
        for(int tick = 0; tick <= 20; tick++){
            boolean active = loop.observe(tick, tick % 10 < 3 ? -22 : 61);
            check(active == (tick == 20), "Allow consistent unequal endpoint dwell periods");
        }
        check(!loop.observe(21, 90), "A third angle invalidates the pair");

        loop.clear();
        for(int tick = 0; tick < 5; tick++) loop.observe(tick, tick % 2);
        check(!loop.observe(6, 1), "An unloaded or unsampled tick resets progress");
        check(!loop.observe(1, 0), "Time rollback resets progress");
        check(!loop.observe(2, Double.NaN), "Nonfinite angles reset progress");
        check(!loop.observe(3, Double.POSITIVE_INFINITY), "Infinite angles reset progress");
        loop.clear();
        for(int tick = 0; tick <= 8; tick++) loop.observe(tick, (tick / 2) % 2);
        check(!loop.observe(9, 1), "An early transition invalidates the timing");

        var otherFace = new AlternatingValueLoop(4);
        for(int tick = 0; tick < 5; tick++) otherFace.observe(tick, tick % 2 == 0 ? -360 : 360);
        loop.clear();
        check(otherFace.observe(5, 360), "Each face owns independent progress");

        var tolerant = new AlternatingValueLoop(4, 0.5D, 2L);
        long tick = 0;
        boolean active = false;
        int[] periods = {10, 11, 9, 10, 11, 10};
        for(int idx = 0; idx < periods.length; idx++){
            double angle = (idx % 2 == 0 ? 45.0D : -45.0D) + (idx % 3) * 0.1D;
            for(int step = 0; step < periods[idx]; step++, tick++) active = tolerant.observe(tick, angle);
        }
        check(active, "Tolerate small angle noise and a wandering period");
        for(int step = 0; step < 20; step++, tick++) tolerant.observe(tick, 45.0D);
        check(!tolerant.observe(tick, 45.0D), "A tolerant loop still expires once it stops");

        for(float rpm : new float[]{-256, -32, -1, 1, 32, 256}){
            float base = KineticStressCapacity.forTotal(32768, rpm);
            check(base * Math.abs(rpm) == 32768, "Capacity stays at 32k SU in both directions");
            check(KineticStressCapacity.forTotal(8192, rpm) * Math.abs(rpm) == 8192, "Custom output uses total SU");
        }
        for(float rpm : new float[]{0, Float.NaN, Float.POSITIVE_INFINITY}){
            check(KineticStressCapacity.forTotal(32768, rpm) == 0, "Invalid speed provides no capacity");
        }
        for(float su : new float[]{0, -1, Float.NaN, Float.POSITIVE_INFINITY}){
            check(KineticStressCapacity.forTotal(su, 32) == 0, "Disabled or invalid output provides no capacity");
        }
        System.out.println("Servo loop checks passed: " + checks + " assertions");
    }

    // Report the failed behavioural requirement
    private static void check(boolean condition, String message){
        checks++;
        if(!condition) throw new AssertionError(message);
    }
}
