package com.rieno.gadgetsandgizmos.lib.view;

/*--------------------------------------------------------##---------------------------------------------------------

=======================================================================================================================
                                                        IMPORTS
=======================================================================================================================

------------------------------------------------------------##-----------------------------------------------------*/

import com.rieno.gadgetsandgizmos.lib.graph.GraphValue;
import com.rieno.gadgetsandgizmos.lib.physics.EntityTelemetryApi;
import com.rieno.gadgetsandgizmos.lib.physics.WorldSpaces;
import com.rieno.gadgetsandgizmos.lib.probe.LoadedTerrainAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

// Trace only loaded vanilla terrain and entities without linking a physics SDK
final class VanillaViewRaycast implements ViewRaycast.Provider{
/*--------------------------------------------------------##---------------------------------------------------------

=======================================================================================================================
                                                        FUNCTIONS
=======================================================================================================================

------------------------------------------------------------##-----------------------------------------------------*/

    @Override
    public ViewRaycast.Result trace(ViewRaycast.Trace req){
        var best=ViewRaycast.Result.miss(req.end(),req.range());
        Level level=req.level();
        if(level==null || req.range()<=0) return best;
        var terrain=new LoadedTerrainAccess();terrain.beginTick(level);
        var shapes=new ViewRaycast.LoadedBlocks(level,terrain);
        var block=BlockGetter.traverseBlocks(req.start(),req.end(),terrain,(access,pos) -> {
            if(req.excluded()!=null && req.excluded().subLevelId()==null && req.excluded().blockPos().equals(pos)) return null;
            var state=access.blockState(pos);
            if(state==null || state.isAir() || !req.filter().accepts(state,null)) return null;
            var shape=state.getShape(shapes,pos);
            if(req.interaction()) shape=Shapes.or(shape,state.getInteractionShape(shapes,pos));
            var hit=shape.clip(req.start(),req.end(),pos);
            return hit==null?null:new ViewRaycast.Result("block",hit.getLocation(),req.start().distanceTo(hit.getLocation()),
                    pos,state,null,"","",hit.getDirection().getSerializedName());
        },access -> null);
        if(block!=null) best=block;
        if(!req.entities()) return best;
        for(var entity:level.getEntities((Entity)null,new AABB(req.start(),req.end()).inflate(1),val -> val.isAlive() && val.isPickable())){
            if(entity.getUUID().equals(req.ignored()) || !req.filter().accepts(entity,null)) continue;
            var bounds=entity.getBoundingBox().inflate(entity.getPickRadius());
            var hit=bounds.contains(req.start())?java.util.Optional.of(req.start()):bounds.clip(req.start(),req.end());
            if(hit.isEmpty()) continue;
            double distance=req.start().distanceTo(hit.get());
            if(distance>best.distance() || distance==best.distance() && best.hit()) continue;
            best=new ViewRaycast.Result("entity",hit.get(),distance,BlockPos.containing(hit.get()),null,null,
                    BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString(),entity.getUUID().toString(),"");
        }
        return best;
    }

    @Override
    public GraphValue details(ViewRaycast.Result hit,Level level,ViewPose lens,double range){
        Map<String,GraphValue> vals=new LinkedHashMap<>();
        ((Map<?,?>)hit.details().value()).forEach((key,val) -> vals.put(key.toString(),(GraphValue)val));
        if(level==null) return GraphValue.map(vals);
        Entity target=null;
        var root=WorldSpaces.root(level);
        if(!hit.entityId().isBlank() && root!=null){
            try{target=root.getEntity(UUID.fromString(hit.entityId()));}catch(IllegalArgumentException ignored){}
        }
        var up=lens.orientation().transform(new org.joml.Vector3d(0,1,0));
        var telemetry=EntityTelemetryApi.sampleEntity(target,lens.position(),lens.forward(),new Vec3(up.x,up.y,up.z),level.dimension().location().toString(),range);
        vals.put("entity_details",GraphValue.map(telemetry));telemetry.forEach(vals::putIfAbsent);
        vals.put("is_entity",GraphValue.bool(target!=null && !target.isRemoved()));
        vals.put("local_hit_position",ViewRaycast.vector(hit.position()));
        return GraphValue.map(vals);
    }
}
