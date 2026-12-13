package com.rieno.gadgetsandgizmos.lib.compat.computercraft;

import com.rieno.gadgetsandgizmos.lib.script.ScriptCallable;
import com.rieno.gadgetsandgizmos.lib.script.ScriptDevice;
import com.rieno.gadgetsandgizmos.lib.script.ScriptEnvironment;
import com.rieno.gadgetsandgizmos.lib.script.ScriptException;
import com.rieno.gadgetsandgizmos.lib.script.ScriptHost;
import com.rieno.gadgetsandgizmos.lib.script.ScriptHttp;
import com.rieno.gadgetsandgizmos.lib.script.ScriptSession;
import com.rieno.gadgetsandgizmos.lib.script.ScriptTerminal;
import dan200.computercraft.api.ComputerCraftAPI;
import dan200.computercraft.api.filesystem.Mount;
import dan200.computercraft.api.filesystem.WritableMount;
import dan200.computercraft.api.lua.ILuaAPI;
import dan200.computercraft.api.lua.LuaFunction;
import dan200.computercraft.api.peripheral.IPeripheral;
import dan200.computercraft.core.ComputerContext;
import dan200.computercraft.core.computer.Computer;
import dan200.computercraft.core.computer.ComputerEnvironment;
import dan200.computercraft.core.computer.ComputerSide;
import dan200.computercraft.core.computer.mainthread.MainThread;
import dan200.computercraft.core.filesystem.MemoryMount;
import dan200.computercraft.core.metrics.MetricsObserver;
import dan200.computercraft.core.terminal.Terminal;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Queue;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

// Keep player execution in LuaJ while native addon calls retain CC's scheduler, APIs and attachments
public final class ComputerCraftLuaJHost implements ScriptHost{
    private static final int MAX_PENDING = 128;
    private static final Map<net.minecraft.server.MinecraftServer, Set<ComputerCraftLuaJHost>> ACTIVE = new ConcurrentHashMap<>();
    private static boolean installed;
    private final ScriptHost fallback;
    private final UUID id;
    private final Supplier<ServerLevel> level;
    private final Supplier<Vec3> position;
    private final IPeripheral peripheral;
    private final Supplier<List<ScriptDevice>> discovery;
    private final Queue<Map<String, Object>> commands = new ConcurrentLinkedQueue<>();
    private final Queue<Object[]> events = new ConcurrentLinkedQueue<>();
    private final Map<Long, CompletableFuture<Object[]>> pending = new ConcurrentHashMap<>();
    private CompletableFuture<ScriptEnvironment> environment;
    private CompletableFuture<Void> shutdown;
    private volatile ComputerContext context;
    private MainThread scheduler;
    private volatile Computer computer;
    private List<String> apiNames = List.of();
    private final List<String> modules = new ArrayList<>();
    private long nextCall, bootTime;
    private volatile boolean ready;
    private volatile long clock;
    private volatile ServerLevel currentLevel;
    private volatile Vec3 currentPosition;
    private volatile boolean closed;
    private net.minecraft.server.MinecraftServer server;
    private volatile Set<String> nativeNames = Set.of();
    private List<ScriptDevice> previousNative, previousFallback, deviceSnapshot;
    private Set<String> nativeReferences = Set.of();

    public ComputerCraftLuaJHost(ScriptHost fallback, UUID id, Supplier<ServerLevel> level, Supplier<Vec3> position,
                                IPeripheral peripheral, Supplier<List<ScriptDevice>> discovery){
        this.fallback = Objects.requireNonNull(fallback); this.id = id; this.level = level; this.position = position;
        this.peripheral = peripheral; this.discovery = discovery;
    }

