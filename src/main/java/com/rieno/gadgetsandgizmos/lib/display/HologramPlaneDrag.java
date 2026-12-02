package com.rieno.gadgetsandgizmos.lib.display;

import com.rieno.gadgetsandgizmos.lib.view.ViewPose;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;

// Preserve the grabbed plane's camera-relative orientation instead of snapping it toward the player
public final class HologramPlaneDrag{
    private final HologramPlane plane;
    private final HologramPlane.Handle handle;
    private final Vec3 cameraOffset;
    private Vec3 referenceRight, referenceUp, referenceCenter, lastTarget;
    private Quaterniond referenceCamera;
    private HologramPlane carried;
    private boolean followingCamera = true;
    private double distance, roll, referenceRoll, appliedRoll;

    public HologramPlaneDrag(HologramPlane plane, HologramPlane.Handle handle, ViewPose camera){
        this(plane, handle, camera, plane.corner(handle));
    }
    // Carry from the actual grab point so large planes keep that point at the chosen depth.
    public HologramPlaneDrag(HologramPlane plane, HologramPlane.Handle handle, ViewPose camera, Vec3 grabPoint){
        this.plane = plane; this.handle = handle;
        var inverse = new Quaterniond(camera.orientation()).invert();
        Vec3 anchor = handle == HologramPlane.Handle.MOVE ? grabPoint : plane.corner(handle);
        cameraOffset = HologramPlane.rotateVector(inverse, anchor.subtract(camera.position()));
        referenceCenter = plane.center().subtract(anchor);
        referenceRight = plane.right(); referenceUp = plane.up();
        referenceCamera = new Quaterniond(camera.orientation());
        carried = plane; lastTarget = anchor;
        distance = Math.clamp(cameraOffset.length(), .25, 32);
    }
    // Express the camera in a moving owner's coordinate space before beginning or updating a drag.
    public static ViewPose cameraInSpace(ViewPose camera, java.util.function.UnaryOperator<Vec3> positions,
                                        java.util.function.UnaryOperator<Vec3> directions){
        var basis = new HologramPlane(Vec3.ZERO, HologramPlane.rotateVector(camera.orientation(), new Vec3(1, 0, 0)),
                HologramPlane.rotateVector(camera.orientation(), new Vec3(0, 1, 0)), 1, 1)
                .transform(point -> Vec3.ZERO, directions);
        return new ViewPose(positions.apply(camera.position()), basis.orientation(), camera.fov());
    }
    public void scroll(double amount, boolean rotate){
        if(!Double.isFinite(amount)) return;
        if(rotate && handle == HologramPlane.Handle.MOVE) roll += amount * 10;
        else distance = Math.clamp(distance + amount * .25, .25, 32);
    }
    // Depth input is separate from roll so consumers can assign it a dedicated modifier.
    public void scrollDepth(double amount){ scroll(amount, false); }
    public Vec3 target(ViewPose camera){
        return camera.position().add(HologramPlane.rotateVector(camera.orientation(), cameraOffset.normalize().scale(distance)));
    }
    public HologramPlane update(ViewPose camera){ return update(camera, false); }
    public HologramPlane update(ViewPose camera, boolean snap){ return update(camera, snap, true); }
    // Switching the attitude modifier retains the last pose instead of restoring the initial angle.
    public HologramPlane update(ViewPose camera, boolean snap, boolean orientWithCamera){
        Vec3 point = target(camera);
        if(snap && handle != HologramPlane.Handle.MOVE) point = HologramSnapGrid.snap(point);
        if(handle != HologramPlane.Handle.MOVE) return plane.resize(handle, point, snap);
        if(followingCamera != orientWithCamera){
            referenceRight = carried.right(); referenceUp = carried.up();
            referenceCenter = carried.center().subtract(lastTarget);
            referenceCamera = new Quaterniond(camera.orientation()); referenceRoll = appliedRoll;
            followingCamera = orientWithCamera;
        }
        var rotation = followingCamera ? new Quaterniond(camera.orientation()).mul(new Quaterniond(referenceCamera).invert()) : new Quaterniond();
        var updated = new HologramPlane(point.add(HologramPlane.rotateVector(rotation, referenceCenter)),
                HologramPlane.rotateVector(rotation, referenceRight), HologramPlane.rotateVector(rotation, referenceUp),
                plane.width(), plane.height()).roll(roll - referenceRoll);
        carried = snap ? HologramSnapGrid.snapCanvas(updated) : updated;
        lastTarget = point; appliedRoll = roll;
        return carried;
    }
}
