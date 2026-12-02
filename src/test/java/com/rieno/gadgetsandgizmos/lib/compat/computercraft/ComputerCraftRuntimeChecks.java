package com.rieno.gadgetsandgizmos.lib.compat.computercraft;

import com.rieno.gadgetsandgizmos.lib.script.LuaScripts;
import com.rieno.gadgetsandgizmos.lib.script.ScriptHost;
import com.rieno.gadgetsandgizmos.lib.script.ScriptSession;
import dan200.computercraft.api.filesystem.Mount;
import dan200.computercraft.api.filesystem.WritableMount;
import dan200.computercraft.api.lua.ILuaAPI;
import dan200.computercraft.api.lua.LuaFunction;
import dan200.computercraft.core.ComputerContext;
import dan200.computercraft.core.computer.Computer;
import dan200.computercraft.core.computer.ComputerEnvironment;
import dan200.computercraft.core.computer.GlobalEnvironment;
import dan200.computercraft.core.computer.mainthread.MainThread;
import dan200.computercraft.core.filesystem.MemoryMount;
import dan200.computercraft.core.metrics.MetricsObserver;
import dan200.computercraft.core.terminal.Terminal;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import java.util.zip.ZipFile;

// Boot real CC BIOS and both production startup scripts with the same compiled adapter
public final class ComputerCraftRuntimeChecks{
    private static int checks;

    public static void main(String[] args) throws Exception{
        try(var jar = new ZipFile(args[0])){
            var rom = new MemoryMount();
            var entries = jar.entries();
            String prefix = "data/computercraft/lua/rom/";
            while(entries.hasMoreElements()){
                var entry = entries.nextElement();
                if(entry.isDirectory() || !entry.getName().startsWith(prefix)) continue;
                try(var stream = jar.getInputStream(entry)){
                    rom.addFile(entry.getName().substring(prefix.length()), stream.readAllBytes());
                }
            }
            var mounts = new AtomicInteger();
            var files = new AtomicInteger();
            var environment = new ComputerCraftEnvironment(){
                @Override public String getHostString(){ return "G&G compatibility check " + args[1]; }
                @Override public String getUserAgent(){ return "computercraft/" + args[1]; }
                @Override public Mount createResourceMount(String domain, String path){
                    mounts.incrementAndGet();
                    return domain.equals("computercraft") && path.equals("lua/rom") ? rom : null;
                }
                @Override public InputStream createResourceFile(String domain, String path){
                    files.incrementAndGet();
                    try{
                        var entry = jar.getEntry("data/" + domain + "/" + path);
                        if(entry == null) return null;
                        try(var stream = jar.getInputStream(entry)){ return new ByteArrayInputStream(stream.readAllBytes()); }
                    }catch(java.io.IOException ex){ throw new IllegalStateException(ex); }
                }
            };
            check(environment.getRomMount() == rom, "New ROM hook retains the resource provider");
            try(var bios = environment.getLuaBios()){
                check(bios != null && bios.readAllBytes().length > 0, "New BIOS hook retains the resource provider");
            }
            for(var method : GlobalEnvironment.class.getMethods()){
                Object value = method.getParameterCount() == 0 ? method.invoke(environment)
                        : method.invoke(environment, "computercraft", method.getReturnType() == Mount.class ? "lua/rom" : "lua/bios.lua");
                check(value != null, "Installed environment method links: " + method.getName());
                if(value instanceof InputStream stream) stream.close();
            }
            peripheralCaching();
            nativeFallbackDiscovery();
            bridgeShutdown();
            var nativeBridge = new NativeBridge();
            boot(environment, "runtime.lua", nativeBridge, () -> nativeBridge.done);
            check(nativeBridge.error.isEmpty(), "Native node completes: " + nativeBridge.error);
            check(nativeBridge.result instanceof Number number && number.intValue() == 42, "Native node reads ROM modules and publishes output");
            var addonBridge = new AddonBridge();
            boot(environment, "computercraft_bridge.lua", addonBridge, () -> addonBridge.done);
            check(addonBridge.ready, "LuaJ addon bridge publishes its native API environment");
            check(addonBridge.success && Boolean.TRUE.equals(addonBridge.result), "LuaJ addon bridge calls a native filesystem function");
            check(mounts.get() >= 3 && files.get() >= 3, "Both boot paths use the supplied ROM and BIOS providers");
            nonBlockingShutdown(environment);
            System.out.println("CC:Tweaked " + args[1] + " runtime checks passed: " + checks);
        }
    }
    private static void nativeFallbackDiscovery(){
        var nativeDevice = new com.rieno.gadgetsandgizmos.lib.script.ScriptDevice("native", "inventory", java.util.Set.of(), java.util.Set.of(), java.util.Set.of("target"), java.util.Set.of("read"));
        var fallbackDevice = new com.rieno.gadgetsandgizmos.lib.script.ScriptDevice("fallback", "inventory", java.util.Set.of(), java.util.Set.of(), java.util.Set.of("target"), java.util.Set.of("read"));
        var localDevice = new com.rieno.gadgetsandgizmos.lib.script.ScriptDevice("local", "controller", java.util.Set.of(), java.util.Set.of(), java.util.Set.of(), java.util.Set.of("read"));
        var nativeList = new java.util.concurrent.atomic.AtomicReference<List<com.rieno.gadgetsandgizmos.lib.script.ScriptDevice>>(List.of(nativeDevice));
        var exclusions = new java.util.concurrent.atomic.AtomicReference<java.util.Set<String>>(java.util.Set.of());
        var unfiltered = List.of(fallbackDevice, localDevice); var filtered = List.of(localDevice);
        var fallback = new ScriptHost(){
            @Override public List<com.rieno.gadgetsandgizmos.lib.script.ScriptDevice> devices(java.util.Set<String> excluded){ exclusions.set(excluded); return excluded.contains("target") ? filtered : unfiltered; }
        };
        var host = new ComputerCraftLuaJHost(fallback, UUID.randomUUID(), () -> null, () -> null, null, nativeList::get);
        var first = host.devices();
        check(exclusions.get().equals(java.util.Set.of("target")) && first.equals(List.of(localDevice, nativeDevice)), "Native references reach fallback discovery before duplicate methods are bound");
        check(host.devices() == first, "Stable native and fallback catalogs retain their combined snapshot");
        nativeList.set(List.of());
        check(host.devices().equals(unfiltered) && exclusions.get().isEmpty(), "Native peripheral removal immediately restores fallback discovery");
        nativeList.set(List.of(nativeDevice)); check(host.devices().equals(List.of(localDevice, nativeDevice)), "Native reattachment suppresses duplicate fallback devices again");
        host.close();
        var legacy = new ScriptHost(){ @Override public List<com.rieno.gadgetsandgizmos.lib.script.ScriptDevice> devices(){ return unfiltered; } };
        var nativeSnapshot = List.of(nativeDevice);
        var compatible = new ComputerCraftLuaJHost(legacy, UUID.randomUUID(), () -> null, () -> null, null, () -> nativeSnapshot);
        var snapshot = compatible.devices();
        check(snapshot.equals(List.of(localDevice, nativeDevice)) && compatible.devices() == snapshot, "Existing hosts retain duplicate filtering and stable snapshots without implementing the optional overload");
        compatible.close();
    }

