package com.rieno.gadgetsandgizmos.lib.view;

import net.minecraft.world.entity.Entity;
import org.joml.Quaterniond;

// Supply a read-only lens at a live entity's interpolated eye position
public final class EntityViewSource implements ViewSource{
    private final Entity entity;

    public EntityViewSource(Entity entity){ this.entity = java.util.Objects.requireNonNull(entity); }

    @Override
    public ViewPose viewPose(float partialTick){
        return ViewTransforms.entityPose(entity, partialTick);
    }

    @Override public Entity viewEntity(){ return entity; }
    @Override public void controlView(double panDelta, double tiltDelta, double zoomSteps){}
    @Override public boolean isViewAvailable(){ return entity.isAlive() && !entity.isRemoved(); }
}
