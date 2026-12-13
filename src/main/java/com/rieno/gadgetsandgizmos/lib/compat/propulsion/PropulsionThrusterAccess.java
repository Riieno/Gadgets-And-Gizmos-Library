package com.rieno.gadgetsandgizmos.lib.compat.propulsion;

import com.rieno.gadgetsandgizmos.lib.control.NozzleControl;
import com.rieno.gadgetsandgizmos.lib.physics.SableLevelApi;
import com.rieno.gadgetsandgizmos.lib.util.ReflectionMethods;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3dc;
import org.joml.Vector3d;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;

// Bridge release and nightly Propulsion shapes without linking their implementation classes
public final class PropulsionThrusterAccess{
    public static final String RCS_NOZZLE_ADAPTER_PREFIX = "create_propulsion_rcs_nozzle_";
    private static final String ROOT = "dev.propulsionteam.propulsionsimulated.";
    private static final ClassValue<Fields> FIELDS = new ClassValue<>(){
        @Override protected Fields computeValue(Class<?> type){
            return new Fields(field(type, "width"), field(type, "overridePower"));
        }
    };
    private static final ClassValue<Map<String, List<Method>>> STATICS = new ClassValue<>(){
        @Override protected Map<String, List<Method>> computeValue(Class<?> type){
            Map<String, List<Method>> methods = new LinkedHashMap<>();
            for(String name : List.of("content.thruster.PropulsionCoreBehaviour", "content.thruster.ThrusterForceProvider",
                    "content.thruster.rcs_thruster.RcsOrientation", "content.thruster.rcs_thruster.RcsThrusterBlock")){
                try{
                    Class<?> owner = Class.forName(ROOT + name, false, type.getClassLoader());
                    for(Method method : owner.getDeclaredMethods()){
                        methods.computeIfAbsent(name + "#" + method.getName(), key -> new ArrayList<>()).add(method);
                    }
                }catch(ClassNotFoundException | LinkageError ignored){}
            }
            methods.replaceAll((key, value) -> List.copyOf(value));
            return Map.copyOf(methods);
        }
    };

    private PropulsionThrusterAccess(){}

    public static boolean isPropulsion(Object target){
        return target != null && target.getClass().getName().startsWith(ROOT);
    }

    public static Object controller(Object target){
        if(!isPropulsion(target)) return target;
        Object controller = call(target, "getControllerBE");
        return controller == null ? target : controller;
    }

    // Return the multiplier between native telemetry and the force applied to Sable
    public static double thrustUnits(Object target){
        if(!isPropulsion(target)) return 1;
        double units = number(call(target, "getThrustUnitsPerPn"), Double.NaN);
        if(!Double.isFinite(units)) units = number(call(target, "getThrustUnitsPerKn"), 1);
        return units > 0 && Double.isFinite(units) ? units : 1;
    }

    public static double currentThrust(Object target){
        return number(call(controller(target), "getCurrentThrust"), 0) / thrustUnits(target);
    }

    public static double maxVectorAngle(Object target){
        double angle = number(call(target, "getMaxVectorAngle"), 30);
        return Double.isFinite(angle) ? Math.clamp(angle, 0, 90) : 30;
    }

    public static float clampVectorAngle(Object target, double degrees){
        double limit = maxVectorAngle(target);
        return (float)(Double.isFinite(degrees) ? Math.clamp(degrees, -limit, limit) : 0);
    }

    public static float normalizedVectorAngle(Object target, double degrees){
        double limit = maxVectorAngle(target);
        return limit > 0 ? (float)(clampVectorAngle(target, degrees) / limit) : 0;
    }

    public static float vectorAngleDegrees(Object target, double coordinate){
        return (float)(signed(coordinate) * maxVectorAngle(target));
    }

    // Ask the native gimbal for its basis so vertical nozzle conventions follow the installed build
    public static Vec3 vectorDirection(Object target, Direction facing, double x, double y){
        Object nativeDirection = call(target, "thrustDirectionForCoordinates", (float)signed(x), (float)signed(y));
        if(nativeDirection instanceof Vector3dc vector) return new Vec3(vector.x(), vector.y(), vector.z());
        Vec3 axis = Vec3.atLowerCornerOf(facing.getNormal());
        Vec3 right = vectorRight(target, axis);
        Vec3 up = right.cross(axis).normalize();
        double angle = Math.toRadians(maxVectorAngle(target));
        Vec3 direction = axis.scale(Math.cos(angle)).subtract(right.scale(signed(x) * Math.sin(angle)))
                .subtract(up.scale(signed(y) * Math.sin(angle)));
        return direction.lengthSqr() > 1.0E-30D ? direction.normalize() : axis;
    }

