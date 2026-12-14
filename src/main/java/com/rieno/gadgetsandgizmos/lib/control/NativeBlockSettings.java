package com.rieno.gadgetsandgizmos.lib.control;

import com.rieno.gadgetsandgizmos.lib.graph.GraphValue;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

// Invoke optional native configuration without discarding settings added by a newer mod version
public final class NativeBlockSettings{
    @FunctionalInterface private interface Property{ Object get(Object target) throws ReflectiveOperationException; }
    private static final ClassValue<java.util.Map<String, Property>> PROPERTIES = new ClassValue<>(){
        @Override protected java.util.Map<String, Property> computeValue(Class<?> type){ return new java.util.concurrent.ConcurrentHashMap<>(); }
    };

    private NativeBlockSettings(){}

    public static Object property(Object target, String name){
        if(target == null || name == null || name.isBlank()) return null;
        try{ return PROPERTIES.get(target.getClass()).computeIfAbsent(name, key -> property(target.getClass(), key)).get(target); }
        catch(ReflectiveOperationException ignored){ return null; }
    }

    private static Property property(Class<?> owner, String name){
        String suffix = Character.toUpperCase(name.charAt(0)) + name.substring(1);
        for(String method : new String[]{name, "get" + suffix, "is" + suffix}){
            try{
                Method getter = owner.getMethod(method);
                return target -> getter.invoke(target);
            }
            catch(ReflectiveOperationException ignored){}
        }
        for(Class<?> type = owner; type != null; type = type.getSuperclass()){
            try{
                Field field = type.getDeclaredField(name);
                field.setAccessible(true);
                return field::get;
            }catch(ReflectiveOperationException ignored){}
        }
        return target -> null;
    }

    // Native menus may serialize a control index which differs from the enum's ordinal
    public static int enumIndex(Enum<?> value){
        Object index = property(value, "controlIndex");
        return index instanceof Number num ? num.intValue() : value.ordinal();
    }

    // Known appended parameters are read from the target, preserving its current native settings
    public static void configure(Object target, String name, List<GraphValue> values, List<String> appended)
            throws ReflectiveOperationException{
        Method setter = Arrays.stream(target.getClass().getMethods()).filter(method -> method.getName().equals(name)
                && method.getParameterCount() >= values.size() && method.getParameterCount() <= values.size() + appended.size())
                .min(Comparator.comparingInt(Method::getParameterCount)).orElseThrow(() ->
                        new IllegalArgumentException("Unavailable native config setter for " + target.getClass().getSimpleName()));
        Object[] args = new Object[setter.getParameterCount()];
        for(int idx = 0; idx < args.length; idx++){
            GraphValue value;
            if(idx < values.size()) value = values.get(idx);
            else{
                String property = appended.get(idx - values.size());
                Object current = property(target, property);
                if(current == null) throw new IllegalArgumentException("Unavailable native setting " + property);
                value = GraphValue.of(current);
            }
            args[idx] = argument(value, setter.getParameterTypes()[idx]);
        }
        try{ setter.invoke(target, args); }
        catch(java.lang.reflect.InvocationTargetException err){
            throw new ReflectiveOperationException("Native configuration rejected: " + err.getCause().getMessage(), err.getCause());
        }
    }

    public static Object argument(GraphValue value, Class<?> type){
        if(value == null) throw new IllegalArgumentException("Missing native configuration value");
        if(type == boolean.class) return value.asBoolean();
        if(type == int.class) return (int)Math.clamp(Math.round(value.asNumber()), Integer.MIN_VALUE, Integer.MAX_VALUE);
        if(type == double.class) return value.asNumber();
        if(type.isEnum()){
            for(Object option : type.getEnumConstants()){
                if(((Enum<?>)option).name().equalsIgnoreCase(value.asString())) return option;
            }
            throw new IllegalArgumentException("Unknown " + type.getSimpleName() + ": " + value.asString());
        }
        throw new IllegalArgumentException("Unsupported native setting type " + type.getName());
    }
}
