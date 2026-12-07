package com.rieno.gadgetsandgizmos.lib.tutorial;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

// Transfer public API values across runtime namespaces without linking an optional runtime's implementation classes.
public final class TutorialRuntimeBridge{
    private static volatile Method peerIsolation;
    public static boolean foreignIsolationActive(){
        String other = TutorialRuntime.SELF.equals(TutorialRuntime.LIBRARY) ? TutorialRuntime.STANDALONE : TutorialRuntime.LIBRARY;
        if(!TutorialRuntime.present(other)) return false;
        try{
            var method = peerIsolation;
            if(method == null){
                var type = findClass(TutorialRuntime.type(other, "tutorial.TutorialIsolation"));
                try{ method = type.getMethod("localActive"); }
                catch(NoSuchMethodException legacy){ method = type.getMethod("active"); }
                peerIsolation = method;
            }
            return (Boolean)method.invoke(null);
        }catch(ReflectiveOperationException err){ throw new IllegalStateException("Cannot share tutorial sandbox isolation", err); }
    }
    private TutorialRuntimeBridge(){}

    public static Object call(String suffix, String method, Object... args){ return call(TutorialRuntime.owner().id(), suffix, method, args); }
    public static Object call(String id, String suffix, String method, Object... args){
        try{
            var type = findClass(TutorialRuntime.type(id, suffix));
            var target = java.util.Arrays.stream(type.getMethods()).filter(entry -> entry.getName().equals(method) && entry.getParameterCount() == args.length).findFirst()
                    .orElseThrow(() -> new NoSuchMethodException(type.getName() + "." + method));
            return invoke(target, null, args, id);
        }catch(ReflectiveOperationException err){ throw new IllegalStateException("Cannot call the selected tutorial runtime's " + suffix + "." + method, err); }
    }
    public static Object callOptional(String suffix, String method, Object... args){
        try{
            var type = findClass(TutorialRuntime.type(TutorialRuntime.owner().id(), suffix));
            if(java.util.Arrays.stream(type.getMethods()).noneMatch(entry -> entry.getName().equals(method) && entry.getParameterCount() == args.length)) return null;
            return call(suffix, method, args);
        }catch(ClassNotFoundException err){ throw new IllegalStateException(err); }
    }
    public static Object importSchematic(net.minecraft.resources.ResourceLocation id, net.minecraft.nbt.CompoundTag tag, String target){
        var loading = net.neoforged.fml.loading.LoadingModList.get();
        if(loading == null || loading.getModFileById(TutorialRuntime.LIBRARY) == null || loading.getModFileById("sable") == null) return null;
        try{
            var type = Class.forName(TutorialRuntime.type(TutorialRuntime.LIBRARY, "tutorial.TutorialSchematicImports"));
            return convert(type.getMethod("convert", net.minecraft.resources.ResourceLocation.class, net.minecraft.nbt.CompoundTag.class).invoke(null, id, tag), target);
        }catch(ReflectiveOperationException err){ throw new IllegalStateException("Cannot import a tutorial schematic through the library", err); }
    }
    public static void linkHistory(){
        if(!TutorialRuntime.active(TutorialRuntime.STANDALONE) || !TutorialRuntime.present(TutorialRuntime.LIBRARY)) return;
        try{
            var api = Class.forName(TutorialRuntime.type(TutorialRuntime.LIBRARY, "tutorial.TutorialData$HistoryReset"));
            var alias = Proxy.newProxyInstance(api.getClassLoader(), new Class<?>[]{api}, (proxy, method, args) -> {
                if(method.getName().equals("tutorials")) return call("tutorial.TutorialData", "serverTutorialIds");
                if(method.getName().equals("reset")){ call("tutorial.TutorialData", "resetHistory", args); return null; }
                return method.getName().equals("toString") ? "Selected tutorial history" : null;
            });
            call(TutorialRuntime.LIBRARY, "tutorial.TutorialData", "setHistoryReset", alias);
        }catch(ReflectiveOperationException err){ throw new IllegalStateException("Cannot link the legacy tutorial reset API", err); }
    }
    public static Object local(Object value){ return convert(value, TutorialRuntime.SELF); }
    public static Object convert(Object value, String target){
        if(value == null) return null;
        if(value instanceof Map<?, ?> map){
            var result = new LinkedHashMap<Object, Object>();
            map.forEach((key, item) -> result.put(key, convert(item, target)));
            return java.util.Collections.unmodifiableMap(result);
        }
        if(value instanceof List<?> list) return list.stream().map(item -> convert(item, target)).toList();
        if(value instanceof Set<?> set) return set.stream().map(item -> convert(item, target)).collect(java.util.stream.Collectors.toUnmodifiableSet());
        String source = value.getClass().getName();
        String id = source.startsWith(TutorialRuntime.root(TutorialRuntime.LIBRARY) + ".") ? TutorialRuntime.LIBRARY
                : source.startsWith(TutorialRuntime.root(TutorialRuntime.STANDALONE) + ".") ? TutorialRuntime.STANDALONE : null;
        if(id == null || id.equals(target) || !value.getClass().isRecord()) return value;
        String suffix = source.substring(TutorialRuntime.root(id).length() + 1);
        if(id.equals(TutorialRuntime.LIBRARY)) suffix = suffix.replace("client.tutorial.", "client.");
        try{
            var type = findClass(TutorialRuntime.type(target, suffix));
            if(value.getClass().getSimpleName().equals("GuidedTutorial")) return type.getMethod("fromJson", String.class).invoke(null, value.getClass().getMethod("toJson").invoke(value));
            var fields = type.getRecordComponents();
            var args = new Object[fields.length];
            var types = new Class<?>[fields.length];
            for(int index = 0; index < fields.length; index++){
                types[index] = fields[index].getType();
                try{ args[index] = convert(value.getClass().getMethod(fields[index].getName()).invoke(value), target); }
                catch(NoSuchMethodException missing){
                    args[index] = types[index] == boolean.class ? fields[index].getName().equals("entryPoint") : types[index] == int.class ? 0 :
                            List.class.isAssignableFrom(types[index]) ? List.of() : Set.class.isAssignableFrom(types[index]) ? Set.of() :
                            Map.class.isAssignableFrom(types[index]) ? Map.of() : null;
                }
            }
            return type.getConstructor(types).newInstance(args);
        }catch(ReflectiveOperationException err){ throw new IllegalStateException("Cannot adapt tutorial API value " + source, err); }
    }
    public static Object host(Object source, String from, String to){ return contract(source, from, to, "client.TutorialHost"); }
    public static Object launcher(Object source, String from, String to){ return contract(source, from, to, "client.TutorialLaunchers$Launcher"); }
    private static Object contract(Object source, String from, String to, String contract){
        if(source == null) return null;
        try{
            var sourceApi = Class.forName(TutorialRuntime.type(from, contract), false, source.getClass().getClassLoader());
            var targetApi = findClass(TutorialRuntime.type(to, contract));
            return Proxy.newProxyInstance(targetApi.getClassLoader(), new Class<?>[]{targetApi}, (proxy, method, args) -> {
                if(method.getDeclaringClass() == Object.class) return switch(method.getName()){
                    case "toString" -> "Tutorial host adapter for " + source;
                    case "hashCode" -> System.identityHashCode(proxy);
                    default -> proxy == args[0];
                };
                var parameters = args == null ? new Object[0] : args;
                Method original = java.util.Arrays.stream(sourceApi.getMethods()).filter(entry -> entry.getName().equals(method.getName()) && entry.getParameterCount() == parameters.length).findFirst().orElse(null);
                if(original == null && method.isDefault()) return InvocationHandler.invokeDefault(proxy, method, parameters);
                if(original == null) throw new NoSuchMethodException(method.getName());
                return convert(invoke(original, source, parameters, from), to);
            });
        }catch(ReflectiveOperationException err){ throw new IllegalStateException("Cannot adapt a tutorial host", err); }
    }
    public static void forwardLauncher(net.minecraft.resources.ResourceLocation id, Object launcher, String from){
        String winner = TutorialRuntime.owner().id();
        var alias = net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(from, "runtime_launcher/" + id.getNamespace() + "/" + id.getPath());
        call(winner, "client.TutorialLaunchers", "register", alias, launcher(launcher, from, winner));
    }
    public static void forwardAdapter(Object id, Function<?, ?> adapter, String from){
        String winner = TutorialRuntime.owner().id();
        @SuppressWarnings("unchecked") var function = (Function<Object, Object>)adapter;
        var original = (net.minecraft.resources.ResourceLocation)id;
        var alias = net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(from, "runtime_adapter/" + original.getNamespace() + "/" + original.getPath());
        call(winner, "client.GuidedTutorials", "register", alias, (Function<Object, Object>)(screen -> host(function.apply(screen), from, winner)));
    }
    private static Class<?> findClass(String name) throws ClassNotFoundException{
        try{ return Class.forName(name, true, TutorialRuntimeBridge.class.getClassLoader()); }
        catch(ClassNotFoundException missing){ return Class.forName(name, true, Thread.currentThread().getContextClassLoader()); }
    }
    private static Object invoke(Method method, Object receiver, Object[] args, String target) throws ReflectiveOperationException{
        var converted = new Object[args.length];
        for(int index = 0; index < args.length; index++) converted[index] = convert(args[index], target);
        try{ return method.invoke(receiver, converted); }
        catch(InvocationTargetException err){
            if(err.getCause() instanceof RuntimeException failure) throw failure;
            if(err.getCause() instanceof Error failure) throw failure;
            throw err;
        }
    }
}
