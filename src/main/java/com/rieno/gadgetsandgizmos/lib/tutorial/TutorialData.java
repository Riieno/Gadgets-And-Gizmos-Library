package com.rieno.gadgetsandgizmos.lib.tutorial;
import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.mojang.logging.LogUtils;
import com.rieno.gadgetsandgizmos.lib.network.PayloadTransferChannel;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
// Load datapack content and synchronize it without referencing client classes on the server.
public final class TutorialData{
    private static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath("gadgetsngizmos", "guided_tutorials");
    private static final PayloadTransferChannel CHANNEL = new PayloadTransferChannel(ResourceLocation.fromNamespaceAndPath("gadgetsngizmos", "guided_tutorial_transfer"));
    private static final ResourceLocation SCHEMATICS_ID = ResourceLocation.fromNamespaceAndPath("gadgetsngizmos", "guided_tutorial_schematics");
    // Schematics live in data/<namespace>/guided_tutorial_schematics/<path>.nbt as compressed structure files
    public static final String SCHEMATIC_FOLDER = "guided_tutorial_schematics";
    private static final int MAX_SCHEMATICS = 64, MAX_SCHEMATIC_BYTES = 2*1024*1024, MAX_SCHEMATIC_TOTAL = 8*1024*1024;
    private static volatile Map<ResourceLocation, GuidedTutorial> server = Map.of(), client = Map.of();
    private static volatile Map<ResourceLocation, byte[]> serverSchematics = Map.of();
    private static volatile Map<ResourceLocation, TutorialSchematic> clientSchematics = Map.of();
    private TutorialData(){}
    @SuppressWarnings("unchecked")
    public static Map<ResourceLocation, GuidedTutorial> clientTutorials(){
        return TutorialRuntime.active() ? client : (Map<ResourceLocation, GuidedTutorial>)TutorialRuntimeBridge.local(TutorialRuntimeBridge.call("tutorial.TutorialData", "clientTutorials"));
    }
    private static volatile Map<ResourceLocation, TutorialSchematic> localSchematics = Map.of();
    // Synchronized schematics, with any local authoring schematics taking precedence
    @SuppressWarnings("unchecked")
    public static Map<ResourceLocation, TutorialSchematic> clientSchematics(){
        if(!TutorialRuntime.active()) return (Map<ResourceLocation, TutorialSchematic>)TutorialRuntimeBridge.local(TutorialRuntimeBridge.call("tutorial.TutorialData", "clientSchematics"));
        if(localSchematics.isEmpty()) return clientSchematics;
        var merged = new LinkedHashMap<>(clientSchematics);
        merged.putAll(localSchematics);
        return merged;
    }
    public static TutorialSchematic clientSchematic(ResourceLocation id){
        if(!TutorialRuntime.active()) return (TutorialSchematic)TutorialRuntimeBridge.local(TutorialRuntimeBridge.call("tutorial.TutorialData", "clientSchematic", id));
        if(id == null) return null;
        var local = localSchematics.get(id);
        return local != null ? local : clientSchematics.get(id);
    }
    // Authoring tools offer schematics that are not in a datapack yet; they survive disconnects and replace earlier ones
    public static void setLocalSchematics(Map<ResourceLocation, TutorialSchematic> schematics){
        if(!TutorialRuntime.active()){ TutorialRuntimeBridge.call("tutorial.TutorialData", "setLocalSchematics", schematics); return; }
        localSchematics = Map.copyOf(schematics);
    }
    @SuppressWarnings("unchecked")
    public static Map<ResourceLocation, TutorialSchematic> localSchematics(){ return TutorialRuntime.active() ? localSchematics :
            (Map<ResourceLocation, TutorialSchematic>)TutorialRuntimeBridge.local(TutorialRuntimeBridge.call("tutorial.TutorialData", "localSchematics")); }
    private static volatile TutorialHistoryStore.Scope clientHistoryScope;
    public static TutorialHistoryStore.Scope clientHistoryScope(){ return TutorialRuntime.active() ? clientHistoryScope :
            (TutorialHistoryStore.Scope)TutorialRuntimeBridge.local(TutorialRuntimeBridge.callOptional("tutorial.TutorialData", "clientHistoryScope")); }
    public static void clearClient(){ client = Map.of(); clientSchematics = Map.of(); clientHistoryScope = null; }

