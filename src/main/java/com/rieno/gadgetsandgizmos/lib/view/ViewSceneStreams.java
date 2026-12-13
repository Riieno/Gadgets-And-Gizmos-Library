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
    }
    public interface Terrain{
        Map<Long, net.minecraft.world.level.chunk.LevelChunk> describe(ServerLevel level, ViewPose pose, CompoundTag metadata);
    }
    private static Terrain terrain = (level, pose, metadata) -> Map.of();
    public static void terrain(Terrain source){ terrain = Objects.requireNonNull(source); }
    public static final int RADIUS = 2;
    private static final Set<Access> ACCESS = Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));
    private static final Map<UUID, Map<ViewReference, Subscription>> READERS = new HashMap<>();
    private static final PayloadTransferChannel TRANSPORT = new PayloadTransferChannel(id("view_scene_transfer"));
    private static Consumer<Update> client = update -> {};
    private static volatile boolean watching;
    private ViewSceneStreams(){}
    private static ResourceLocation id(String path){ return ResourceLocation.fromNamespaceAndPath("gadgetsngizmos", path); }
    public static void register(Access access){ ACCESS.add(access); }
    public static void clientHandler(Consumer<Update> handler){ client = Objects.requireNonNull(handler); }
    public static void registerPackets(PayloadRegistrar registrar){
        TRANSPORT.register(registrar);
        registrar.playToServer(Request.TYPE, Request.CODEC, (request, ctx) -> ctx.enqueueWork(() -> {
            if(ctx.player() instanceof ServerPlayer player) request(player, request.reference, request.subscription);
        }));
        TRANSPORT.playToClient(registrar, Update.TYPE, Update.CODEC,
                (update, ctx) -> ctx.enqueueWork(() -> client.accept(update)));
        NeoForge.EVENT_BUS.addListener(ViewSceneStreams::tick);
        NeoForge.EVENT_BUS.addListener(ViewSceneStreams::chunkLoaded);
        NeoForge.EVENT_BUS.addListener(ViewSceneStreams::chunkUnloaded);
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent event) -> { READERS.clear(); watching = false; });
    }
    private static boolean allowed(ServerPlayer player, ViewReference ref){
        synchronized(ACCESS){ for(var access : Set.copyOf(ACCESS)) if(access.canStreamView(player, ref)) return true; }
        return false;
    }
    public static void request(ServerPlayer player, ViewReference ref){ request(player, ref, UUID.randomUUID()); }
    private static void request(ServerPlayer player, ViewReference ref, UUID subscription){
        if(ref == null || !ref.isInDimension(player.level()) || !allowed(player, ref)) return;
        var level = DimensionalControlAccess.loadedDimension(player.level(), ref.dimension().toString());
        if(!(level instanceof ServerLevel destination) || ref.resolve(destination) == null) return;
        var readers = READERS.computeIfAbsent(player.getUUID(), ignored -> new LinkedHashMap<>());
        if(readers.size() >= 4 && !readers.containsKey(ref)) return;
        var current = readers.get(ref);
        if(current == null || !current.subscription.equals(subscription)){
            current = new Subscription(player, ref, destination, subscription); readers.put(ref, current);
        }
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
        for(var players = READERS.entrySet().iterator(); players.hasNext();){
            var entry = players.next();
            var player = event.getServer().getPlayerList().getPlayer(entry.getKey());
            if(player == null){ players.remove(); continue; }
            for(var streams = entry.getValue().values().iterator(); streams.hasNext();){
                var reader = streams.next();
                if(reader.level.getServer() != event.getServer()) continue;
                if(!reader.ref.isInDimension(player.level()) || now - reader.renewed > 80 || player.hasDisconnected()
                        || now % 20 == 0 && !allowed(player, reader.ref)){
                    streams.remove(); continue;
                }
                var source = reader.ref.resolve(reader.level);
                if(source == null) continue;
                if(now % 2 == 0) reader.send(source);
            }
            if(entry.getValue().isEmpty()) players.remove();
        }
        watching = !READERS.isEmpty();
    }
    private static final class Subscription{
        final ServerPlayer player; final ViewReference ref; final ServerLevel level; final UUID subscription;
        final Set<Long> known = new LinkedHashSet<>(), pending = new LinkedHashSet<>(), dirty = new LinkedHashSet<>(), removed = new LinkedHashSet<>();
        ChunkPos centre; int renewed; CompoundTag previous = new CompoundTag();
        Map<Integer, CompoundTag> entities = new LinkedHashMap<>();
        final Map<Integer, Map<Integer, net.minecraft.network.syncher.SynchedEntityData.DataValue<?>>> dirtyEntities = new HashMap<>();
        Subscription(ServerPlayer player, ViewReference ref, ServerLevel level, UUID subscription){ this.player = player; this.ref = ref; this.level = level; this.subscription = subscription; }
        boolean inRange(ChunkPos pos){ return centre != null && Math.abs(pos.x-centre.x)<=RADIUS && Math.abs(pos.z-centre.z)<=RADIUS; }
        void send(ViewSource source){
            if(!TRANSPORT.canSendToPlayer(player, ref)) return;
            var pose = source.viewPose(1);
            var nextCentre = new ChunkPos(BlockPos.containing(pose.position()));
            CompoundTag data = new CompoundTag();
            var extraChunks = terrain.describe(level, pose, data);
            if(!nextCentre.equals(centre)){
                centre = nextCentre;
                if(!known.contains(centre.toLong()) && level.getChunkSource().getChunkNow(centre.x, centre.z) != null) pending.add(centre.toLong());
                for(int x=-RADIUS;x<=RADIUS;x++) for(int z=-RADIUS;z<=RADIUS;z++){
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
            for(long pos : pending){
                var target = extraChunks.get(pos);
                if(target == null) target = level.getChunkSource().getChunkNow(ChunkPos.getX(pos),ChunkPos.getZ(pos));
                if(target == null) continue;
                var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(),level.registryAccess());
                try{
                    ClientboundLevelChunkWithLightPacket.STREAM_CODEC.encode(buffer,new ClientboundLevelChunkWithLightPacket(target,level.getChunkSource().getLightEngine(),null,null));
                    chunk=new byte[buffer.readableBytes()];buffer.readBytes(chunk);sent=pos;
                }finally{ buffer.release(); }
                break;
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
            if(chunk.length==0 && changes.isEmpty() && removed.isEmpty() && entityChanges.isEmpty() && removedEntities.length==0 && data.equals(previous)) return;
            final var payload=new Update(ref,envelope,chunk);
            if(TRANSPORT.trySendToPlayer(player,ref,()->payload)){
                previous=data;entities=nextEntities;dirtyEntities.clear();dirty.clear();removed.clear();
                if(sent!=null){pending.remove(sent);known.add(sent);}
            }
        }
    }
    public record Request(ViewReference reference, UUID subscription) implements CustomPacketPayload{
        public static final Type<Request> TYPE=new Type<>(id("view_scene_request"));
        public static final StreamCodec<RegistryFriendlyByteBuf,Request> CODEC=StreamCodec.of(
                (buf,val)->{buf.writeNbt(val.reference.toTag());buf.writeUUID(val.subscription);},buf->new Request(ViewReference.fromTag(buf.readNbt()),buf.readUUID()));
        @Override public Type<? extends CustomPacketPayload> type(){return TYPE;}
    }
    public record Update(ViewReference reference,CompoundTag data,byte[] chunk) implements CustomPacketPayload{
        public static final Type<Update> TYPE=new Type<>(id("view_scene_update"));
        public static final StreamCodec<RegistryFriendlyByteBuf,Update> CODEC=StreamCodec.of(
                (buf,val)->{buf.writeNbt(val.reference.toTag());buf.writeNbt(val.data);buf.writeByteArray(val.chunk);},
                buf->new Update(ViewReference.fromTag(buf.readNbt()),buf.readNbt(),buf.readByteArray(4*1024*1024)));
        @Override public Type<? extends CustomPacketPayload> type(){return TYPE;}
    }
}
