package com.rieno.gadgetsandgizmos.lib.view;

import com.rieno.gadgetsandgizmos.lib.GadgetsNGizmosLibrary;
import com.rieno.gadgetsandgizmos.lib.compat.OptionalSubscriber;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import java.util.function.BiFunction;

// Install moving-space camera transforms only when the Sable backend is available
@OptionalSubscriber(modid = GadgetsNGizmosLibrary.MOD_ID, bus = EventBusSubscriber.Bus.MOD)
public final class SableViewIntegration{
    @SubscribeEvent
    public static void setup(FMLCommonSetupEvent evt){
        evt.enqueueWork(() -> ViewTransforms.register(new ViewTransforms.Provider(){
            @Override public Quaterniond orientation(BlockEntity be, Quaterniondc local, float tick){ return SableViewTransforms.orientation(be, local, tick); }
            @Override public Vec3 position(BlockEntity be, Vec3 local, float tick){ return SableViewTransforms.position(be, local, tick); }
            @Override public ViewPose entityPose(net.minecraft.world.entity.Entity entity, float tick){
                var body = com.rieno.gadgetsandgizmos.lib.physics.SableLevelApi.containing(entity);
                var orientation = new org.joml.Quaterniond().rotationYXZ(Math.toRadians(180 - entity.getViewYRot(tick)),
                        Math.toRadians(-entity.getViewXRot(tick)), 0);
                if(body != null) orientation = new org.joml.Quaterniond(body.logicalPose().orientation()).mul(orientation);
                return new ViewPose(com.rieno.gadgetsandgizmos.lib.physics.SableTransformApi.toWorldPosition(body, entity.getEyePosition(tick)), orientation, 70);
            }
            @Override public Vec3 localPosition(net.minecraft.world.level.Level level, java.util.UUID scope, Vec3 world){
                return com.rieno.gadgetsandgizmos.lib.physics.SableTransformApi.toLocalPosition(
                        com.rieno.gadgetsandgizmos.lib.physics.SableLevelApi.subLevel(level, scope), world);
            }
            @Override @SuppressWarnings({"rawtypes", "unchecked"})
            public void clientPoses(BiFunction<?, Float, ?> poses){ SableViewTransforms.registerClientPoses((BiFunction)poses); }
        }));
        evt.enqueueWork(() -> {
            ViewRaycast.register(new ViewRaycast.Provider(){
                @Override public boolean isBearing(net.minecraft.world.level.Level level, java.util.UUID id){
                    return BearingSubLevels.contains(com.rieno.gadgetsandgizmos.lib.physics.SableLevelApi.subLevel(level, id));
                }
                @Override public ViewRaycast.Result trace(ViewRaycast.Trace req){
                    var hit = SableViewRaycast.traceSegment(req.level(), req.start(), req.end(), req.range(),
                            new SableViewRaycast.Filter(req.filter().entries(), req.filter().allowlist()),
                            req.excluded(), req.entities(), req.ignored(), req.interaction());
                    return new ViewRaycast.Result(hit.kind(), hit.position(), hit.distance(), hit.localBlockPos(),
                            hit.blockState(), hit.subLevelId(), hit.entityType(), hit.entityId(), hit.face());
                }
                @Override public com.rieno.gadgetsandgizmos.lib.graph.GraphValue details(ViewRaycast.Result hit,
                        net.minecraft.world.level.Level level, ViewPose lens, double range){
                    return new SableViewRaycast.Result(hit.kind(), hit.position(), hit.distance(), hit.localBlockPos(),
                            hit.blockState(), hit.subLevelId(), hit.entityType(), hit.entityId(), hit.face()).details(level, lens, range);
                }
            });
            ViewTrackingTargets.register(new ViewTrackingTargets.Provider(){
                @Override public boolean isTrackable(Object body){
                    return body instanceof dev.ryanhcode.sable.sublevel.SubLevel space && SableViewTrackingTargets.isTrackable(space);
                }
                @Override public java.util.List<ViewTargetLock.Target<ViewTrackingTargets.Reference>> coneHits(
                        net.minecraft.world.level.Level level, ViewAcquisitionCone cone, ViewRaycast.Filter filter, ViewReference excluded){
                    return SableViewTrackingTargets.coneHits(level, cone, filter, excluded);
                }
                @Override public java.util.List<ViewTargetLock.Target<ViewTrackingTargets.Reference>> hits(
                        net.minecraft.world.level.Level level, java.util.List<ViewRaycast.Result> hits, ViewRaycast.Filter filter, java.util.UUID excluded){
                    return SableViewTrackingTargets.hits(level, hits, filter, excluded);
                }
                @Override public ViewTargetLock.Target<ViewTrackingTargets.Reference> resolve(net.minecraft.world.level.Level level,
                        ViewTrackingTargets.Reference ref, ViewRaycast.Filter filter, java.util.UUID excluded){
                    return SableViewTrackingTargets.resolve(level, ref, filter, excluded);
                }
            });
            ViewBodyAnchor.register(entity -> { var anchor = new SableViewBodyAnchor(entity); return anchor::position; });
        });
    }
}
