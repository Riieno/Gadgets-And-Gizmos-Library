package com.rieno.gadgetsandgizmos.lib.network;

/*--------------------------------------------------------##---------------------------------------------------------

=======================================================================================================================
                                                        IMPORTS
=======================================================================================================================

------------------------------------------------------------##-----------------------------------------------------*/

import io.netty.buffer.Unpooled;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.Connection;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.handling.IPayloadHandler;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import java.util.function.Supplier;

// Serialize registered payloads into bounded chunks and pace each connection across ticks
public final class PayloadTransferChannel{
    private static final java.util.List<PayloadTransferChannel> CHANNELS = new CopyOnWriteArrayList<>();
    private static final java.util.List<java.util.function.BooleanSupplier> SEND_GUARDS = new CopyOnWriteArrayList<>();
    private static final java.util.concurrent.ThreadPoolExecutor ENCODERS = new java.util.concurrent.ThreadPoolExecutor(
            2, 2, 30, java.util.concurrent.TimeUnit.SECONDS, new java.util.concurrent.ArrayBlockingQueue<>(64), task -> {
                Thread thread = new Thread(task, "Graph payload encoder"); thread.setDaemon(true); return thread;
            }, new java.util.concurrent.ThreadPoolExecutor.AbortPolicy());
    private final CustomPacketPayload.Type<Chunk> type;
    private final Map<ResourceLocation, Route<?>> routes = new ConcurrentHashMap<>();
    // Keep sending and receiving state isolated by the actual connection
    private final Map<Connection, Outgoing> outgoing = new ConcurrentHashMap<>();
    private final Map<Connection, Incoming> incoming = new ConcurrentHashMap<>();

    // Use the consuming mod's namespace for its transfer protocol
    public PayloadTransferChannel(ResourceLocation id){ type = new CustomPacketPayload.Type<>(id); CHANNELS.add(this); }

    // Register the shared chunk envelope alongside the consuming mod's normal packets
    public void register(PayloadRegistrar registrar){
        registrar.playBidirectional(type, StreamCodec.of(this::encodeChunk, this::decodeChunk), this::handle);
    }

    // Preserve normal handlers and their authorization for serverbound transfers
    public <T extends CustomPacketPayload> void playToServer(PayloadRegistrar registrar, CustomPacketPayload.Type<T> id,
            StreamCodec<? super RegistryFriendlyByteBuf, T> codec, IPayloadHandler<T> handler){
        routes.put(id.id(), new Route<>(codec, handler, PacketFlow.SERVERBOUND));
        registrar.playToServer(id, codec, handler);
    }

    // Keep client payload registration under the consuming mod's ownership
    public <T extends CustomPacketPayload> void playToClient(PayloadRegistrar registrar, CustomPacketPayload.Type<T> id,
            StreamCodec<? super RegistryFriendlyByteBuf, T> codec, IPayloadHandler<T> handler){
        routes.put(id.id(), new Route<>(codec, handler, PacketFlow.CLIENTBOUND));
        registrar.playToClient(id, codec, handler);
    }

    // Retain small messages on the original protocol and queue larger messages in order
    public void sendToPlayer(ServerPlayer player, CustomPacketPayload payload){
        send(player.connection.getConnection(), player.registryAccess(), payload, PacketFlow.CLIENTBOUND,
                val -> PacketDistributor.sendToPlayer(player, val), null);
    }

    // Avoid queuing another large baseline while the same target is still transferring
    void sendToPlayer(ServerPlayer player, CustomPacketPayload payload, Object key){
        send(player.connection.getConnection(), player.registryAccess(), payload, PacketFlow.CLIENTBOUND,
                val -> PacketDistributor.sendToPlayer(player, val), key);
    }

    // Test pending baselines before constructing their full NBT snapshots
    public boolean isPending(ServerPlayer player, Object key){
        Outgoing queue = outgoing.get(player.connection.getConnection());
        if(queue == null) return false;
        synchronized(queue){ return queue.pending.stream().anyMatch(transfer -> key.equals(transfer.key)); }
    }

    /** Check before constructing a snapshot; deferred callers must keep their publication cursor unchanged. */
    public boolean canSendToPlayer(ServerPlayer player, Object key){
        Outgoing queue = outgoing.get(player.connection.getConnection());
        if(queue == null) return true;
        synchronized(queue){ return queue.budget.ready(key) && queue.bytes < PayloadTransferBuffer.MAX_BYTES; }
    }