    // Forgetting first-open history: a server asks a player's client, which owns the history file
    public interface HistoryReset{
        // tutorial is null to forget every tutorial
        void reset(net.minecraft.server.level.ServerPlayer player, @org.jetbrains.annotations.Nullable ResourceLocation tutorial);
        java.util.Collection<ResourceLocation> tutorials();
    }
    private static final ResourceLocation RESET_ID = ResourceLocation.fromNamespaceAndPath("gadgetsngizmos", "guided_tutorial_reset");
    private static volatile HistoryReset historyReset = new HistoryReset(){
        @Override public void reset(net.minecraft.server.level.ServerPlayer player, ResourceLocation tutorial){
            net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(player, new Reset(java.util.Optional.ofNullable(tutorial)));
        }
        @Override public java.util.Collection<ResourceLocation> tutorials(){ return server.keySet(); }
    };
    private static volatile java.util.function.Consumer<ResourceLocation> clientReset = ignored -> {};
    // Make a player's client forget its tutorial history so first-open tutorials start again; null resets every tutorial
    public static void resetHistory(net.minecraft.server.level.ServerPlayer player, @org.jetbrains.annotations.Nullable ResourceLocation tutorial){
        if(!TutorialRuntime.active()){ TutorialRuntimeBridge.call("tutorial.TutorialData", "resetHistory", player, tutorial); return; }
        historyReset.reset(player, tutorial);
    }
    // Tutorials loaded on the server, for command suggestions
    @SuppressWarnings("unchecked")
    public static java.util.Collection<ResourceLocation> serverTutorialIds(){ return TutorialRuntime.active() ? historyReset.tutorials() :
            (java.util.Collection<ResourceLocation>)TutorialRuntimeBridge.call("tutorial.TutorialData", "serverTutorialIds"); }
    // Another tutorial runtime that owns the history while installed takes resets over
    public static void setHistoryReset(HistoryReset next){ if(next != null && next.getClass().getName().startsWith(TutorialRuntime.root(TutorialRuntime.STANDALONE)) && !TutorialRuntime.active(TutorialRuntime.STANDALONE)) return; historyReset = java.util.Objects.requireNonNull(next); }
    // Installed by the client runtime: what a reset request does on this client
    public static void onClientReset(java.util.function.Consumer<ResourceLocation> handler){ clientReset = java.util.Objects.requireNonNull(handler); }
    public static void register(IEventBus bus){
        TutorialRuntimeBridge.linkHistory();
        bus.addListener((RegisterPayloadHandlersEvent evt) -> {
            var registrar = evt.registrar("guided_tutorials_1");
            CHANNEL.register(registrar);
            registrar.optional().playToClient(HistoryScope.TYPE, HistoryScope.CODEC, (payload, ctx) ->
                    ctx.enqueueWork(() -> receiveHistoryScope(payload.scope())));
            CHANNEL.playToClient(registrar, Sync.TYPE, Sync.CODEC, (payload, ctx) ->
                    ctx.enqueueWork(() -> receiveJsonCatalog(payload.tutorials())));
            registrar.playToClient(Reset.TYPE, Reset.CODEC, (payload, ctx) -> ctx.enqueueWork(() -> receiveReset(payload.tutorial().orElse(null))));
            CHANNEL.playToClient(registrar, SchematicSync.TYPE, SchematicSync.CODEC, (payload, ctx) ->
                    ctx.enqueueWork(() -> receiveSchematicBytes(payload.schematics())));
        });
        if(!TutorialRuntime.active()) return;
        NeoForge.EVENT_BUS.addListener((AddReloadListenerEvent evt) -> { evt.addListener(new Loader()); evt.addListener(new SchematicLoader()); });
        NeoForge.EVENT_BUS.addListener((OnDatapackSyncEvent evt) -> evt.getRelevantPlayers().forEach(player -> {
            if(player.connection.hasChannel(HistoryScope.TYPE)){
                var scope = new TutorialHistoryStore.Scope(TutorialWorldIdentity.get(player.server, "gadgetsngizmos"), player.getUUID());
                net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(player, new HistoryScope(scope));
            }
            CHANNEL.sendToPlayer(player, new Sync(jsonCatalog(server)));
            CHANNEL.sendToPlayer(player, new SchematicSync(serverSchematics));
        }));
    }

    public static void receiveHistoryScope(TutorialHistoryStore.Scope scope){
        if(!TutorialRuntime.active()){ TutorialRuntimeBridge.callOptional("tutorial.TutorialData", "receiveHistoryScope", scope); return; }
        clientHistoryScope = scope;
    }

