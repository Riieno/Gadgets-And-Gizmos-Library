package com.rieno.gadgetsandgizmos.lib.compat.flightcontrol;

import com.rieno.gadgetsandgizmos.lib.control.NativeBlockSettings;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Optional;

// Keep optional AFN configuration behind public native APIs across Flight Control versions
public final class FlightControlNativeAccess{
    private static final ClassValue<Optional<Method>> MOUSE_SEAT_SETTERS = new ClassValue<>(){
        @Override protected Optional<Method> computeValue(Class<?> type){
            try{
                Method setter = type.getMethod("setLinkedMouseSeat", BlockPos.class);
                return setter.getReturnType() == void.class || setter.getReturnType() == boolean.class
                        ? Optional.of(setter) : Optional.empty();
            }catch(NoSuchMethodException ignored){ return Optional.empty(); }
        }
    };

    private FlightControlNativeAccess(){}

    // Flight Control 0.8.5 returns an acceptance flag; earlier releases expose the same setter with a void result.
    public static boolean linkMouseSeat(@Nullable Object controller, @Nullable BlockPos seat){
        if(controller == null) return false;
        Method setter = MOUSE_SEAT_SETTERS.get(controller.getClass()).orElse(null);
        if(setter == null) return false;
        try{
            Object result = setter.invoke(controller, seat);
            return setter.getReturnType() == void.class || Boolean.TRUE.equals(result);
        }catch(ReflectiveOperationException err){
            Throwable cause = err instanceof InvocationTargetException ? err.getCause() : err;
            throw new IllegalArgumentException("Native mouse seat link failed: " + cause.getMessage(), cause);
        }
    }

    // An embedded creative mouse terminal belongs to its native computer, including physical computers
    public static @Nullable BlockEntity componentParent(@Nullable BlockEntity component){
        if(component == null) return null;
        for(Class<?> type = component.getClass(); type != null; type = type.getSuperclass()){
            if(!"ace.flight.block.CreativeFlightTerminal".equals(type.getName())) continue;
            Object parent = NativeBlockSettings.property(component, "host");
            return parent instanceof BlockEntity block ? block : component;
        }
        return component;
    }

    public static Object captureAfnChannel(Object builder, long configRevision, int probeRevision, String name){
        try{
            try{
                return builder.getClass().getMethod("captureAfnChannel", int.class, String.class).invoke(builder, probeRevision, name);
            }catch(NoSuchMethodException ignored){
                return builder.getClass().getMethod("saveAfnChannel", long.class, int.class, int.class, String.class, boolean.class)
                        .invoke(builder, configRevision, probeRevision, -1, name, false);
            }
        }catch(ReflectiveOperationException err){
            Throwable cause = err instanceof java.lang.reflect.InvocationTargetException ? err.getCause() : err;
            throw new IllegalArgumentException("Native AFN capture failed: " + cause.getMessage(), cause);
        }
    }
}
