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
    // Camera views use only the viewer's current dimension and never request remote terrain.
    public static @Nullable ViewSource resolve(ViewReference ref, @Nullable Level level){
        return ref.resolve(level);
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
    static @Nullable ViewSource peek(ViewReference ref,@Nullable Level level){
        return ref.resolve(level);
    }
    public static @Nullable ClientLevel level(ViewSource source){
        return source instanceof Scene scene ? scene.level : Minecraft.getInstance().level;
    }
    static void bind(ViewSource source,LevelRenderer renderer){
        if(source instanceof Scene scene && scene.level!=null) scene.level.renderer=renderer;
    }
    private static void update(ViewSceneStreams.Update message){
        var scene=SCENES.get(message.reference());var mc=Minecraft.getInstance();
        if(scene==null || !message.reference().isInDimension(mc.level) || mc.getConnection()==null) return;
        var data=message.data();
        if(!data.hasUUID("Stream") || !scene.subscription.equals(data.getUUID("Stream"))) return;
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
                    engine.setLightEnabled(loaded.getPos(),true);engine.runLightUpdates();scene.ready=true;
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
        for(long removed:data.getLongArray("Removed"))scene.level.getChunkSource().drop(new ChunkPos(removed));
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
        final ViewReference ref; final UUID subscription = UUID.randomUUID(); long requested,sent; StreamLevel level;boolean ready;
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
        LevelRenderer renderer;
        StreamLevel(Minecraft mc,ViewReference ref,Holder<net.minecraft.world.level.dimension.DimensionType> type){
            super(mc.getConnection(),new ClientLevelData(Difficulty.NORMAL,false,false),
                    ResourceKey.create(Registries.DIMENSION,ref.dimension()),type,ViewSceneStreams.RADIUS+1,0,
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
