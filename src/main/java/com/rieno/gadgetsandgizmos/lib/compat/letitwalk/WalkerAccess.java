package com.rieno.gadgetsandgizmos.lib.compat.letitwalk;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Modifier;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

// Resolve optional native members once without linking library APIs to mod implementation classes
final class WalkerAccess{
    private static final Map<String, Optional<Class<?>>> TYPES = new ConcurrentHashMap<>();
    private static final ClassValue<Map<String, Optional<Field>>> FIELDS = new ClassValue<>(){
        @Override protected Map<String, Optional<Field>> computeValue(Class<?> type){ return new ConcurrentHashMap<>(); }
    };
    private static final ClassValue<Map<String, Optional<Method>>> METHODS = new ClassValue<>(){
        @Override protected Map<String, Optional<Method>> computeValue(Class<?> type){ return new ConcurrentHashMap<>(); }
    };

    private WalkerAccess(){}

    static Class<?> type(String name){
        return TYPES.computeIfAbsent(name, key -> {
            try{ return Optional.of(Class.forName("dev.letitwalk." + key, false, WalkerAccess.class.getClassLoader())); }
            catch(ClassNotFoundException | LinkageError ignored){ return Optional.empty(); }
        }).orElse(null);
    }

    static boolean is(Object val, String name){
        Class<?> type = type(name);
        return type != null && type.isInstance(val);
    }

    static Object get(Object val, String name){
        if(val == null) return null;
        Field field = field(val instanceof Class<?> type ? type : val.getClass(), name);
        if(field == null) return null;
        try{ return field.get(val instanceof Class<?> ? null : val); }
        catch(IllegalAccessException ignored){ return null; }
    }

    static void set(Object val, String name, Object value){
        if(val == null) return;
        Field field = field(val.getClass(), name);
        if(field == null) return;
        try{ field.set(val, value); }
        catch(IllegalAccessException | IllegalArgumentException ignored){}
    }

    static double number(Object val, String name, double fallback){
        Object res = get(val, name);
        return res instanceof Number n && Double.isFinite(n.doubleValue()) ? n.doubleValue() : fallback;
    }

    static boolean flag(Object val, String name){ return Boolean.TRUE.equals(get(val, name)); }

    // Inspect only the interface because a block entity can also declare client-only render methods.
    static Object callOn(Class<?> contract, Object val, String name){
        if(contract == null || !contract.isInstance(val)) return null;
        return invoke(contract, val, name);
    }

    static Object call(Object val, String name, Object... args){
        if(val == null) return null;
        if(val instanceof Class<?> type) return invoke(type, null, name, args);
        return invoke(val.getClass(), val, name, args);
    }

    private static Object invoke(Class<?> type, Object receiver, String name, Object... args){
        String key = name;
        if(args.length > 0){
            StringBuilder signature = new StringBuilder(name).append('[');
            for(Object arg : args) signature.append(arg == null ? Void.class.getName() : arg.getClass().getName()).append(';');
            key = signature.append(']').toString();
        }
        Map<String, Optional<Method>> methods = METHODS.get(type);
        Optional<Method> cached = methods.get(key);
        if(cached == null) cached = methods.computeIfAbsent(key, ignored -> {
            for(Method candidate : type.getMethods()){
                if(!candidate.getName().equals(name) || candidate.getParameterCount() != args.length) continue;
                Class<?>[] params = candidate.getParameterTypes();
                boolean matches = true;
                for(int idx = 0; idx < params.length; idx++) matches &= matches(params[idx], args[idx]);
                if(!matches) continue;
                Method accessible = publicContract(candidate);
                accessible.trySetAccessible();
                return Optional.of(accessible);
            }
            return Optional.empty();
        });
        Method method = cached.orElse(null);
        if(method == null) return null;
        try{ return method.invoke(receiver, args); }
        catch(IllegalAccessException ignored){ return null; }
        catch(InvocationTargetException ex){
            if(ex.getCause() instanceof RuntimeException cause) throw cause;
            if(ex.getCause() instanceof Error cause) throw cause;
            throw new IllegalStateException("Native walker operation failed: " + name, ex.getCause());
        }
    }

    // Invoke a public superclass contract so private carried brains do not require an open package
    private static Method publicContract(Method method){
        Class<?> owner = method.getDeclaringClass();
        if(Modifier.isPublic(owner.getModifiers())) return method;
        for(Class<?> parent = owner.getSuperclass(); parent != null; parent = parent.getSuperclass()){
            if(!Modifier.isPublic(parent.getModifiers())) continue;
            try{ return parent.getMethod(method.getName(), method.getParameterTypes()); }
            catch(NoSuchMethodException ignored){}
        }
        return method;
    }

    private static Field field(Class<?> type, String name){
        return FIELDS.get(type).computeIfAbsent(name, key -> {
            try{
                Field field = type.getField(key);
                field.trySetAccessible();
                return Optional.of(field);
            }catch(NoSuchFieldException ignored){ return Optional.empty(); }
        }).orElse(null);
    }

    private static boolean matches(Class<?> type, Object val){
        if(val == null) return !type.isPrimitive();
        if(!type.isPrimitive()) return type.isInstance(val);
        return type == int.class && val instanceof Integer || type == long.class && val instanceof Long
                || type == double.class && val instanceof Double || type == float.class && val instanceof Float
                || type == boolean.class && val instanceof Boolean;
    }
}