    /** Check the full encoding reservation before constructing or advancing an asynchronous publication. */
    public boolean canSendToPlayerAsync(ServerPlayer player, Object key){
        Outgoing queue = outgoing.get(player.connection.getConnection());
        if(queue == null) return true;
        synchronized(queue){ return queue.bytes < PayloadTransferBuffer.MAX_BYTES && queue.budget.canReserve(key, PayloadTransferBuffer.MAX_BYTES); }
    }

    /** Accept one ordered update or return false under backpressure without losing it or throwing queue-full. */
    public boolean trySendToPlayer(ServerPlayer player, Object key, Supplier<? extends CustomPacketPayload> payload){
        Objects.requireNonNull(key, "key");
        if(!canSendToPlayer(player, key)) return false;
        return send(player.connection.getConnection(), player.registryAccess(), payload.get(), PacketFlow.CLIENTBOUND,
                val -> PacketDistributor.sendToPlayer(player, val), key, true);
    }

    /** Encode detached, immutable payloads on bounded workers. Codecs may only inspect payload data and frozen registries.
     * Admission reserves one publication slot; completion, failure and ordered dispatch return to the owning server thread.
     * The caller can commit its cursor on admission, and must reset its reader if the failure callback runs.
     */
    public boolean trySendToPlayerAsync(ServerPlayer player, Object key, Supplier<? extends CustomPacketPayload> payload, Runnable failure){
        return trySendToPlayerAsync(player, key, payload, value -> value, failure);
    }

    /** Capture detached data on the owner thread; build and encode its payload on a bounded worker.
     * The builder must only use its captured immutable data. Its state must be private to this publication key.
     */
    public <S> boolean trySendToPlayerAsync(ServerPlayer player, Object key, Supplier<S> capture,
            java.util.function.Function<S, ? extends CustomPacketPayload> build, Runnable failure){
        Objects.requireNonNull(key); Objects.requireNonNull(failure); Objects.requireNonNull(capture); Objects.requireNonNull(build);
        var connection = player.connection.getConnection(); var server = player.server;
        var queue = outgoing.computeIfAbsent(connection, ignored -> new Outgoing()); UUID token = UUID.randomUUID();
        synchronized(queue){
            if(queue.bytes >= PayloadTransferBuffer.MAX_BYTES || !queue.budget.reserve(key, PayloadTransferBuffer.MAX_BYTES)) return false;
            queue.encoding.put(key, token);
        }
        try{
            var detached = capture.get(); var registries = player.registryAccess();
            ENCODERS.execute(() -> {
                byte[] bytes = null; Throwable error = null; ResourceLocation routeId = null;
                try{
                    var payload = build.apply(detached); routeId = payload.type().id(); var route = routes.get(routeId);
                    if(route == null || route.flow != PacketFlow.CLIENTBOUND) throw new IllegalArgumentException("Unregistered asynchronous payload");
                    var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(256, PayloadTransferBuffer.MAX_BYTES), registries);
                    try{ route.encode(buf, payload); bytes = new byte[buf.readableBytes()]; buf.readBytes(bytes); }
                    finally{ buf.release(); }
                }catch(Throwable err){ error = err; }
                byte[] encoded = bytes; Throwable encodingError = error; ResourceLocation encodedRoute = routeId;
                if(server.isStopped()) return;
                server.execute(() -> {
                    synchronized(queue){
                        if(outgoing.get(connection) != queue || !connection.isConnected() || !token.equals(queue.encoding.get(key))) return;
                        queue.encoding.remove(key); queue.budget.release(key);
                        if(encodingError != null){ failure.run(); return; }
                        var transfer = new Transfer(encodedRoute, encoded, value -> PacketDistributor.sendToPlayer(player, value), key);
                        if(!queue.budget.reserve(transfer.reservation, encoded.length)){ failure.run(); return; }
                        // Always send the encoded envelope, including small batches, so its codec never runs twice.
                        queue.pending.add(transfer); queue.bytes += encoded.length;
                    }
                });
            });
            return true;
        }catch(java.util.concurrent.RejectedExecutionException err){
            synchronized(queue){ queue.encoding.remove(key); queue.budget.release(key); }
            return false;
        }catch(RuntimeException err){
            synchronized(queue){ queue.encoding.remove(key); queue.budget.release(key); }
            throw err;
        }
    }

    /** Remove unstarted updates when their owning menu closes. A started transfer must finish in order. */
    public void cancelPending(ServerPlayer player, Object key){
        Outgoing queue = outgoing.get(player.connection.getConnection());
        if(queue == null) return;
        synchronized(queue){
            if(queue.encoding.remove(key) != null) queue.budget.release(key);
            queue.pending.removeIf(transfer -> {
                if(transfer.offset != 0 || !key.equals(transfer.key)) return false;
                queue.bytes -= transfer.bytes.length;
                queue.budget.release(transfer.reservation);
                return true;
            });
        }
    }

    // Hold back client sends while the guard is true, as the library's own tutorial isolation does; used by another
    // mod's tutorial sandbox so queued transfers never leave it
    public static void addSendGuard(java.util.function.BooleanSupplier guard){ SEND_GUARDS.add(guard); }

    // Supply the active client connection without loading client classes on a server
    public void sendToServer(Connection connection, RegistryAccess registries, CustomPacketPayload payload){
        if(com.rieno.gadgetsandgizmos.lib.tutorial.TutorialIsolation.active()) return;
        for(var guard : SEND_GUARDS) if(guard.getAsBoolean()) return;
        send(connection, registries, payload, PacketFlow.SERVERBOUND, PacketDistributor::sendToServer, null);
    }

    // Flush two bounded chunks per connection per tick, preserving transfer order
    public static void flush(Connection connection){
        for(var channel : CHANNELS){
            Outgoing queue = channel.outgoing.get(connection);
            if(queue != null){
                synchronized(queue){
                    for(int i = 0; i < 2 && !queue.pending.isEmpty(); i++){
                        Transfer transfer = queue.pending.peek();
                        int end = Math.min(transfer.bytes.length, transfer.offset + PayloadTransferBuffer.CHUNK_BYTES);
                        transfer.sender.accept(new Chunk(channel.type, transfer.route, transfer.id, transfer.bytes.length,
                                transfer.offset, Arrays.copyOfRange(transfer.bytes, transfer.offset, end)));
                        transfer.offset = end;
                        if(end == transfer.bytes.length){ queue.pending.remove(); queue.bytes -= end; queue.budget.release(transfer.reservation); }
                    }
                }
            }
            Incoming assembly = channel.incoming.get(connection);
            if(assembly != null && System.nanoTime() - assembly.lastReceive > PayloadTransferBuffer.TIMEOUT_NANOS)
                channel.incoming.remove(connection, assembly);
        }
    }

    // Service only players owned by the server that just ticked
    public static void flush(MinecraftServer server){
        for(ServerPlayer player : server.getPlayerList().getPlayers()) flush(player.connection.getConnection());
        for(var channel : CHANNELS){
            channel.outgoing.keySet().removeIf(connection -> !connection.isConnected());
            channel.incoming.keySet().removeIf(connection -> !connection.isConnected());
        }
    }

    // Release queued bytes when a connection leaves a world
    public static void clear(Connection connection){
        for(var channel : CHANNELS){ channel.outgoing.remove(connection); channel.incoming.remove(connection); }
    }

    // Release server-owned state even when a stopped server will never tick again
    public static void clear(MinecraftServer server){
        for(var channel : CHANNELS){
            var connections = new java.util.HashSet<>(channel.outgoing.keySet());
            connections.addAll(channel.incoming.keySet());
            for(Connection connection : connections){
                if(!connection.isConnected() || connection.getPacketListener() instanceof
                        net.minecraft.server.network.ServerGamePacketListenerImpl listener && listener.player.server == server) clear(connection);
            }
        }
    }