    private static void peripheralCaching(){
        var discoveries=new AtomicInteger();
        var hub=new ComputerCraftPeripheralHub("check",()->{discoveries.incrementAndGet();return List.of();});
        for(int tick=0;tick<20;tick++) for(int session=0;session<30;session++){
            hub.refresh(tick);var devices=hub.devices();
            check(devices==hub.devices(),"An unchanged peripheral catalog is retained between reads");
        }
        check(discoveries.get()==2,"Thirty Lua sessions share two discovery passes over twenty ticks");
        hub.refresh();check(discoveries.get()==3,"Explicit peripheral refresh remains immediate");
        hub.refresh(-1);check(discoveries.get()==4,"A clock reset cannot leave discovery stale");
        var unchanged = hub.devices(); hub.refresh();
        check(unchanged == hub.devices(), "Unchanged discovery retains the catalog across refreshes");
        class Peripheral implements dan200.computercraft.api.peripheral.IPeripheral{
            java.util.Set<String> types = java.util.Set.of();
            public String getType(){ return "test"; }
            public java.util.Set<String> getAdditionalTypes(){ return types; }
            public boolean equals(dan200.computercraft.api.peripheral.IPeripheral other){ return this == other; }
        }
        var peripheral = new Peripheral();
        var source = new java.util.ArrayList<ComputerCraftPeripheralHub.Target>();
        ComputerCraftPeripheralHub.Method method = (p, c, ctx, a) -> dan200.computercraft.api.lua.MethodResult.of(42);
        source.add(new ComputerCraftPeripheralHub.Target("one", peripheral, Map.of("read", method), java.util.Set.of("alias"), java.util.Set.of("ref")));
        var changing = new ComputerCraftPeripheralHub("check", () -> source); changing.refresh();
        var original = changing.devices();
        source.set(0, new ComputerCraftPeripheralHub.Target("one", peripheral, Map.of("read", method), java.util.Set.of("alias"), java.util.Set.of("ref")));
        changing.refresh(); check(original == changing.devices(), "Equivalent rediscovery retains device identity");
        peripheral.types = java.util.Set.of("inventory"); changing.refresh();
        check(original != changing.devices() && changing.devices().getFirst().types().contains("inventory"), "In-place native type changes invalidate metadata");
        source.set(0, new ComputerCraftPeripheralHub.Target("one", peripheral, Map.of("write", method), java.util.Set.of("renamed"), java.util.Set.of("newref")));
        changing.refresh(); var updated = changing.devices().getFirst();
        check(updated.methods().equals(java.util.Set.of("write")) && updated.aliases().contains("renamed")
                && !updated.aliases().contains("alias") && updated.references().equals(java.util.Set.of("newref")), "Methods, aliases and references remain live");
        source.clear(); changing.refresh(); check(changing.devices().isEmpty(), "Removed peripherals leave no cached catalog entries");
    }

