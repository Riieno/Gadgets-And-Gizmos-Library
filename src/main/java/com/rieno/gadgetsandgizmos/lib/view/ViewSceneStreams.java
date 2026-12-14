package com.rieno.gadgetsandgizmos.lib.view;

import com.rieno.gadgetsandgizmos.lib.control.DimensionalControlAccess;
import com.rieno.gadgetsandgizmos.lib.network.PayloadTransferChannel;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.*;
import java.util.function.Consumer;

// Stream only demanded remote camera terrain, then coalesced block changes and lens state.
public final class ViewSceneStreams{
    public interface Access{
        boolean canStreamView(ServerPlayer player, ViewReference reference);
        // Require a live dimensional connection in addition to the host's normal camera authorization.
        default boolean hasDimensionalViewAccess(ServerPlayer player, ViewReference reference){ return false; }
    }
    public interface Terrain{
        Map<Long, net.minecraft.world.level.chunk.LevelChunk> describe(ServerLevel level, ViewPose pose, CompoundTag metadata);
    }
    private static Terrain terrain = (level, pose, metadata) -> Map.of();
    public static void terrain(Terrain source){ terrain = Objects.requireNonNull(source); }
    public static final int RADIUS = 2;
    // Mesh builders need a ring of neighbor data around the visible terrain.
    public static final int TERRAIN_RADIUS = RADIUS + 1;
    public static final int MIN_RENDER_DISTANCE = 2;
    public static final int MAX_RENDER_DISTANCE = 8;
    public static int clampRenderDistance(int chunks){ return Math.clamp(chunks, MIN_RENDER_DISTANCE, MAX_RENDER_DISTANCE); }
    private static final Set<Access> ACCESS = Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));
    private static final Map<UUID, Map<ViewReference, Subscription>> READERS = new HashMap<>();
    private static final Map<ServerPlayer, Map<UUID, Grant>> GRANTS = new WeakHashMap<>();
    private static final int GRANT_LIFETIME = 60;
    private static final PayloadTransferChannel TRANSPORT = new PayloadTransferChannel(id("view_scene_transfer"));
    private static Consumer<Update> client = update -> {};
    private static volatile boolean watching;
    private ViewSceneStreams(){}
    private static ResourceLocation id(String path){ return ResourceLocation.fromNamespaceAndPath("gadgetsngizmos", path); }
    public static void register(Access access){ ACCESS.add(access); }
    // Refresh feeds already authorized by a server-validated app or menu, using its identity as the scope.
    public static void authorize(ServerPlayer player, UUID scope, Collection<ViewReference> references){
        authorize(player, scope, references, null);
    }

    // Allow visible feed requests to renew a grant only while the app's live authorization still passes.
    public static void authorize(ServerPlayer player, UUID scope, Collection<ViewReference> references,
            @org.jetbrains.annotations.Nullable Access liveAccess){
        var grants = GRANTS.computeIfAbsent(player, ignored -> new LinkedHashMap<>());
        int tick = player.server.getTickCount();
        grants.values().removeIf(grant -> tick - grant.tick() > GRANT_LIFETIME);
        grants.remove(scope);
        if(references.isEmpty()) return;
        if(grants.size() >= 4) grants.remove(grants.keySet().iterator().next());
        grants.put(scope, new Grant(tick, Set.copyOf(references), liveAccess));
    }
    private record Grant(int tick, Set<ViewReference> sources, @org.jetbrains.annotations.Nullable Access liveAccess){}

    public static void clientHandler(Consumer<Update> handler){ client = Objects.requireNonNull(handler); }
    public static void registerPackets(PayloadRegistrar registrar){
        TRANSPORT.register(registrar);
        registrar.playToServer(Request.TYPE, Request.CODEC, (request, ctx) -> ctx.enqueueWork(() -> {
            if(ctx.player() instanceof ServerPlayer player) request(player, request.reference, request.subscription, RADIUS);
        }));
        registrar.optional().playToServer(DistanceRequest.TYPE, DistanceRequest.CODEC, (request, ctx) -> ctx.enqueueWork(() -> {
            if(ctx.player() instanceof ServerPlayer player)
                request(player, request.feed.reference, request.feed.subscription, request.renderDistance);
        }));
        TRANSPORT.playToClient(registrar, Update.TYPE, Update.CODEC,
                (update, ctx) -> ctx.enqueueWork(() -> client.accept(update)));
        NeoForge.EVENT_BUS.addListener(ViewSceneStreams::tick);
        NeoForge.EVENT_BUS.addListener(ViewSceneStreams::chunkLoaded);
        NeoForge.EVENT_BUS.addListener(ViewSceneStreams::chunkUnloaded);
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent event) -> { READERS.clear(); GRANTS.clear(); watching = false; });
    }
    private static boolean allowed(ServerPlayer player, ViewReference ref, ServerLevel destination, boolean renew){
        boolean acrossDimensions = !ref.isInDimension(player.level());
        var grants = GRANTS.get(player);
        if(grants != null){
            int tick = player.server.getTickCount();
            grants.values().removeIf(grant -> tick - grant.tick() > GRANT_LIFETIME);
            for(var entry : grants.entrySet()){
                var grant = entry.getValue();
                var access = grant.liveAccess();
                if(!grant.sources().contains(ref) || acrossDimensions && (access == null || !access.hasDimensionalViewAccess(player, ref))
                        || access != null && !access.canStreamView(player, ref)
                        || !com.rieno.gadgetsandgizmos.lib.access.WorldAccessPolicy.canAccessLocal(
                        player, destination, ref.subLevelId(), ref.blockPos())) continue;
                if(renew && access != null) entry.setValue(new Grant(tick, grant.sources(), access));
                return true;
            }
        }
        synchronized(ACCESS){
            for(var access : Set.copyOf(ACCESS)){
                if((!acrossDimensions || access.hasDimensionalViewAccess(player, ref)) && access.canStreamView(player, ref)) return true;
            }
        }
        return false;
    }
    public static void request(ServerPlayer player, ViewReference ref){ request(player, ref, UUID.randomUUID(), RADIUS); }
    private static void request(ServerPlayer player, ViewReference ref, UUID subscription, int renderDistance){
        if(ref == null) return;
        var level = DimensionalControlAccess.loadedDimension(player.level(), ref.dimension().toString());
        if(!(level instanceof ServerLevel destination) || !allowed(player, ref, destination, true) || ref.resolve(destination) == null) return;
        var readers = READERS.computeIfAbsent(player.getUUID(), ignored -> new LinkedHashMap<>());
        if(readers.size() >= 4 && !readers.containsKey(ref)) return;
        var current = readers.get(ref);
        if(current == null || !current.subscription.equals(subscription) || current.viewerLevel != player.serverLevel()){
            current = new Subscription(player, ref, destination, subscription); readers.put(ref, current);
        }
        current.renderDistance = clampRenderDistance(renderDistance);
        current.renewed = player.server.getTickCount();
        watching = true;
    }
    // Called by native block mutation hooks; idle worlds pay only this guard.
    public static void changed(net.minecraft.world.level.Level level, BlockPos pos){
        if(!watching || !(level instanceof ServerLevel destination)) return;
        if(!destination.getServer().isSameThread()){
            var position = pos.immutable(); destination.getServer().execute(() -> changed(destination, position)); return;
        }
        long chunk = ChunkPos.asLong(pos.getX() >> 4, pos.getZ() >> 4);
        for(var readers : READERS.values()) for(var reader : readers.values()){
            if(reader.level == destination && reader.known.contains(chunk)){
                if(reader.dirty.size() < 4096) reader.dirty.add(pos.asLong());
                else{ reader.known.remove(chunk); reader.pending.add(chunk); }
            }
        }
    }
    public static void changed(BlockEntity entity){
        if(watching && entity != null) changed(entity.getLevel(), entity.getBlockPos());
    }
    public static <T> void entityDataChanged(net.minecraft.world.entity.Entity entity,
            net.minecraft.network.syncher.EntityDataAccessor<T> key){
        if(!watching || !(entity.level() instanceof ServerLevel level) || !level.getServer().isSameThread()) return;
        for(var readers : READERS.values()) for(var reader : readers.values()){
            if(reader.level == level && reader.entities.containsKey(entity.getId()))
                reader.dirtyEntities.computeIfAbsent(entity.getId(), ignored -> new LinkedHashMap<>()).put(key.id(),
                        net.minecraft.network.syncher.SynchedEntityData.DataValue.create(key, entity.getEntityData().get(key)));
        }
    }
    private static void chunkLoaded(ChunkEvent.Load event){
        if(!watching || !(event.getLevel() instanceof ServerLevel level)) return;
        var pos = event.getChunk().getPos();
        level.getServer().execute(() -> {
            for(var readers : READERS.values()) for(var reader : readers.values())
                if(reader.level == level && reader.inRange(pos)) reader.pending.add(pos.toLong());
        });
    }
    private static void chunkUnloaded(ChunkEvent.Unload event){
        if(!watching || !(event.getLevel() instanceof ServerLevel level)) return;
        long pos = event.getChunk().getPos().toLong();
        level.getServer().execute(() -> {
            for(var readers : READERS.values()) for(var reader : readers.values()) if(reader.level == level){
                reader.pending.remove(pos);
                if(reader.known.remove(pos)) reader.removed.add(pos);
            }
        });
    }
    private static void tick(ServerTickEvent.Post event){
        if(!watching) return;
        int now = event.getServer().getTickCount();
        List<Subscription> due = new ArrayList<>();
        for(var players = READERS.entrySet().iterator(); players.hasNext();){
            var entry = players.next();
            var player = event.getServer().getPlayerList().getPlayer(entry.getKey());
            if(player == null){ players.remove(); continue; }
            for(var streams = entry.getValue().values().iterator(); streams.hasNext();){
                var reader = streams.next();
                if(reader.level.getServer() != event.getServer()) continue;
                if(reader.viewerLevel != player.serverLevel() || now - reader.renewed > 80 || player.hasDisconnected()
                        || now % 20 == Math.floorMod(reader.ref.hashCode(), 20) && !allowed(player, reader.ref, reader.level, false)){
                    streams.remove(); continue;
                }
                if((long)now - reader.lastAttempt >= 2) due.add(reader);
            }
            if(entry.getValue().isEmpty()) players.remove();
        }
        // Service the oldest demand first and serialize at most one full chunk on this server tick.
        long deadline = System.nanoTime() + 1_000_000L;
        due.sort(Comparator.comparingInt((Subscription reader) -> reader.lastAttempt)
                .thenComparingInt(reader -> reader.lastChunkAttempt));
        var batch = new StreamBatch();
        for(var reader : due){
            if(System.nanoTime() >= deadline) break;
            reader.lastAttempt = now;
            var source = reader.ref.resolve(reader.level);
            if(source != null) reader.send(source, now, batch);
        }
        watching = !READERS.isEmpty();
    }
    private static final class StreamBatch{ boolean encodedChunk; }
    private static final class Subscription{
        final ServerPlayer player; final ViewReference ref; final ServerLevel level, viewerLevel; final UUID subscription;
        final Set<Long> known = new LinkedHashSet<>(), pending = new LinkedHashSet<>(), dirty = new LinkedHashSet<>(), removed = new LinkedHashSet<>();
        ChunkPos centre; int renewed, renderDistance = RADIUS, terrainRadius = TERRAIN_RADIUS;
        CompoundTag previous = new CompoundTag();
        int lastAttempt = Integer.MIN_VALUE, lastChunkAttempt = Integer.MIN_VALUE, lastSent = Integer.MIN_VALUE;
        Map<Integer, CompoundTag> entities = new LinkedHashMap<>();
        final Map<Integer, Map<Integer, net.minecraft.network.syncher.SynchedEntityData.DataValue<?>>> dirtyEntities = new HashMap<>();
        Subscription(ServerPlayer player, ViewReference ref, ServerLevel level, UUID subscription){
            this.player = player; this.ref = ref; this.level = level; this.viewerLevel = player.serverLevel(); this.subscription = subscription;
        }
        boolean inRange(ChunkPos pos){ return centre != null && terrainDistance(pos.x, pos.z) <= terrainRadius; }
        int terrainDistance(int x, int z){ return Math.max(Math.abs(x - centre.x), Math.abs(z - centre.z)); }
        void send(ViewSource source, int now, StreamBatch batch){
            if(!TRANSPORT.canSendToPlayer(player, ref)) return;
            var pose = source.viewPose(1);
            var nextCentre = new ChunkPos(BlockPos.containing(pose.position()));
            CompoundTag data = new CompoundTag();
            data.putInt("RenderDistance", renderDistance);
            var extraChunks = terrain.describe(level, pose, data);
            if(!nextCentre.equals(centre) || terrainRadius != renderDistance + 1){
                centre = nextCentre;
                terrainRadius = renderDistance + 1;
                for(int x=-terrainRadius;x<=terrainRadius;x++) for(int z=-terrainRadius;z<=terrainRadius;z++){
                    long pos = ChunkPos.asLong(centre.x+x, centre.z+z);
                    if(!known.contains(pos) && level.getChunkSource().getChunkNow(centre.x+x, centre.z+z)!=null) pending.add(pos);
                }
            }
            for(var it = known.iterator(); it.hasNext();){
                long pos = it.next();
                if(!inRange(new ChunkPos(pos)) && !extraChunks.containsKey(pos)){ removed.add(pos); it.remove(); }
            }
            pending.removeIf(pos -> !inRange(new ChunkPos(pos)) && !extraChunks.containsKey(pos));
            for(long pos : extraChunks.keySet()) if(!known.contains(pos)) pending.add(pos);
            data.putString("DimensionType", level.dimensionTypeRegistration().unwrapKey().orElseThrow().location().toString());
            data.putDouble("X",pose.position().x); data.putDouble("Y",pose.position().y); data.putDouble("Z",pose.position().z);
            var q=pose.orientation(); data.putDouble("QX",q.x());data.putDouble("QY",q.y());data.putDouble("QZ",q.z());data.putDouble("QW",q.w());data.putDouble("Fov",pose.fov());
            data.putLong("Time",level.getDayTime()/20*20);
            if(source instanceof ControlledViewSource controlled) data.put("Controls",controlled.viewControlState().toTag());
            byte[] chunk = new byte[0]; Long sent = null;
            if(!batch.encodedChunk){
                var target = nearestPendingChunk(extraChunks);
                if(target != null){
                    batch.encodedChunk = true;
                    lastChunkAttempt = now;
                    var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(),level.registryAccess());
                    try{
                        ClientboundLevelChunkWithLightPacket.STREAM_CODEC.encode(buffer,new ClientboundLevelChunkWithLightPacket(target,level.getChunkSource().getLightEngine(),null,null));
                        chunk=new byte[buffer.readableBytes()];buffer.readBytes(chunk);sent=target.getPos().toLong();
                    }finally{ buffer.release(); }
                }
            }
            var changes = new ListTag();
            for(long pos : dirty){
                if(!known.contains(ChunkPos.asLong(BlockPos.of(pos).getX()>>4,BlockPos.of(pos).getZ()>>4))) continue;
                var block=BlockPos.of(pos);
                if(!level.hasChunkAt(block)) continue;
                var change=new CompoundTag();change.putLong("Pos",pos);change.putInt("State",Block.getId(level.getBlockState(block)));
                var be=level.getBlockEntity(block);if(be!=null)change.put("Entity",be.getUpdateTag(level.registryAccess()));
                changes.add(change);
            }
            var nextEntities = new LinkedHashMap<Integer, CompoundTag>();
            var entityChanges = new ListTag();
            var range = net.minecraft.world.phys.AABB.ofSize(pose.position(), RADIUS*32, RADIUS*32, RADIUS*32);
            for(var entity : level.getEntities((net.minecraft.world.entity.Entity)null,range)){
                if(nextEntities.size() >= 128 || !entity.isAlive()) continue;
                var current = new CompoundTag();
                current.putInt("Id",entity.getId()); current.putUUID("UUID",entity.getUUID());
                current.putString("Type",net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString());
                current.putString("Name",entity.getName().getString());
                var position = com.rieno.gadgetsandgizmos.lib.physics.WorldSpaces.toWorldPosition(entity,entity.position());
                current.putDouble("X",position.x);current.putDouble("Y",position.y);current.putDouble("Z",position.z);
                current.putFloat("Yaw",entity.getYRot());current.putFloat("Pitch",entity.getXRot());current.putFloat("Head",entity.getYHeadRot());
                var old = entities.get(entity.getId());
                nextEntities.put(entity.getId(),current);
                if(current.equals(old) && !dirtyEntities.containsKey(entity.getId())) continue;
                var update = current.copy();
                if(old == null || dirtyEntities.containsKey(entity.getId())){
                    var values=old == null ? entity.getEntityData().getNonDefaultValues()
                            : new ArrayList<>(dirtyEntities.get(entity.getId()).values());
                    if(values!=null && !values.isEmpty()){
                        var buffer=new RegistryFriendlyByteBuf(Unpooled.buffer(),level.registryAccess());
                        try{
                            net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket.STREAM_CODEC.encode(buffer,
                                    new net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket(entity.getId(),values));
                            byte[] bytes=new byte[buffer.readableBytes()];buffer.readBytes(bytes);update.putByteArray("TrackedData",bytes);
                        }finally{buffer.release();}
                    }
                }
                entityChanges.add(update);
            }
            int[] removedEntities=entities.keySet().stream().filter(id->!nextEntities.containsKey(id)).mapToInt(Integer::intValue).toArray();
            var envelope=data.copy();
            envelope.putUUID("Stream", subscription);
            if(!entityChanges.isEmpty())envelope.put("Entities",entityChanges);
            if(removedEntities.length>0)envelope.putIntArray("RemovedEntities",removedEntities);
            if(!changes.isEmpty()) envelope.put("Changes",changes);
            if(!removed.isEmpty()) envelope.putLongArray("Removed",removed.stream().mapToLong(Long::longValue).toArray());
            if(chunk.length==0 && changes.isEmpty() && removed.isEmpty() && entityChanges.isEmpty() && removedEntities.length==0 && data.equals(previous) && (long)now - lastSent < 20) return;
            final var payload=new Update(ref,envelope,chunk);
            if(TRANSPORT.trySendToPlayer(player,ref,()->payload)){
                lastSent=now;
                previous=data;entities=nextEntities;dirtyEntities.clear();dirty.clear();removed.clear();
                if(sent!=null){pending.remove(sent);known.add(sent);}
            }
        }

        // Deliver the usable center before edge terrain when the ship enters another chunk.
        private LevelChunk nearestPendingChunk(Map<Long, LevelChunk> extraChunks){
            LevelChunk nearest = null;
            int distance = Integer.MAX_VALUE;
            for(long pos : pending){
                int x = ChunkPos.getX(pos), z = ChunkPos.getZ(pos);
                var plot = extraChunks.get(pos);
                int candidate = plot == null ? terrainDistance(x, z) : TERRAIN_RADIUS;
                if(candidate >= distance) continue;
                var loaded = plot == null ? level.getChunkSource().getChunkNow(x, z) : plot;
                if(loaded == null) continue;
                nearest = loaded;
                distance = candidate;
                if(distance == 0) break;
            }
            return nearest;
        }
    }
    public record Request(ViewReference reference, UUID subscription) implements CustomPacketPayload{
        public static final Type<Request> TYPE=new Type<>(id("view_scene_request"));
        public static final StreamCodec<RegistryFriendlyByteBuf,Request> CODEC=StreamCodec.of(
                (buf,val)->{buf.writeNbt(val.reference.toTag());buf.writeUUID(val.subscription);},buf->new Request(ViewReference.fromTag(buf.readNbt()),buf.readUUID()));
        @Override public Type<? extends CustomPacketPayload> type(){return TYPE;}
    }
    public record DistanceRequest(Request feed, int renderDistance) implements CustomPacketPayload{
        public static final Type<DistanceRequest> TYPE = new Type<>(id("view_scene_distance_request"));
        public static final StreamCodec<RegistryFriendlyByteBuf, DistanceRequest> CODEC = StreamCodec.of(
                (buf, val) -> { Request.CODEC.encode(buf, val.feed); buf.writeVarInt(val.renderDistance); },
                buf -> new DistanceRequest(Request.CODEC.decode(buf), buf.readVarInt()));
        @Override public Type<? extends CustomPacketPayload> type(){ return TYPE; }
    }
    public record Update(ViewReference reference,CompoundTag data,byte[] chunk) implements CustomPacketPayload{
        public static final Type<Update> TYPE=new Type<>(id("view_scene_update"));
        public static final StreamCodec<RegistryFriendlyByteBuf,Update> CODEC=StreamCodec.of(
                (buf,val)->{buf.writeNbt(val.reference.toTag());buf.writeNbt(val.data);buf.writeByteArray(val.chunk);},
                buf->new Update(ViewReference.fromTag(buf.readNbt()),buf.readNbt(),buf.readByteArray(4*1024*1024)));
        @Override public Type<? extends CustomPacketPayload> type(){return TYPE;}
    }
}
