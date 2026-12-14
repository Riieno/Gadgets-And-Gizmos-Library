package com.rieno.gadgetsandgizmos.lib.client.view;

import com.rieno.gadgetsandgizmos.lib.view.*;
import io.netty.buffer.Unpooled;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.*;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.game.*;
import net.minecraft.resources.*;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.LevelEvent;
import org.joml.Quaterniond;
import org.jetbrains.annotations.Nullable;

import java.util.*;

// Retain bounded camera-only client worlds; player packets and terrain keep their original world.
public final class StreamedViewClient{
    private static final long RENEW_MILLIS = 1_000;
    private static final long STREAM_TIMEOUT_MILLIS = 4_000;
    private static final int CACHED_SCENES = 8;
    private static final Map<ViewReference, Scene> SCENES = new LinkedHashMap<>();
    private static java.util.function.BiConsumer<ClientLevel, CompoundTag> terrain = (level, data) -> {};
    public static void terrain(java.util.function.BiConsumer<ClientLevel, CompoundTag> source){ terrain = Objects.requireNonNull(source); }
    private static java.util.function.Consumer<ClientLevel> terrainDisposer = level -> {};
    public static void terrainDisposer(java.util.function.Consumer<ClientLevel> disposer){ terrainDisposer = Objects.requireNonNull(disposer); }
    private StreamedViewClient(){}
    public static void bootstrap(){
        ViewSceneStreams.clientHandler(StreamedViewClient::update);
        if(net.neoforged.fml.ModList.get().isLoaded("sable"))
            com.rieno.gadgetsandgizmos.lib.compat.OptionalModules.invoke("com.rieno.gadgetsandgizmos.lib.client.view.SableStreamedViewClient", "register");
        NeoForge.EVENT_BUS.addListener((LevelEvent.Unload event) -> {
            if(event.getLevel() == Minecraft.getInstance().level) clear();
        });
    }
    public static void clear(){
        SCENES.values().forEach(Scene::close);
        SCENES.clear();
    }
    // A tracked ship can outlive its surrounding player terrain on the client.
    public static @Nullable ViewSource resolve(ViewReference ref, @Nullable Level level){
        if(ref == null || level == null) return null;
        var local = ref.resolve(level);
        if(hasLocalTerrain(local, level)) return local;
        var connection = Minecraft.getInstance().getConnection();
        if(connection == null || !net.neoforged.neoforge.network.registration.NetworkRegistry.hasChannel(
                connection, ViewSceneStreams.Request.TYPE.id())) return local;
        long now = Util.getMillis();
        Scene scene = SCENES.get(ref);
        if(scene == null){
            if(SCENES.size() >= CACHED_SCENES){
                var oldest = SCENES.values().stream().min(Comparator.comparingLong(value -> value.requested)).orElseThrow();
                if(now - oldest.requested < RENEW_MILLIS) return local;
                SCENES.remove(oldest.ref).close();
            }
            scene = new Scene(ref);
            SCENES.put(ref, scene);
        }
        if(scene.ready && now - scene.updated > STREAM_TIMEOUT_MILLIS){
            scene.close();
            scene = new Scene(ref);
            SCENES.put(ref, scene);
        }
        scene.requested = now;
        if(scene.sent == Long.MIN_VALUE || now - scene.sent >= RENEW_MILLIS){
            var request = new ViewSceneStreams.Request(ref, scene.subscription);
            if(net.neoforged.neoforge.network.registration.NetworkRegistry.hasChannel(connection, ViewSceneStreams.DistanceRequest.TYPE.id())){
                net.neoforged.neoforge.network.PacketDistributor.sendToServer(new ViewSceneStreams.DistanceRequest(
                        request, ViewSceneRenderer.configuredRenderDistance()));
            }else{
                net.neoforged.neoforge.network.PacketDistributor.sendToServer(request);
            }
            scene.sent = now;
        }
        return scene.ready ? scene : local;
    }
    static void pruneIdle(){
        if(SCENES.isEmpty()) return;
        long now = Util.getMillis();
        SCENES.entrySet().removeIf(entry -> {
            if(now-entry.getValue().requested<=10_000) return false;
            entry.getValue().close(); return true;
        });
    }
    // Cache maintenance must not renew a feed that no visible surface requested.
    public static @Nullable ViewSource peek(ViewReference ref, @Nullable Level level){
        if(ref == null || level == null) return null;
        var local = ref.resolve(level);
        var scene = SCENES.get(ref);
        return scene != null && scene.ready && Util.getMillis() - scene.updated <= STREAM_TIMEOUT_MILLIS
                && !hasLocalTerrain(local, level) ? scene : local;
    }