    private static void bridgeShutdown() throws Exception{
        var host = new ComputerCraftLuaJHost(new ScriptHost(){}, UUID.randomUUID(), () -> null, () -> null, null, List::of);
        var field = ComputerCraftLuaJHost.class.getDeclaredField("shutdown"); field.setAccessible(true);
        var original = new java.util.concurrent.CompletableFuture<Void>(); field.set(host, original);
        var api = host.new Bridge();
        var replacement = new java.util.concurrent.CompletableFuture<Void>(); field.set(host, replacement);
        api.shutdown();
        check(original.isDone(), "The real bridge API reports scheduler shutdown");
        check(!replacement.isDone(), "A retired bridge cannot complete a replacement scheduler's shutdown");
        field.set(host, null); host.close();
    }

    private static void boot(ComputerCraftEnvironment environment, String resource, ILuaAPI bridge, BooleanSupplier done) throws Exception{
        var scheduler = new MainThread();
        var context = ComputerContext.builder(environment).computerThreads(1).mainThreadScheduler(scheduler).build();
        checkLuaJResources(context);
        var terminal = new Terminal(51, 19, true);
        String source;
        try(var stream = ScriptSession.class.getResourceAsStream(resource)){
            if(stream == null) throw new AssertionError("Missing startup resource: " + resource);
            source = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
        var computer = new Computer(context, new ComputerEnvironment(){
            @Override public int getDay(){ return 1; }
            @Override public double getTimeOfDay(){ return 12; }
            @Override public MetricsObserver getMetrics(){ return MetricsObserver.discard(); }
            @Override public WritableMount createRootMount(){
                return new MemoryMount(1024 * 1024).addFile("startup.lua", source)
                        .addFile(".settings", "{[\"bios.use_multishell\"]=false,[\"shell.allow_disk_startup\"]=false}");
            }
        }, terminal, 1);
        computer.addApi(bridge);
        try{
            computer.turnOn();
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(15);
            while(!done.getAsBoolean() && System.nanoTime() < deadline){
                computer.tick(); scheduler.tick(); Thread.sleep(10);
            }
            if(!done.getAsBoolean()){
                var screen = new StringBuilder();
                synchronized(terminal){
                    for(int row = 0; row < terminal.getHeight(); row++) screen.append(terminal.getLine(row)).append('\n');
                }
                throw new AssertionError(resource + " did not complete:\n" + screen);
            }
            check(computer.isOn(), resource + " keeps the computer alive after startup");
        }finally{
            computer.unload(); context.ensureClosed(2, TimeUnit.SECONDS);
        }
    }

    // Supply a context without a world so the production ROM reader runs against each CC jar
    private static void checkLuaJResources(ComputerContext context) throws Exception{
        var bridge = new ComputerCraftLuaJHost(new ScriptHost(){}, UUID.randomUUID(), () -> null, () -> null, null, List::of);
        var field = ComputerCraftLuaJHost.class.getDeclaredField("context");
        field.setAccessible(true);
        field.set(bridge, context);
        try{
            String module = bridge.resource("rom/modules/main/cc/expect.lua");
            check(module != null && module.contains("expect"), "LuaJ reads ROM through the compatible environment contract");
            check(bridge.resource("rom/nonexistent-gng-check.lua") == null, "Missing ROM resources remain unavailable");
            check(bridge.resource("rom/../bios.lua") == null, "ROM reads retain their path restrictions");
        }finally{
            field.set(bridge, null);
            bridge.close();
        }
    }

    private static void nonBlockingShutdown(ComputerCraftEnvironment environment) throws Exception{
        var entered = new java.util.concurrent.CountDownLatch(1);
        var release = new java.util.concurrent.CountDownLatch(1);
        var detached = new java.util.concurrent.atomic.AtomicBoolean();
        var context = ComputerContext.builder(environment).computerThreads(1).mainThreadScheduler(new MainThread()).build();
        var computer = new Computer(context, new ComputerEnvironment(){
            @Override public int getDay(){ return 1; }
            @Override public double getTimeOfDay(){ return 12; }
            @Override public MetricsObserver getMetrics(){ return MetricsObserver.discard(); }
            @Override public WritableMount createRootMount(){ return new MemoryMount(1024); }
        }, new Terminal(20, 4, true), 42);
        var shutdown = new java.util.concurrent.CompletableFuture<Void>(){
            @Override public Void get(long timeout, TimeUnit unit) throws InterruptedException{
                entered.countDown(); release.await(); return null;
            }
        };
        var bridge = new ComputerCraftLuaJHost(new ScriptHost(){ @Override public void close(){ detached.set(true); } },
                UUID.randomUUID(), () -> null, () -> null, null, List::of);
        set(bridge, "context", context); set(bridge, "computer", computer); set(bridge, "shutdown", shutdown);
        var oldEnvironment = new java.util.concurrent.CompletableFuture<com.rieno.gadgetsandgizmos.lib.script.ScriptEnvironment>();
        set(bridge, "environment", oldEnvironment);
        var oldApi = bridge.new Bridge();
        try{
            var returned = java.util.concurrent.CompletableFuture.runAsync(bridge::close);
            returned.get(500, TimeUnit.MILLISECONDS);
            check(entered.await(2, TimeUnit.SECONDS), "Production host defers its scheduler shutdown wait to the cleanup worker");
            check(detached.get() && oldEnvironment.isCompletedExceptionally(), "World-facing host state and pending calls detach before asynchronous termination finishes");
            check(bridge.resource("rom/modules/main/cc/expect.lua") == null, "Retired Lua coroutines cannot access an already detached context");
            check(release.getCount() == 1, "Closing an ACC returns while its old CC scheduler is still blocked");
            var replacement = new java.util.concurrent.CompletableFuture<com.rieno.gadgetsandgizmos.lib.script.ScriptEnvironment>();
            set(bridge, "environment", replacement);
            oldApi.ready(Map.of(), Map.of());
            check(!replacement.isDone(), "Old scheduler callbacks cannot initialize a replacement bridge");
        }finally{
            release.countDown();
            com.rieno.gadgetsandgizmos.lib.lifecycle.AsyncResourceClose.submit(() -> {}).get(3, TimeUnit.SECONDS);
        }
    }

    private static void set(Object target, String name, Object value) throws Exception{
        var field = target.getClass().getDeclaredField(name); field.setAccessible(true); field.set(target, value);
    }

    public static final class NativeBridge implements ILuaAPI{
        private boolean sent;
        private volatile boolean done;
        private volatile String error = "";
        private volatile Object result;
        @Override public String[] getNames(){ return new String[]{"__gng_script"}; }
        @LuaFunction public final Map<String, Object> next(){
            if(sent) return null;
            sent = true;
            return Map.of("revision", 1, "source", LuaScripts.function("outputs.result = require('cc.expect').expect(1, 42, 'number')"),
                    "autoStart", true, "defaults", Map.of("result", 0), "inputs", Map.of());
        }
        @LuaFunction public final void validated(long revision, String message){ error = message; }
        @LuaFunction public final void outputs(long revision, Map<?, ?> changed, Map<?, ?> removed){ result = changed.get("result"); }
        @LuaFunction public final void complete(long revision, String message, String port){ error = message; done = true; }
        @LuaFunction public final void ready(boolean main, boolean handler, boolean initialized){}
        @LuaFunction public final void waiting(String main, String handler){}
    }

    public static final class AddonBridge implements ILuaAPI{
        private Map<String, Object> command;
        private volatile boolean ready, done, success;
        private volatile Object result;
        @Override public String[] getNames(){ return new String[]{"__gng_addon"}; }
        @LuaFunction public final List<String> apis(){ return List.of(); }
        @LuaFunction public final List<String> modules(){ return List.of(); }
        @LuaFunction public final void ready(Map<?, ?> apis, Map<?, ?> modules){
            var fs = (Map<?, ?>)apis.get("fs");
            var entries = (Map<?, ?>)fs.get("entries");
            for(Object entry : entries.values()){
                var pair = (Map<?, ?>)entry;
                if(!"exists".equals(pair.get(1.0))) continue;
                var function = (Map<?, ?>)pair.get(2.0);
                command = Map.of("kind", "function", "id", 1, "ref", function.get("ref"),
                        "args", Map.of("n", 1, 1, "/rom/startup.lua"));
            }
            ready = true;
        }
        @LuaFunction public final Map<String, Object> next(){ var next = command; command = null; return next; }
        @LuaFunction public final void complete(long id, boolean ok, Map<?, ?> values){ success = ok; result = values.get(1.0); done = true; }
        @LuaFunction public final void event(){}
    }

    private static void check(boolean condition, String message){
        if(!condition) throw new AssertionError(message);
        checks++;
    }
}