    // Every registered wire namespace forwards unchanged JSON to the elected implementation before parsing it.
    public static Map<ResourceLocation, String> jsonCatalog(Map<ResourceLocation, ?> tutorials){ return TutorialRuntimeWire.jsonCatalog(tutorials); }
    public static void receiveJsonCatalog(Map<ResourceLocation, String> tutorials){
        if(!TutorialRuntime.active()){ TutorialRuntimeBridge.call("tutorial.TutorialData", "receiveJsonCatalog", tutorials); return; }
        if(tutorials.size() > 256 || tutorials.values().stream().mapToLong(json -> json.getBytes(java.nio.charset.StandardCharsets.UTF_8).length).sum() > 4L*1024*1024)
            throw new IllegalArgumentException("Tutorial catalog exceeds its limits");
        var parsed = new LinkedHashMap<ResourceLocation, GuidedTutorial>();
        tutorials.forEach((id, json) -> parsed.put(id, GuidedTutorial.fromJson(json)));
        client = Map.copyOf(parsed);
    }
    public static void receiveSchematicBytes(Map<ResourceLocation, byte[]> schematics){
        if(!TutorialRuntime.active()){ TutorialRuntimeBridge.call("tutorial.TutorialData", "receiveSchematicBytes", schematics); return; }
        clientSchematics = parseSchematics(schematics);
    }
    public static void receiveReset(ResourceLocation tutorial){
        if(!TutorialRuntime.active()){ TutorialRuntimeBridge.call("tutorial.TutorialData", "receiveReset", tutorial); return; }
        clientReset.accept(tutorial);
    }

    // Read a compressed or raw NBT schematic within the per-file limit
    public static CompoundTag readSchematic(byte[] bytes) throws IOException{
        if(bytes.length > MAX_SCHEMATIC_BYTES) throw new IOException("Schematic exceeds 2 MiB");
        var budget = NbtAccounter.create(64L*1024*1024);
        var in = new ByteArrayInputStream(bytes);
        if(bytes.length >= 2 && (bytes[0] & 255) == 0x1F && (bytes[1] & 255) == 0x8B) return NbtIo.readCompressed(in, budget);
        return NbtIo.read(new java.io.DataInputStream(in), budget);
    }
    // Structure (.nbt) and Toolgun (.excraft) schematics
    public static boolean schematicFile(String name){
        String lower = name.toLowerCase(java.util.Locale.ROOT);
        return lower.endsWith(".nbt") || lower.endsWith(".excraft");
    }
    private static Map<ResourceLocation, TutorialSchematic> parseSchematics(Map<ResourceLocation, byte[]> raw){
        var parsed = new LinkedHashMap<ResourceLocation, TutorialSchematic>();
        raw.forEach((id, bytes) -> {
            try{ parsed.put(id, TutorialSchematic.fromTag(id, readSchematic(bytes))); }
            catch(IOException | RuntimeException err){ LogUtils.getLogger().error("Invalid guided tutorial schematic {}", id, err); }
        });
        return Map.copyOf(parsed);
    }