    public static Vec3 vectorCoordinates(Object target, Direction facing, Vec3 force){
        Object coordinates = call(target, "coordinatesForThrustDirection", new Vector3d(force.x, force.y, force.z));
        if(coordinates != null){
            return new Vec3(signed(number(call(coordinates, "x"), 0)), signed(number(call(coordinates, "y"), 0)), 0);
        }
        Vec3 axis = Vec3.atLowerCornerOf(facing.getNormal());
        double scale = force.dot(axis) * Math.tan(Math.toRadians(maxVectorAngle(target)));
        if(scale <= 1.0E-12D) return Vec3.ZERO;
        Vec3 right = vectorRight(target, axis);
        Vec3 up = right.cross(axis).normalize();
        return new Vec3(signed(-force.dot(right) / scale), signed(-force.dot(up) / scale), 0);
    }

    private static Vec3 vectorRight(Object target, Vec3 axis){
        Object right = call(target, "gimbalRight", new Vector3d(axis.x, axis.y, axis.z));
        if(right == null) right = call(target, "computeRight", new Vector3d(axis.x, axis.y, axis.z));
        Vec3 fallback = axis.cross(Math.abs(axis.y) > .999 ? new Vec3(0, 0, 1) : new Vec3(0, 1, 0)).normalize();
        return vector(right, fallback);
    }

    // Nightly reports fuel and multiblock capacity directly; release needs its original size model
    public static double maximumThrust(Object target){
        if(!isPropulsion(target)) return Double.NaN;
        target = controller(target);
        Object maximum = call(target, "getMaxThrustPn");
        if(maximum instanceof Number value) return positive(value.doubleValue() / thrustUnits(target));
        double limit = Math.max(number(call(target, "getRawThrustCap"), 0), number(call(target, "getBaseThrust"), 0));
        int width = (int)number(read(target, FIELDS.get(target.getClass()).width()), 1);
        if(width > 1 && !Boolean.TRUE.equals(call(target, "isCreative"))){
            String name = target.getClass().getName().contains(".ion_thruster.")
                    ? "getIonMultiblockThrustMultiplier" : "getMultiblockThrustMultiplier";
            limit *= width * width * width * number(invoke(null, ReflectionMethods.find(target.getClass(), name, int.class), width), 1);
        }
        return positive(limit);
    }

    // Follow the native force point, including a working vector core's centre of mass
    public static Vec3 forcePosition(BlockEntity target, Vec3 fallback){
        if(!isPropulsion(target)) return fallback;
        Object core = staticCall(target, "content.thruster.PropulsionCoreBehaviour", "isActive", target);
        if(Boolean.TRUE.equals(core)){
            var subLevel = SableLevelApi.containing(target);
            if(subLevel instanceof ServerSubLevel server){
                var center = server.getMassTracker().getCenterOfMass();
                if(center != null) return vector(center, fallback);
            }
        }
        Object sample = staticCall(target, "content.thruster.ThrusterForceProvider", "unitSample", target);
        return sample == null ? fallback : vector(call(sample, "pointLocal"), fallback);
    }

    // Resolve renamed settings by capability while retaining release configuration values
    public static double oxidizerEfficiency(Object target, int width){
        if(!isPropulsion(target) || width < 2 || width > 3) return 1;
        try{
            Class<?> config = Class.forName(ROOT + "PropulsionConfig", false, target.getClass().getClassLoader());
            String prefix = "MULTIBLOCK_" + width + "X_OXIDIZER_";
            Object value = read(null, field(config, prefix + "COST_MULTIPLIER"));
            if(value == null) value = read(null, field(config, prefix + "EFFICIENCY"));
            return number(call(value, "get"), 1);
        }catch(ClassNotFoundException | LinkageError ignored){ return 1; }
    }

    // Expose one handle for each native RCS nozzle; an absent nightly feature is an empty list
    public static List<NozzleControl> nozzles(BlockEntity target){
        if(!isPropulsion(target) || target.isRemoved() || !target.getClass().getName().endsWith(".rcs_thruster.RcsThrusterBlockEntity")) return List.of();
        Fields fields = FIELDS.get(target.getClass());
        if(!(read(target, fields.overrides()) instanceof float[] overrides)) return List.of();
        boolean single = Boolean.TRUE.equals(call(target, "isSingle"));
        List<NozzleControl> res = new ArrayList<>();
        for(int idx = 0; idx < (single ? 1 : 4) && idx < overrides.length; idx++) res.add(new RcsNozzle(target, idx, single, overrides[idx]));
        return List.copyOf(res);
    }