    @Override public void reset(){
        stop(); environment = new CompletableFuture<>(); shutdown = new CompletableFuture<>(); modules.clear(); ready = false;
        clock = fallback.dayTicks(); currentLevel = level.get(); currentPosition = position.get();
        server = currentLevel.getServer(); register(this);
        scheduler = new MainThread();
        var global = new ComputerCraftEnvironment(){
            @Override public String getHostString(){ return "ComputerCraft " + ComputerCraftAPI.getInstalledVersion() + " (ACC LuaJ addon bridge)"; }
            @Override public String getUserAgent(){ return "computercraft/" + ComputerCraftAPI.getInstalledVersion(); }
            @Override public Mount createResourceMount(String domain, String path){ return ComputerCraftAPI.createResourceMount(server, domain, path); }
            @Override public InputStream createResourceFile(String domain, String path){
                try{ var resource = server.getResourceManager().getResource(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(domain, path));
                    return resource.isPresent() ? resource.get().open() : null;
                }catch(java.io.IOException ex){ return null; }
            }
        };
        context = ComputerContext.builder(global).mainThreadScheduler(scheduler)
                .genericMethods(dan200.computercraft.impl.GenericSources.getAllMethods()).build();
        computer = new Computer(context, new ComputerEnvironment(){
            @Override public int getDay(){ return (int)((clock + 6000) / 24000) + 1; }
            @Override public double getTimeOfDay(){ return (clock + 6000) % 24000 / 1000.0; }
            @Override public MetricsObserver getMetrics(){ return MetricsObserver.discard(); }
            @Override public WritableMount createRootMount(){
                try(var stream = ScriptSession.class.getResourceAsStream("computercraft_bridge.lua")){
                    if(stream == null) throw new IllegalStateException("Missing ComputerCraft addon bridge");
                    return new MemoryMount(1024 * 1024).addFile("startup.lua", stream.readAllBytes())
                            .addFile(".settings", "{[\"bios.use_multishell\"]=false,[\"shell.allow_disk_startup\"]=false}");
                }catch(java.io.IOException ex){ throw new IllegalStateException(ex); }
            }
        }, new Terminal(51, 19, true), id.hashCode() & Integer.MAX_VALUE);
        computer.setLabel("ACC LuaJ " + id);
        computer.addApi(new Bridge());
        apiNames = ComputerCraftAddonApis.install(computer, () -> currentLevel, () -> BlockPos.containing(currentPosition), modules::add);
        computer.getEnvironment().setPeripheral(ComputerSide.BACK, peripheral);
        bootTime = System.nanoTime(); computer.turnOn();
    }

    @Override public CompletionStage<ScriptEnvironment> environment(){ return environment; }
    @Override public void tick(){
        if(closed || computer == null) return;
        clock = fallback.dayTicks(); currentLevel = level.get(); currentPosition = position.get();
        computer.tick(); scheduler.tick();
        ready = environment.isDone() && !environment.isCompletedExceptionally();
        if(!ready && System.nanoTime() - bootTime > TimeUnit.SECONDS.toNanos(15)){
            environment.completeExceptionally(new ScriptException("CC:Tweaked addon APIs could not start"));
        }
        if(ready && !computer.isOn()){
            var error = new ScriptException("CC:Tweaked addon bridge stopped");
            pending.values().forEach(call -> call.completeExceptionally(error)); pending.clear();
        }
        fallback.tick();
    }