    // Keep the compressed bytes so clients receive the file exactly as packed
    private static final class SchematicLoader extends SimplePreparableReloadListener<Map<ResourceLocation, byte[]>>{
        @Override protected Map<ResourceLocation, byte[]> prepare(ResourceManager resources, ProfilerFiller profiler){
            var loaded = new LinkedHashMap<ResourceLocation, byte[]>();
            int total = 0;
            for(var entry : resources.listResources(SCHEMATIC_FOLDER, path -> schematicFile(path.getPath())).entrySet()){
                var file = entry.getKey();
                var id = file.withPath(file.getPath().substring(SCHEMATIC_FOLDER.length() + 1, file.getPath().lastIndexOf('.')));
                try(var in = entry.getValue().open()){
                    byte[] bytes = in.readNBytes(MAX_SCHEMATIC_BYTES + 1);
                    if(loaded.size() >= MAX_SCHEMATICS) throw new IOException("Schematic catalog exceeds " + MAX_SCHEMATICS + " entries");
                    if(total + bytes.length > MAX_SCHEMATIC_TOTAL) throw new IOException("Schematic catalog exceeds 8 MiB");
                    TutorialSchematic.fromTag(id, readSchematic(bytes));
                    loaded.put(id, bytes);
                    total += bytes.length;
                }catch(IOException | RuntimeException err){ LogUtils.getLogger().error("Invalid guided tutorial schematic {}", id, err); }
            }
            // A common mistake: schematics placed beside the tutorial JSON are never loaded
            for(var misplaced : resources.listResources("guided_tutorials", path -> schematicFile(path.getPath())).keySet())
                LogUtils.getLogger().warn("Guided tutorial schematic {} is inside guided_tutorials and is ignored; move it to data/{}/{}/",
                        misplaced, misplaced.getNamespace(), SCHEMATIC_FOLDER);
            return loaded;
        }
        @Override protected void apply(Map<ResourceLocation, byte[]> loaded, ResourceManager resources, ProfilerFiller profiler){
            serverSchematics = Map.copyOf(loaded);
        }
    }
    private static final class Loader extends SimpleJsonResourceReloadListener{
        private Loader(){ super(new Gson(), "guided_tutorials"); }
        @Override protected void apply(Map<ResourceLocation, JsonElement> data, ResourceManager resources, ProfilerFiller profiler){
            var loaded = new LinkedHashMap<ResourceLocation, GuidedTutorial>();
            int[] bytes = {0};
            data.forEach((id, json) -> {
                try{
                    if(loaded.size() >= 256) throw new IllegalArgumentException("Tutorial catalog exceeds 256 entries");
                    var tutorial = GuidedTutorial.fromJson(json.toString());
                    String source = tutorial.toJson();
                    int size = source.getBytes(java.nio.charset.StandardCharsets.UTF_8).length;
                    if(bytes[0] + size > 4*1024*1024) throw new IllegalArgumentException("Tutorial catalog exceeds 4 MiB");
                    loaded.put(id, tutorial); bytes[0] += size;
                }catch(RuntimeException err){ LogUtils.getLogger().error("Invalid guided tutorial {}", id, err); }
            });
            server = Map.copyOf(loaded);
        }
    }
    private record Sync(Map<ResourceLocation, String> tutorials) implements CustomPacketPayload{
        private static final Type<Sync> TYPE = new Type<>(ID);
        private static final StreamCodec<RegistryFriendlyByteBuf, Sync> CODEC = StreamCodec.of((buf, payload) -> {
            buf.writeVarInt(payload.tutorials.size());
            payload.tutorials.forEach((id, data) -> { buf.writeResourceLocation(id); buf.writeUtf(data, 262144); });
        }, buf -> {
            int count = buf.readVarInt();
            if(count < 0 || count > 256) throw new IllegalArgumentException("Invalid tutorial count");
            var loaded = new LinkedHashMap<ResourceLocation, String>();
            for(int idx = 0; idx < count; idx++) loaded.put(buf.readResourceLocation(), buf.readUtf(262144));
            return new Sync(Map.copyOf(loaded));
        });
        @Override public Type<? extends CustomPacketPayload> type(){ return TYPE; }
    }
    private record HistoryScope(TutorialHistoryStore.Scope scope) implements CustomPacketPayload{
        private static final Type<HistoryScope> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("gadgetsngizmos", "guided_tutorial_history_scope"));
        private static final StreamCodec<RegistryFriendlyByteBuf, HistoryScope> CODEC = StreamCodec.of(
                (buf, payload) -> { buf.writeUUID(payload.scope.world()); buf.writeUUID(payload.scope.player()); },
                buf -> new HistoryScope(new TutorialHistoryStore.Scope(buf.readUUID(), buf.readUUID())));
        @Override public Type<? extends CustomPacketPayload> type(){ return TYPE; }
    }
    private record Reset(java.util.Optional<ResourceLocation> tutorial) implements CustomPacketPayload{
        private static final Type<Reset> TYPE = new Type<>(RESET_ID);
        private static final StreamCodec<RegistryFriendlyByteBuf, Reset> CODEC = StreamCodec.of(
                (buf, payload) -> buf.writeOptional(payload.tutorial, (out, id) -> out.writeResourceLocation(id)),
                buf -> new Reset(buf.readOptional(in -> in.readResourceLocation())));
        @Override public Type<? extends CustomPacketPayload> type(){ return TYPE; }
    }
    private record SchematicSync(Map<ResourceLocation, byte[]> schematics) implements CustomPacketPayload{
        private static final Type<SchematicSync> TYPE = new Type<>(SCHEMATICS_ID);
        private static final StreamCodec<RegistryFriendlyByteBuf, SchematicSync> CODEC = StreamCodec.of((buf, payload) -> {
            buf.writeVarInt(payload.schematics.size());
            payload.schematics.forEach((id, bytes) -> { buf.writeResourceLocation(id); buf.writeByteArray(bytes); });
        }, buf -> {
            int count = buf.readVarInt();
            if(count < 0 || count > MAX_SCHEMATICS) throw new IllegalArgumentException("Invalid schematic count");
            var loaded = new LinkedHashMap<ResourceLocation, byte[]>();
            for(int idx = 0; idx < count; idx++) loaded.put(buf.readResourceLocation(), buf.readByteArray(MAX_SCHEMATIC_BYTES));
            return new SchematicSync(Map.copyOf(loaded));
        });
        @Override public Type<? extends CustomPacketPayload> type(){ return TYPE; }
    }
}