/*--------------------------------------------------------##---------------------------------------------------------

=======================================================================================================================
                                                        HELPERS
=======================================================================================================================

------------------------------------------------------------##-----------------------------------------------------*/

    // Serialize on the owning thread before the mutable source can change
    private void send(Connection connection, RegistryAccess registries, CustomPacketPayload payload,
            PacketFlow flow, Consumer<CustomPacketPayload> sender, Object key){
        send(connection, registries, payload, flow, sender, key, false);
    }

    private boolean send(Connection connection, RegistryAccess registries, CustomPacketPayload payload,
            PacketFlow flow, Consumer<CustomPacketPayload> sender, Object key, boolean defer){
        Route<?> route = routes.get(payload.type().id());
        if(route == null){ sender.accept(payload); return true; }
        if(route.flow != flow) throw new IllegalArgumentException("Invalid payload direction");
        RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(
                Unpooled.buffer(256, PayloadTransferBuffer.MAX_BYTES), registries);
        byte[] bytes;
        try{ route.encode(buf, payload); bytes = new byte[buf.readableBytes()]; buf.readBytes(bytes); }
        finally{ buf.release(); }
        Outgoing queue = outgoing.computeIfAbsent(connection, ignored -> new Outgoing());
        synchronized(queue){
            if(key != null && !queue.budget.ready(key)) return false;
            if(queue.pending.isEmpty() && bytes.length <= PayloadTransferBuffer.CHUNK_BYTES){ sender.accept(payload); return true; }
            if(queue.bytes > PayloadTransferBuffer.MAX_BYTES * 2 - bytes.length){
                if(defer) return false;
                throw new IllegalArgumentException("Payload transfer queue is full");
            }
            Transfer transfer = new Transfer(payload.type().id(), bytes, sender, key);
            if(!queue.budget.reserve(transfer.reservation, bytes.length)){
                if(defer) return false;
                throw new IllegalArgumentException("Payload transfer queue is full");
            }
            queue.pending.add(transfer);
            queue.bytes += bytes.length;
            return true;
        }
    }

    // Dispatch a complete decoded payload through its original game-thread handler
    private void handle(Chunk chunk, IPayloadContext ctx){
        ctx.enqueueWork(() -> {
            Route<?> route = routes.get(chunk.route);
            if(route == null || route.flow != ctx.flow()) throw new IllegalArgumentException("Unregistered payload transfer");
            Incoming assembly = incoming.computeIfAbsent(ctx.connection(), ignored -> new Incoming(chunk.route));
            if(!assembly.route.equals(chunk.route)) throw new IllegalArgumentException("Overlapping payload routes");
            assembly.lastReceive = System.nanoTime();
            byte[] bytes = assembly.buffer.receive(chunk.id, chunk.total, chunk.offset, chunk.data, assembly.lastReceive);
            if(bytes == null) return;
            incoming.remove(ctx.connection());
            RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.wrappedBuffer(bytes), ctx.player().registryAccess());
            try{ route.handle(buf, ctx); }
            finally{ buf.release(); }
        });
    }

    // Encode one independently sized slice of the serialized packet
    private void encodeChunk(RegistryFriendlyByteBuf buf, Chunk chunk){
        buf.writeResourceLocation(chunk.route); buf.writeUUID(chunk.id);
        buf.writeVarInt(chunk.total); buf.writeVarInt(chunk.offset); buf.writeByteArray(chunk.data);
    }

    // Bound byte allocation before the packet reaches a game-thread assembly
    private Chunk decodeChunk(RegistryFriendlyByteBuf buf){
        return new Chunk(type, buf.readResourceLocation(), buf.readUUID(), buf.readVarInt(), buf.readVarInt(),
                buf.readByteArray(PayloadTransferBuffer.CHUNK_BYTES));
    }

    // Carry transport metadata without retaining the source packet
    private record Chunk(CustomPacketPayload.Type<Chunk> type, ResourceLocation route, UUID id,
                         int total, int offset, byte[] data) implements CustomPacketPayload{}

    // Retain the typed codec and its authorized direction
    private record Route<T extends CustomPacketPayload>(StreamCodec<? super RegistryFriendlyByteBuf, T> codec,
                                                        IPayloadHandler<T> handler, PacketFlow flow){
        // Encode only payloads registered against this route
        @SuppressWarnings("unchecked")
        private void encode(RegistryFriendlyByteBuf buf, CustomPacketPayload payload){ codec.encode(buf, (T) payload); }
        // Reject trailing data before invoking the original handler
        private void handle(RegistryFriendlyByteBuf buf, IPayloadContext ctx){
            T payload = codec.decode(buf);
            if(buf.isReadable()) throw new IllegalArgumentException("Trailing payload bytes");
            handler.handle(payload, ctx);
        }
    }

    // Own one connection's bounded FIFO
    private static final class Outgoing{
        private final Map<Object, UUID> encoding = new java.util.HashMap<>();
        private final ArrayDeque<Transfer> pending = new ArrayDeque<>();
        private final PayloadTransferBudget<Object> budget = new PayloadTransferBudget<>(PayloadTransferBuffer.MAX_BYTES * 2L);
        private int bytes;
    }

    // Keep the serialized packet until its final slice leaves the queue
    private static final class Transfer{
        private final UUID id = UUID.randomUUID();
        private final ResourceLocation route;
        private final byte[] bytes;
        private final Consumer<CustomPacketPayload> sender;
        private final Object key;
        private final Object reservation;
        private int offset;
        // Capture immutable encoded bytes and the destination
        private Transfer(ResourceLocation route, byte[] bytes, Consumer<CustomPacketPayload> sender, Object key){
            this.route = route; this.bytes = bytes; this.sender = sender; this.key = key;
            this.reservation = key == null ? id : key;
        }
    }

    // Release the only active assembly when its connection or timeout expires
    private static final class Incoming{
        private final ResourceLocation route;
        private final PayloadTransferBuffer buffer = new PayloadTransferBuffer();
        private long lastReceive;
        // Bind the stream to its first route
        private Incoming(ResourceLocation route){ this.route = route; }
    }
}
