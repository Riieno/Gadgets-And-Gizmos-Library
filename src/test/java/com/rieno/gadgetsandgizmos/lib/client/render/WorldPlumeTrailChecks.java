package com.rieno.gadgetsandgizmos.lib.client.render;

import net.minecraft.world.phys.Vec3;

// Verify detached exhaust, bounded histories, response timing and collision retirement.
public final class WorldPlumeTrailChecks{
    private static final Vec3 FORWARD = new Vec3(0, 0, 1);
    private static int assertions;

    public static void main(String[] args){
        response();
        detachedParticles();
        interpolatedRelease();
        frameIndependent();
        collision();
        boundedLifetime();
        correctedClock();
        longFrame();
        System.out.println("World plume checks passed: " + assertions);
    }

    private static void response(){
        WorldPlumeTrail<String> trail = new WorldPlumeTrail<>();
        update(trail, 0, Vec3.ZERO, FORWARD, 1, "hot");
        update(trail, 1, Vec3.ZERO, FORWARD, 1, "hot");
        check(trail.power() > .5 && trail.power() < .8, "Power rises quickly without stepping to full");
        update(trail, 2, Vec3.ZERO, FORWARD, 1, "hot");
        float running = trail.power();
        update(trail, 3, Vec3.ZERO, FORWARD, 0, "hot");
        check(trail.power() > running * .8 && trail.power() < running, "Throttle cut decays slowly");
        check(!trail.particles(3).isEmpty(), "Released exhaust survives the throttle cut");
        for(int tick = 4; tick <= 60; tick++) update(trail, tick, Vec3.ZERO, FORWARD, 0, "hot");
        check(trail.finished(), "Stopped emitters eventually release their history");
    }

    private static void detachedParticles(){
        WorldPlumeTrail<String> trail = new WorldPlumeTrail<>();
        for(int tick = 0; tick <= 20; tick++) update(trail, tick, Vec3.ZERO, FORWARD, 1, "red");
        update(trail, 21, new Vec3(10, 0, 0), new Vec3(1, 0, 0), 1, "blue");
        var old = trail.particles(21).stream().filter(p -> p.age() == 4).findFirst().orElseThrow();
        near(old.position().x, 0, "Moving the nozzle does not move old particles sideways");
        near(old.position().z, 4, "Old particles continue along their original velocity");
        check(old.appearance().equals("red"), "Old particles keep their released appearance");
        update(trail, 22, new Vec3(20, 0, 0), new Vec3(1, 0, 0), 1, "blue");
        var fresh = trail.particles(22).stream().filter(p -> p.age() == 1).findFirst().orElseThrow();
        near(fresh.position().x, 11, "New exhaust starts at its release position and then detaches");
        check(fresh.appearance().equals("blue"), "New appearance affects only new emissions");
    }

    private static void interpolatedRelease(){
        WorldPlumeTrail<String> trail = new WorldPlumeTrail<>();
        update(trail, 0, Vec3.ZERO, FORWARD, 1, "a");
        update(trail, 2, new Vec3(20, 0, 0), FORWARD, 1, "a");
        var middle = trail.particles(2).stream().filter(p -> p.age() == 1).findFirst().orElseThrow();
        near(middle.position().x, 10, "Missing frames interpolate the release position");
        near(middle.position().z, 1, "Interpolated emissions retain world velocity");
    }

    private static void frameIndependent(){
        WorldPlumeTrail<String> coarse = new WorldPlumeTrail<>();
        WorldPlumeTrail<String> fine = new WorldPlumeTrail<>();
        for(int tick = 0; tick <= 30; tick++) update(coarse, tick, new Vec3(tick * .2, 0, 0), FORWARD, 1, "a");
        for(int frame = 0; frame <= 300; frame++){
            double time = frame / 10.0;
            update(fine, time, new Vec3(time * .2, 0, 0), FORWARD, 1, "a");
        }
        near(coarse.power(), fine.power(), "Response is independent of frame rate");
        var first = coarse.particles(30);
        var second = fine.particles(30);
        check(first.size() == second.size(), "Frame rate does not change emission count");
        for(int idx = 0; idx < first.size(); idx++){
            near(first.get(idx).position().distanceTo(second.get(idx).position()), 0, "Frame rate does not move particles");
        }
    }

    private static void collision(){
        WorldPlumeTrail<String> trail = new WorldPlumeTrail<>();
        for(int tick = 0; tick <= 20; tick++){
            trail.update(tick, Vec3.ZERO, FORWARD, 1, 10, "a", (from, to) -> to.z >= 2);
        }
        check(!trail.particles(20).isEmpty(), "Particles remain before the wall");
        check(trail.particles(20).stream().allMatch(p -> p.position().z < 2), "Particles stop at solids");
    }

    private static void boundedLifetime(){
        WorldPlumeTrail<String> trail = new WorldPlumeTrail<>();
        for(int tick = 0; tick <= 200; tick++){
            update(trail, tick, Vec3.ZERO, FORWARD, 1, "a");
            check(trail.particles(tick).size() <= 10, "Particle history stays bounded");
        }
        update(trail, 201, new Vec3(1000, 0, 0), FORWARD, 1, "a");
        check(trail.particles(201).isEmpty(), "Teleports do not create a trail across the map");
    }

    private static void correctedClock(){
        WorldPlumeTrail<String> trail = new WorldPlumeTrail<>();
        for(int tick = 0; tick <= 30; tick++) update(trail, tick, Vec3.ZERO, FORWARD, 1, "a");
        var before = trail.particles(30);
        float power = trail.power();
        update(trail, 27.5, Vec3.ZERO, FORWARD, 1, "a");
        var after = trail.particles(27.5);
        near(trail.power(), power, "A server clock correction does not restart throttle response");
        check(after.size() == before.size(), "A clock correction retains all released particles");
        for(int idx = 0; idx < before.size(); idx++){
            near(after.get(idx).position().distanceTo(before.get(idx).position()), 0, "Clock correction keeps world positions");
            near(after.get(idx).progress(), before.get(idx).progress(), "Clock correction keeps lifetime progress");
        }
        update(trail, 28, Vec3.ZERO, FORWARD, 0, "a");
        check(trail.power() > power * .9, "Throttle still eases down after a correction");
        check(!trail.particles(28).isEmpty(), "Corrected exhaust continues moving");
    }

    private static void longFrame(){
        WorldPlumeTrail<String> trail = new WorldPlumeTrail<>();
        for(int tick = 0; tick <= 30; tick++) update(trail, tick, Vec3.ZERO, FORWARD, 1, "a");
        update(trail, 1000030, Vec3.ZERO, FORWARD, 1, "a");
        near(trail.power(), 1, "A long frame does not reset powered emitters");
        check(trail.particles(1000030).size() == 10, "Catch-up retains only a bounded surviving lifetime");
        update(trail, 1000100, Vec3.ZERO, FORWARD, 0, "a");
        check(trail.finished(), "An inactive emitter still expires during a long frame");
    }

    private static void update(WorldPlumeTrail<String> trail, double time, Vec3 origin, Vec3 direction, float power, String appearance){
        trail.update(time, origin, direction, power, 10, appearance, null);
    }

    private static void near(double actual, double expected, String message){
        check(Math.abs(actual - expected) < 1.0E-5, message + ": " + actual + " != " + expected);
    }

    private static void check(boolean success, String message){
        assertions++;
        if(!success) throw new AssertionError(message);
    }
}
