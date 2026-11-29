package com.rieno.gadgetsandgizmos.lib.compat;

/*--------------------------------------------------------##---------------------------------------------------------

=======================================================================================================================
                                                        IMPORTS
=======================================================================================================================

------------------------------------------------------------##-----------------------------------------------------*/

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.InvocationTargetException;
import java.util.Arrays;
import java.util.Properties;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

// Keep missing optional types outside common startup, subscriber discovery and mixin loading
public final class OptionalModules{
    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                           CONSTANTS
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    private static final String LIBRARY_MANIFEST = "/META-INF/gadgetsngizmos/modules.properties";
    private static final java.util.Map<String, Properties> MANIFESTS = new ConcurrentHashMap<>();
    private static final Set<String> REGISTERED = ConcurrentHashMap.newKeySet();

    private OptionalModules(){}

    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                           FUNCTIONS
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    // Check source dependency requirements without loading the implementation class
    public static boolean isAvailable(String name){
        return isAvailable(name, LIBRARY_MANIFEST);
    }

    public static boolean isAvailable(String name, String manifest){
        Properties modules = MANIFESTS.computeIfAbsent(manifest, OptionalModules::readModules);
        String key = name;
        while(!modules.containsKey("requires." + key) && key.contains("$"))
            key = key.substring(0, key.lastIndexOf('$'));
        String mods = modules.getProperty("requires." + key, "");
        return mods.isBlank() || Arrays.stream(mods.split(",")).allMatch(MixinCompatibility::isModLoaded);
    }

    // Register static listeners on the bus owned by each event type
    public static void registerSubscribers(IEventBus modEventBus, boolean client){
        registerSubscribers(modEventBus, client, LIBRARY_MANIFEST);
    }

    public static void registerSubscribers(IEventBus modEventBus, boolean client, String manifest){
        Properties modules = MANIFESTS.computeIfAbsent(manifest, OptionalModules::readModules);
        modules.stringPropertyNames().stream().filter(key -> key.startsWith("subscriber.")).sorted().forEach(key -> {
            String name = key.substring("subscriber.".length());
            String[] settings = modules.getProperty(key).split(":");
            boolean clientOnly = settings[1].equals("CLIENT");
            if(clientOnly != client || clientOnly && !FMLEnvironment.dist.isClient() || !isAvailable(name, manifest)) return;
            if(settings[1].equals("SERVER") && FMLEnvironment.dist.isClient()) return;
            if(!REGISTERED.add(name)) return;
            try{
                Class<?> type = Class.forName(name);
                var listeners = Arrays.stream(type.getDeclaredMethods())
                        .filter(method -> method.isAnnotationPresent(net.neoforged.bus.api.SubscribeEvent.class)).toList();
                var buses = new java.util.LinkedHashMap<IEventBus, java.util.List<java.lang.reflect.Method>>();
                for(var listener : listeners){
                    if(!java.lang.reflect.Modifier.isStatic(listener.getModifiers()) || listener.getParameterCount() != 1
                            || !net.neoforged.bus.api.Event.class.isAssignableFrom(listener.getParameterTypes()[0]))
                        throw new IllegalArgumentException("Invalid optional subscriber method: " + listener);
                    IEventBus bus = net.neoforged.fml.event.IModBusEvent.class.isAssignableFrom(listener.getParameterTypes()[0])
                            ? modEventBus : NeoForge.EVENT_BUS;
                    buses.computeIfAbsent(bus, keyBus -> new java.util.ArrayList<>()).add(listener);
                }
                buses.forEach((bus, methods) -> {
                    if(buses.size() == 1) bus.register(type);
                    else methods.forEach(bus::register);
                });
            }catch(ClassNotFoundException ex){ throw new IllegalStateException("Cannot register optional subscriber " + name, ex); }
        });
    }

    // Invoke a module only after checking every optional dependency used by its implementation
    public static void invoke(String name, String method, Object... args){
        if(!isAvailable(name)) return;
        try{
            var matches = Arrays.stream(Class.forName(name).getMethods()).filter(candidate -> {
                if(!candidate.getName().equals(method) || candidate.getParameterCount() != args.length) return false;
                Class<?>[] types = candidate.getParameterTypes();
                for(int idx = 0; idx < types.length; idx++) if(args[idx] != null && !types[idx].isInstance(args[idx])) return false;
                return true;
            }).toList();
            if(matches.size() != 1) throw new IllegalStateException("Ambiguous optional module entrypoint " + name + "#" + method);
            matches.getFirst().invoke(null, args);
        }catch(InvocationTargetException ex){ throw new IllegalStateException("Optional module failed: " + name + "#" + method, ex.getCause()); }
        catch(ReflectiveOperationException ex){ throw new IllegalStateException("Cannot load optional module " + name + "#" + method, ex); }
    }

    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                            HELPERS
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    // Read only JDK types while the mixin bootstrap is still discovering mods
    private static Properties readModules(String manifest){
        Properties modules = new Properties();
        try(var stream = manifestStream(manifest)){
            if(stream == null) throw new IllegalStateException("The optional module manifest is missing: " + manifest);
            modules.load(stream);
        }catch(IOException ex){ throw new IllegalStateException("Cannot read optional library modules", ex); }
        return modules;
    }

    // Read another mod's metadata through its discovered file instead of crossing module resource boundaries
    private static InputStream manifestStream(String manifest) throws IOException{
        InputStream local = OptionalModules.class.getResourceAsStream(manifest);
        if(local != null) return local;
        String[] parts = manifest.split("/");
        if(parts.length != 4 || !parts[1].equals("META-INF") || !parts[3].equals("modules.properties"))
            throw new IllegalArgumentException("Invalid optional module manifest: " + manifest);
        var loading = net.neoforged.fml.loading.LoadingModList.get();
        var info = loading == null ? null : loading.getModFileById(parts[2]);
        if(info == null) return null;
        var path = info.getFile().findResource(manifest.substring(1));
        return java.nio.file.Files.isRegularFile(path) ? java.nio.file.Files.newInputStream(path) : null;
    }
}