    private static boolean hasLocalTerrain(@Nullable ViewSource local, Level level){
        if(local == null) return false;
        var centre = new ChunkPos(BlockPos.containing(local.viewPose(1).position()));
        for(int dx = -1; dx <= 1; dx++) for(int dz = -1; dz <= 1; dz++){
            if(!level.getChunkSource().hasChunk(centre.x + dx, centre.z + dz)) return false;
        }
        return true;
    }
    static boolean isStreamed(ViewSource source){ return source instanceof Scene; }
    static int renderDistance(ViewSource source){
        return source instanceof Scene scene ? scene.renderDistance : ViewSceneRenderer.configuredRenderDistance();
    }
    public static @Nullable ClientLevel level(ViewSource source){
        return source instanceof Scene scene ? scene.level : Minecraft.getInstance().level;
    }
    static void bind(ViewSource source,LevelRenderer renderer){
        if(source instanceof Scene scene && scene.level!=null) scene.level.renderer=renderer;
    }
    static void unbind(@Nullable ClientLevel level, @Nullable LevelRenderer renderer){
        if(level instanceof StreamLevel stream && stream.renderer == renderer) stream.renderer = null;
    }
    private static void update(ViewSceneStreams.Update message){
        var scene=SCENES.get(message.reference());var mc=Minecraft.getInstance();
        if(scene==null || mc.level==null || mc.getConnection()==null) return;
        var data=message.data();
        if(!data.hasUUID("Stream") || !scene.subscription.equals(data.getUUID("Stream"))) return;
        scene.updated = Util.getMillis();
        scene.renderDistance = data.contains("RenderDistance", Tag.TAG_INT)
                ? ViewSceneStreams.clampRenderDistance(data.getInt("RenderDistance")) : ViewSceneStreams.RADIUS;
        if(scene.level==null){
            var key=ResourceKey.create(Registries.DIMENSION_TYPE,ResourceLocation.parse(data.getString("DimensionType")));
            var type=mc.getConnection().registryAccess().registryOrThrow(Registries.DIMENSION_TYPE).getHolder(key).orElse(null);
            if(type==null) return;
            scene.level=new StreamLevel(mc,scene.ref,type);
        }
        terrain.accept(scene.level,data);
        scene.pose=new ViewPose(new Vec3(data.getDouble("X"),data.getDouble("Y"),data.getDouble("Z")),
                new Quaterniond(data.getDouble("QX"),data.getDouble("QY"),data.getDouble("QZ"),data.getDouble("QW")),data.getDouble("Fov"));
        scene.controls=ViewControlState.fromTag(data.getCompound("Controls"));
        scene.level.setDayTime(data.getLong("Time"));
        scene.level.updateSkyBrightness();
        var centre=new ChunkPos(BlockPos.containing(scene.pose.position()));
        scene.level.getChunkSource().updateViewCenter(centre.x,centre.z);
        if(message.chunk().length>0){
            var buffer=new RegistryFriendlyByteBuf(Unpooled.wrappedBuffer(message.chunk()),mc.getConnection().registryAccess());
            try{
                var packet=ClientboundLevelChunkWithLightPacket.STREAM_CODEC.decode(buffer);
                var chunk=packet.getChunkData();
                var loaded=scene.level.getChunkSource().replaceWithPacketData(packet.getX(),packet.getZ(),chunk.getReadBuffer(),
                        chunk.getHeightmaps(),chunk.getBlockEntitiesTagsConsumer(packet.getX(),packet.getZ()));
                if(loaded!=null){
                    var engine=scene.level.getChunkSource().getLightEngine();var light=packet.getLightData();
                    applyLight(scene.level,packet.getX(),packet.getZ(),LightLayer.SKY,light.getSkyYMask(),light.getEmptySkyYMask(),light.getSkyUpdates());
                    applyLight(scene.level,packet.getX(),packet.getZ(),LightLayer.BLOCK,light.getBlockYMask(),light.getEmptyBlockYMask(),light.getBlockUpdates());
                    for(int i=0;i<loaded.getSections().length;i++)engine.updateSectionStatus(SectionPos.of(loaded.getPos(),scene.level.getSectionYFromSectionIndex(i)),loaded.getSections()[i].hasOnlyAir());
                    engine.setLightEnabled(loaded.getPos(),true);engine.runLightUpdates();
                    ChunkPos pos = loaded.getPos();
                    if(Math.abs(pos.x - centre.x) <= scene.renderDistance + 1
                            && Math.abs(pos.z - centre.z) <= scene.renderDistance + 1){
                        scene.level.terrainChunks.add(pos.toLong());
                        ViewChunkCompat.streamChunkStatus(scene.level, pos, true);
                    }
                    scene.ready=true;
                }
            }finally{buffer.release();}
        }
        var changes=data.getList("Changes",Tag.TAG_COMPOUND);
        for(int i=0;i<changes.size();i++){
            var entry=changes.getCompound(i);var pos=BlockPos.of(entry.getLong("Pos"));
            if(!scene.level.hasChunkAt(pos))continue;
            scene.level.setBlock(pos,Block.stateById(entry.getInt("State")),3);
            var entity=scene.level.getBlockEntity(pos);
            if(entity!=null && entry.contains("Entity"))entity.handleUpdateTag(entry.getCompound("Entity"),scene.level.registryAccess());
            scene.level.getChunkSource().getLightEngine().checkBlock(pos);
        }
        for(long removed:data.getLongArray("Removed")){
            var pos = new ChunkPos(removed);
            scene.level.getChunkSource().drop(pos);
            if(scene.level.terrainChunks.remove(removed)) ViewChunkCompat.streamChunkStatus(scene.level, pos, false);
        }
        var entities=data.getList("Entities",Tag.TAG_COMPOUND);
        for(int i=0;i<entities.size();i++){
            var entityTag=entities.getCompound(i);int id=entityTag.getInt("Id");
            var entity=scene.level.getEntity(id);
            if(entity==null){
                var type=net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.get(ResourceLocation.parse(entityTag.getString("Type")));
                if(type==net.minecraft.world.entity.EntityType.PLAYER){
                    entity=new net.minecraft.client.player.RemotePlayer(scene.level,
                            new com.mojang.authlib.GameProfile(entityTag.getUUID("UUID"),entityTag.getString("Name")));
                }else entity=type.create(scene.level);
                if(entity==null)continue;
                entity.setId(id);entity.setUUID(entityTag.getUUID("UUID"));scene.level.addEntity(entity);
            }
            entity.setOldPosAndRot();
            entity.moveTo(entityTag.getDouble("X"),entityTag.getDouble("Y"),entityTag.getDouble("Z"),entityTag.getFloat("Yaw"),entityTag.getFloat("Pitch"));
            entity.setYHeadRot(entityTag.getFloat("Head"));
            if(entityTag.contains("TrackedData")){
                var buffer=new RegistryFriendlyByteBuf(Unpooled.wrappedBuffer(entityTag.getByteArray("TrackedData")),scene.level.registryAccess());
                try{entity.getEntityData().assignValues(ClientboundSetEntityDataPacket.STREAM_CODEC.decode(buffer).packedItems());}finally{buffer.release();}
            }
        }
        for(int id:data.getIntArray("RemovedEntities"))scene.level.removeEntity(id,net.minecraft.world.entity.Entity.RemovalReason.DISCARDED);
        scene.level.getChunkSource().getLightEngine().runLightUpdates();
    }
    private static void applyLight(StreamLevel level,int x,int z,LightLayer layer,BitSet filled,BitSet empty,List<byte[]> updates){
        var engine=level.getChunkSource().getLightEngine();var values=updates.iterator();
        for(int index=0;index<engine.getLightSectionCount();index++){
            if(filled.get(index)||empty.get(index)){
                int y=engine.getMinLightSection()+index;
                engine.queueSectionData(layer,SectionPos.of(x,y,z),filled.get(index)?new DataLayer(values.next().clone()):new DataLayer());
                level.setSectionDirtyWithNeighbors(x,y,z);
            }
        }
    }
    private static final class Scene implements ControlledViewSource{
        final ViewReference ref; final UUID subscription = UUID.randomUUID();
        long requested, updated, sent = Long.MIN_VALUE;
        int renderDistance = ViewSceneStreams.RADIUS;
        StreamLevel level;
        boolean ready;
        ViewPose pose=new ViewPose(Vec3.ZERO,new Quaterniond(),70);
        ViewControlState controls=new ViewControlState(ViewRig.Mode.LOCKED,70,false);
        Scene(ViewReference ref){this.ref=ref;}
        void close(){
            if(level!=null){ level.renderer=null; terrainDisposer.accept(level); level=null; }
            ready=false;
        }
        @Override public ViewPose viewPose(float partialTick){return pose;}
        @Override public boolean isViewAvailable(){return ready;}
        @Override public void controlView(double pan,double tilt,double zoom){}
        @Override public ViewControlState viewControlState(){return controls;}
        @Override public void applyViewSettings(ViewControlState controls){}
    }
    private static final class StreamLevel extends ClientLevel{
        final Set<Long> terrainChunks = new HashSet<>();
        LevelRenderer renderer;
        StreamLevel(Minecraft mc,ViewReference ref,Holder<net.minecraft.world.level.dimension.DimensionType> type){
            super(mc.getConnection(),new ClientLevelData(Difficulty.NORMAL,false,false),
                    ResourceKey.create(Registries.DIMENSION,ref.dimension()),type,ViewSceneStreams.MAX_RENDER_DISTANCE + 1,0,
                    mc::getProfiler,mc.levelRenderer,false,0L);
        }
        @Override public void onChunkLoaded(ChunkPos pos){if(renderer!=null)renderer.onChunkLoaded(pos);}
        @Override public void setSectionDirtyWithNeighbors(int x,int y,int z){if(renderer!=null)renderer.setSectionDirtyWithNeighbors(x,y,z);}
        @Override public void sendBlockUpdated(BlockPos pos,BlockState before,BlockState after,int flags){
            if(renderer!=null)renderer.blockChanged(this,pos,before,after,flags);
        }
        @Override public void setBlocksDirty(BlockPos pos,BlockState before,BlockState after){
            if(renderer!=null)renderer.setBlockDirty(pos,before,after);
        }
    }
}