    private record RcsNozzle(BlockEntity target, int index, boolean single, float original) implements NozzleControl{
        @Override public String id(){ return RCS_NOZZLE_ADAPTER_PREFIX + index; }
        @Override public Vec3 forceDirection(){
            Object exhaust = staticCall(target, "content.thruster.rcs_thruster.RcsOrientation", "exhaust", single, index);
            Object normal = staticCall(target, "content.thruster.rcs_thruster.RcsThrusterBlock", "normal", target.getBlockState());
            Object direction = staticCall(target, "content.thruster.rcs_thruster.RcsOrientation", "direction", exhaust, normal);
            return direction instanceof Direction facing ? Vec3.atLowerCornerOf(facing.getNormal()).scale(-1) : Vec3.ZERO;
        }
        @Override public Vec3 forcePosition(){
            Object nozzle = staticCall(target, "content.thruster.rcs_thruster.RcsOrientation", "nozzle", single, index);
            Object normal = staticCall(target, "content.thruster.rcs_thruster.RcsThrusterBlock", "normal", target.getBlockState());
            Object point = staticCall(target, "content.thruster.rcs_thruster.RcsOrientation", "point", nozzle, normal);
            Vec3 fallback = vector(point, new Vec3(.5, .5, .5)).add(Vec3.atLowerCornerOf(target.getBlockPos()));
            return PropulsionThrusterAccess.forcePosition(target, fallback);
        }
        @Override public double maximumThrust(){ return positive(number(call(target, "thrust"), 0)); }
        @Override public double currentThrust(){ return positive(number(call(target, "nozzleThrust", index), 0)); }
        @Override public boolean active(){ return Boolean.TRUE.equals(call(target, "isFiring", index)); }
        @Override public void apply(double throttle){
            if(!available()) return;
            call(target, "setNozzleOverride", index, (float)(Double.isFinite(throttle) ? Math.clamp(throttle, 0, 1) : 0));
        }
        @Override public void restore(){
            if(!available()) return;
            if(read(target, FIELDS.get(target.getClass()).overrides()) instanceof float[] overrides && index < overrides.length){
                call(target, "setNozzleOverride", index, original);
            }
        }
        private boolean available(){ return !target.isRemoved() && target.getLevel() != null && !target.getLevel().isClientSide; }
    }

    static Object call(Object target, String name, Object... args){
        return target == null ? null : invoke(target, ReflectionMethods.find(target.getClass(), name, args.length), args);
    }

    private static Object staticCall(Object target, String type, String name, Object... args){
        for(Method method : STATICS.get(target.getClass()).getOrDefault(type + "#" + name, List.of())){
            if(method.getParameterCount() != args.length) continue;
            Class<?>[] types = method.getParameterTypes();
            boolean matches = true;
            for(int idx = 0; idx < args.length; idx++){
                if(args[idx] == null || !types[idx].isPrimitive() && !types[idx].isInstance(args[idx])) matches = false;
            }
            if(matches) return invoke(null, method, args);
        }
        return null;
    }

    private static Object invoke(Object target, Method method, Object... args){
        if(method == null) return null;
        try{ return method.invoke(target, args); }
        catch(ReflectiveOperationException | IllegalArgumentException ignored){ return null; }
    }

    private static Field field(Class<?> type, String name){
        for(Class<?> owner = type; owner != null; owner = owner.getSuperclass()){
            try{
                Field field = owner.getDeclaredField(name);
                if(field.trySetAccessible()) return field;
            }catch(NoSuchFieldException | SecurityException ignored){}
        }
        return null;
    }

    private static Object read(Object target, Field field){
        try{ return field == null ? null : field.get(target); }
        catch(IllegalAccessException ignored){ return null; }
    }

    private static Vec3 vector(Object value, Vec3 fallback){
        return value instanceof Vector3dc vec && Double.isFinite(vec.x()) && Double.isFinite(vec.y()) && Double.isFinite(vec.z())
                ? new Vec3(vec.x(), vec.y(), vec.z()) : fallback;
    }
    private static double number(Object value, double fallback){ return value instanceof Number num ? num.doubleValue() : fallback; }
    private static double positive(double value){ return Double.isFinite(value) ? Math.max(0, value) : 0; }
    private static double signed(double value){ return Double.isFinite(value) ? Math.clamp(value, -1, 1) : 0; }
    private record Fields(Field width, Field overrides){}
}