    @Override public List<ScriptDevice> devices(){
        List<ScriptDevice> nativeDevices = discovery.get();
        if(nativeDevices != previousNative){
            Set<String> references = new HashSet<>(); nativeDevices.forEach(device -> references.addAll(device.references()));
            nativeReferences = Set.copyOf(references);
        }
        List<ScriptDevice> fallbackDevices = fallback.devices(nativeReferences);
        if(nativeDevices == previousNative && fallbackDevices == previousFallback) return deviceSnapshot;
        previousNative = nativeDevices; previousFallback = fallbackDevices;
        var combined = new ArrayList<>(fallbackDevices.stream()
                .filter(device -> Collections.disjoint(device.references(), nativeReferences)).toList());
        combined.addAll(nativeDevices);
        nativeNames = nativeDevices.stream().map(ScriptDevice::name).collect(java.util.stream.Collectors.toUnmodifiableSet());
        deviceSnapshot = List.copyOf(combined);
        return deviceSnapshot;
    }
    @Override public CompletionStage<Object[]> callAsync(String name, String method, List<Object> args){
        if(!name.equals("back") && discovery.get().stream().noneMatch(device -> device.name().equals(name) || device.aliases().contains(name)))
            return fallback.callAsync(name, method, args);
        return request(Map.of("kind", "peripheral", "name", name, "method", method, "args", arguments(args)));
    }
    private static Map<Object, Object> arguments(List<Object> args){
        Map<Object, Object> values = new LinkedHashMap<>(); values.put("n", args.size());
        for(int idx = 0; idx < args.size(); idx++) if(args.get(idx) != null) values.put((double)idx + 1, args.get(idx));
        return values;
    }
    private CompletionStage<Object[]> request(Map<String, Object> data){
        if(closed || computer == null) return CompletableFuture.failedFuture(new ScriptException("Addon bridge is closed"));
        if(pending.size() >= MAX_PENDING) return CompletableFuture.failedFuture(new ScriptException("Too many addon calls"));
        long key = ++nextCall; var result = new CompletableFuture<Object[]>();
        var command = new LinkedHashMap<>(data); command.put("id", key);
        pending.put(key, result); commands.add(command); computer.queueEvent("__gng_addon_call", null);
        return result;
    }
    @Override public boolean nativePeripheral(String name){ return nativeNames.contains(name); }
    @Override public Object[] pollEvent(){ return events.poll(); }
    @Override public com.rieno.gadgetsandgizmos.lib.script.ScriptFileStorage fileStorage(){ return fallback.fileStorage(); }
    @Override public long ticks(){ return fallback.ticks(); }
    @Override public long dayTicks(){ return fallback.dayTicks(); }
    @Override public double[] position(){ return fallback.position(); }
    @Override public void transmit(UUID session, int sender, Integer recipient, String protocol, Object data){ fallback.transmit(session, sender, recipient, protocol, data); }
    @Override public void output(String text){ fallback.output(text); }
    @Override public void terminal(String name, ScriptTerminal frame){ fallback.terminal(name, frame); }
    @Override public int[] terminalSize(String name){ return nativePeripheral(name) ? new int[]{51, 19} : fallback.terminalSize(name); }
    @Override public CompletionStage<ScriptHttp.Response> request(ScriptHttp.Request req){ return fallback.request(req); }
    @Override public CompletionStage<Void> checkUrl(String url){ return fallback.checkUrl(url); }
    @Override public CompletionStage<com.rieno.gadgetsandgizmos.lib.script.ScriptWebSocket> websocket(com.rieno.gadgetsandgizmos.lib.script.ScriptWebSocket.Request req){ return fallback.websocket(req); }
    @Override public String resource(String path){
        var current = context;
        if(closed || current == null) return null;
        String bundled = fallback.resource(path); if(bundled != null) return bundled;
        if(!path.startsWith("rom/") || path.contains("..") || path.contains("\\")) return null;
        var global = (ComputerCraftEnvironment)current.globalEnvironment();
        try(var stream = global.createResourceFile("computercraft", "lua/" + path)){
            if(stream == null) return null;
            byte[] bytes = stream.readNBytes(262145);
            return bytes.length > 262144 ? null : new String(bytes, StandardCharsets.UTF_8);
        }catch(java.io.IOException ex){ return null; }
    }
    private static synchronized void register(ComputerCraftLuaJHost host){
        if(!installed){
            installed = true;
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStoppedEvent evt) -> {
                var hosts = ACTIVE.remove(evt.getServer());
                if(hosts != null) for(var bridge : List.copyOf(hosts)) bridge.close();
            });
        }
        ACTIVE.computeIfAbsent(host.server, ignored -> ConcurrentHashMap.newKeySet()).add(host);
    }
    @Override public void close(){
        if(closed) return;
        closed = true;
        if(server != null){
            var hosts = ACTIVE.get(server);
            if(hosts != null){ hosts.remove(this); if(hosts.isEmpty()) ACTIVE.remove(server, hosts); }
        }
        try{ stop(); }finally{ fallback.close(); }
    }
    private void stop(){
        var previousComputer = computer;
        var previousContext = context;
        var previousShutdown = shutdown;
        computer = null; context = null; scheduler = null; ready = false;
        var error = new ScriptException("Addon bridge restarted or closed");
        pending.values().forEach(call -> call.completeExceptionally(error)); pending.clear(); commands.clear(); events.clear();
        if(environment != null && !environment.isDone()) environment.completeExceptionally(error);
        if(previousComputer != null) previousComputer.unload();
        if(previousContext != null) com.rieno.gadgetsandgizmos.lib.lifecycle.AsyncResourceClose.submit(() -> {
            if(previousComputer != null && previousShutdown != null) try{ previousShutdown.get(1, TimeUnit.SECONDS); }
            catch(java.util.concurrent.ExecutionException | java.util.concurrent.TimeoutException ignored){}
            previousContext.ensureClosed(5, TimeUnit.SECONDS);
        }).exceptionally(failure -> {
            com.mojang.logging.LogUtils.getLogger().warn("Failed to finish CC:Tweaked addon bridge shutdown", failure);
            return null;
        });
    }

    // Decode only bounded primitives, tables and private function references
    private Object decode(Object value, int depth, int[] count){
        if(depth > 16 || ++count[0] > 4096) throw new ScriptException("Addon result exceeds the table limit");
        if(!(value instanceof Map<?, ?> data)) return value;
        if("function".equals(data.get("kind"))){
            long ref = ((Number)data.get("ref")).longValue();
            return (ScriptCallable)args -> request(Map.of("kind", "function", "ref", ref, "args", arguments(args)));
        }
        if("table".equals(data.get("kind"))){
            Map<Object, Object> result = new LinkedHashMap<>();
            if(data.get("entries") instanceof Map<?, ?> entries) for(Object entry : entries.values()){
                var pair = (Map<?, ?>)entry;
                result.put(pair.get(1.0), decode(pair.get(2.0), depth + 1, count));
            }
            return result;
        }
        return null;
    }
    private Object[] values(Map<?, ?> values){
        int length = values.get("n") instanceof Number countValue ? countValue.intValue() : 0;
        if(length < 0 || length > 4096) throw new ScriptException("Invalid addon result count");
        Object[] result = new Object[length]; int[] count = {0};
        for(int idx = 0; idx < length; idx++) result[idx] = decode(values.get((double)idx + 1), 0, count);
        return result;
    }
    public final class Bridge implements ILuaAPI{
        private final CompletableFuture<Void> ownerShutdown = shutdown;
        @Override public void shutdown(){ if(ownerShutdown != null) ownerShutdown.complete(null); }
        private final Computer owner = computer;
        private final CompletableFuture<ScriptEnvironment> ownerEnvironment = environment;
        private boolean valid(){ return !closed && owner != null && owner == computer; }
        @Override public String[] getNames(){ return new String[]{"__gng_addon"}; }
        @LuaFunction public List<String> apis(){ return valid() ? apiNames : List.of(); }
        @LuaFunction public List<String> modules(){ return valid() ? List.copyOf(modules) : List.of(); }
        @LuaFunction public Map<String, Object> next(){ return valid() ? commands.poll() : null; }
        @LuaFunction public void ready(Map<?, ?> globals, Map<?, ?> loaded){
            if(!valid()) return;
            try{
                Map<String, Object> apis = new LinkedHashMap<>(), imports = new LinkedHashMap<>();
                globals.forEach((name, value) -> apis.put((String)name, decode(value, 0, new int[]{0})));
                loaded.forEach((name, value) -> imports.put((String)name, decode(value, 0, new int[]{0})));
                ownerEnvironment.complete(new ScriptEnvironment(apis, imports));
            }catch(RuntimeException ex){ ownerEnvironment.completeExceptionally(ex); }
        }
        @LuaFunction public void complete(long id, boolean success, Map<?, ?> values){
            if(!valid()) return;
            var call = pending.remove(id); if(call == null) return;
            try{
                Object[] result = values(values);
                if(success) call.complete(result);
                else call.completeExceptionally(new ScriptException(result.length == 0 ? "Addon call failed" : Objects.toString(result[0])));
            }catch(RuntimeException ex){ call.completeExceptionally(ex); }
        }
        @LuaFunction public void event(String name, dan200.computercraft.api.lua.IArguments args) throws dan200.computercraft.api.lua.LuaException{
            if(!valid()) return;
            if(events.size() >= MAX_PENDING || name.equals("__gng_addon_call") || name.equals("task_complete") || name.equals("timer")) return;
            Object[] event = new Object[args.count()]; event[0] = name;
            for(int idx = 1; idx < args.count(); idx++) event[idx] = args.get(idx);
            events.add(event);
        }
    }
}
