package com.rieno.gadgetsandgizmos.lib.compat.propulsion;

import com.rieno.gadgetsandgizmos.lib.control.IDirectControlReceiver;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.lang.reflect.Method;
import java.util.Map;

// Control installed Propulsion engines exclusively through their native peripheral methods
public final class PropulsionThrusterControl implements IDirectControlReceiver{
    private final BlockEntity target;
    private static final Map<BlockEntity, State> ORIGINALS = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());
    private static final ClassValue<Methods> METHODS = new ClassValue<>(){
        @Override protected Methods computeValue(Class<?> type){
            Method mode = method(type, "setControlMode", 1);
            Object peripheral = mode == null ? null : java.util.Arrays.stream(mode.getParameterTypes()[0].getEnumConstants())
                    .filter(value -> value.toString().equals("PERIPHERAL")).findFirst().orElse(null);
            Object normal = mode == null ? null : java.util.Arrays.stream(mode.getParameterTypes()[0].getEnumConstants())
                    .filter(value -> value.toString().equals("NORMAL")).findFirst().orElse(null);
            return new Methods(mode, peripheral, normal, method(type, "setDigitalInput", 1),
                    method(type, "setVectorCoordinates", 2), method(type, "getTargetVectorX", 0),
                    method(type, "getTargetVectorY", 0), method(type, "getCurrentVectorX", 0), method(type, "getCurrentVectorY", 0));
        }
    };

    private PropulsionThrusterControl(BlockEntity target){ this.target = target; }

    public static PropulsionThrusterControl of(Object target){
        if(!(target instanceof BlockEntity be) || !PropulsionThrusterAccess.isPropulsion(be)) return null;
        Object controller = PropulsionThrusterAccess.controller(be);
        if(controller instanceof BlockEntity owner) be = owner;
        Methods methods = METHODS.get(be.getClass());
        return methods.mode == null || methods.digital == null || methods.peripheral == null ? null : new PropulsionThrusterControl(be);
    }

    public static PropulsionThrusterControl vector(Object target){
        PropulsionThrusterControl control = of(target);
        return control != null && METHODS.get(control.target.getClass()).coordinates != null ? control : null;
    }

    public BlockEntity target(){ return target; }

    @Override public void applyDirectControllerSignal(String channel, float value){ setThrottle(value); }

    public void setThrottle(double value){
        remember();
        Methods methods = METHODS.get(target.getClass());
        invoke(methods.mode, target, methods.peripheral);
        invoke(methods.digital, target, (float)(Double.isFinite(value) ? Math.clamp(value, 0, 1) : 0));
    }

    public void release(){
        Methods methods = METHODS.get(target.getClass());
        State original = ORIGINALS.remove(target);
        invoke(methods.digital, target, original == null ? 0.0F : original.power);
        invoke(methods.mode, target, original == null ? methods.normal : original.mode);
    }

    public void setVectorAngles(double x, double y){
        Methods methods = METHODS.get(target.getClass());
        invoke(methods.coordinates, target, PropulsionThrusterAccess.normalizedVectorAngle(target, x),
                PropulsionThrusterAccess.normalizedVectorAngle(target, y));
    }

    private void remember(){
        ORIGINALS.computeIfAbsent(target, owner -> {
            Methods methods = METHODS.get(owner.getClass());
            Object[] modes = methods.mode.getParameterTypes()[0].getEnumConstants();
            int index = owner.getLevel() == null ? 0 : owner.saveWithoutMetadata(owner.getLevel().registryAccess()).getInt("ControlMode");
            Object power = invoke(method(owner.getClass(), "getPower", 0), owner);
            return new State(modes[Math.clamp(index, 0, modes.length - 1)], power instanceof Number number ? number.floatValue() : 0);
        });
    }

    public void clearVectorAngles(){ setVectorAngles(0, 0); }

    public Map<String, Object> getVectorAngles(){
        Methods methods = METHODS.get(target.getClass());
        return Map.of("targetX", degrees(methods.x), "targetY", degrees(methods.y),
                "currentX", degrees(methods.currentX), "currentY", degrees(methods.currentY), "override", false);
    }

    private double degrees(Method method){
        Object value = invoke(method, target);
        return value instanceof Number number ? PropulsionThrusterAccess.vectorAngleDegrees(target, number.doubleValue()) : 0;
    }

    private static Method method(Class<?> type, String name, int count){
        for(Method method : type.getMethods()) if(method.getName().equals(name) && method.getParameterCount() == count) return method;
        return null;
    }

    private static Object invoke(Method method, Object target, Object... args){
        if(method == null) return null;
        try{ return method.invoke(target, args); }
        catch(ReflectiveOperationException err){ throw new IllegalStateException("Propulsion native control failed", err); }
    }

    private record Methods(Method mode, Object peripheral, Object normal, Method digital, Method coordinates,
                           Method x, Method y, Method currentX, Method currentY){}
    private record State(Object mode, float power){}
}
