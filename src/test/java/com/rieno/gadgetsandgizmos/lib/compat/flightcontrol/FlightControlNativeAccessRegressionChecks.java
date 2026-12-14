package com.rieno.gadgetsandgizmos.lib.compat.flightcontrol;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import com.rieno.gadgetsandgizmos.lib.physics.SableBodyFrameView;
import com.rieno.gadgetsandgizmos.lib.scm.ScmOrientation;
import dev.ryanhcode.sable.companion.math.Pose3d;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import ace.flight.physics.AttitudeTargetUtil;

// Exercise native seat-link signatures and craft-frame direction sampling.
public final class FlightControlNativeAccessRegressionChecks{
    public static void main(String[] args) throws Exception{
        var position = new BlockPos(4, 8, 12);
        var legacy = new LegacyController();
        require(FlightControlNativeAccess.linkMouseSeat(legacy, position) && position.equals(legacy.seat), "Legacy void setter did not bind");
        require(FlightControlNativeAccess.linkMouseSeat(legacy, null) && legacy.seat == null, "Legacy void setter did not unlink");
        System.out.println("PASS: Legacy void seat links and null unlink requests");

        var current = new CurrentController();
        require(FlightControlNativeAccess.linkMouseSeat(current, position) && position.equals(current.seat), "Current boolean setter did not bind");
        current.accept = false;
        require(!FlightControlNativeAccess.linkMouseSeat(current, BlockPos.ZERO) && position.equals(current.seat), "Native seat rejection was ignored");
        current.accept = true;
        require(FlightControlNativeAccess.linkMouseSeat(current, null) && current.seat == null, "Current boolean setter did not unlink");
        System.out.println("PASS: Current boolean seat links, rejection and unlink requests");

        var terminal = new CreativeTerminal();
        require(FlightControlNativeAccess.linkMouseSeat(terminal, position) && position.equals(terminal.seat), "Inherited creative terminal setter was not resolved");
        require(!FlightControlNativeAccess.linkMouseSeat(null, position), "Missing controller reported success");
        require(!FlightControlNativeAccess.linkMouseSeat(new Object(), position), "Missing native API reported success");
        System.out.println("PASS: Inherited terminal setters and unavailable native APIs");

        try{
            FlightControlNativeAccess.linkMouseSeat(new FailingController(), position);
            throw new AssertionError("Native setter failure was hidden");
        }catch(IllegalArgumentException ex){
            require(ex.getCause() instanceof IllegalStateException, "Native rejection cause was lost");
        }
        System.out.println("PASS: Native execution failures retain their original cause");
        craftForward();
    }

    private static void craftForward() throws Exception{
        var north = new ScmOrientation(Direction.NORTH, Direction.UP);
        var east = new ScmOrientation(Direction.EAST, Direction.UP);
        var physical = new CraftBody(north, new Quaterniond(), new Quaterniond());
        var configured = new CraftBody(east, new Quaterniond(), new Quaterniond());
        var rawForward = AttitudeTargetUtil.rotateBodyToWorld(physical, new Vector3d(0, 0, -1));
        var craftForward = AttitudeTargetUtil.rotateBodyToWorld(configured, new Vector3d(0, 0, -1));
        require(Math.abs(rawForward.dot(craftForward)) < 1.0E-9, "Quarter-turn mismatch was not reproduced");
        require(craftForward.distanceSquared(new Vector3d(1, 0, 0)) < 1.0E-18, "SCM east did not produce an east-facing native reticle");
        for(Direction forward : Direction.values()) for(Direction up : Direction.values()){
            if(!ScmOrientation.isValid(forward, up)) continue;
            var frame = new ScmOrientation(forward, up);
            var logical = new Quaterniond().rotateXYZ(.35, .6, -.2);
            var render = new Quaterniond().rotateXYZ(-.2, 1.1, .4);
            var body = new CraftBody(frame, logical, render);
            var direction = frame.forwardVector();
            var expectedLogical = logical.transform(new Vector3d(direction.x, direction.y, direction.z));
            var expectedRender = render.transform(new Vector3d(direction.x, direction.y, direction.z));
            require(AttitudeTargetUtil.rotateBodyToWorld(body, new Vector3d(0, 0, -1)).distanceSquared(expectedLogical) < 1.0E-18,
                    "Native nose direction ignored the signed craft frame: " + frame);
            require(AttitudeTargetUtil.rotateRenderBodyToWorld(body, new Vector3d(0, 0, -1)).distanceSquared(expectedRender) < 1.0E-18,
                    "Native rendered nose direction ignored the signed craft frame: " + frame);
            var unframed = new CraftBody(north, logical, render);
            var position = new Vector3d(3, 5, 7);
            require(AttitudeTargetUtil.localToRenderWorld(body, position).distanceSquared(
                    AttitudeTargetUtil.localToRenderWorld(unframed, position)) < 1.0E-18, "Craft rotation moved the physical projector origin");
        }
        System.out.println("PASS: Native reticle directions follow all 24 SCM frames without rotating projector positions");
    }

    public static final class CraftBody{
        private final SableBodyFrameView.FramePose logical;
        private final SableBodyFrameView.FramePose rendered;
        public CraftBody(ScmOrientation frame, Quaterniond logical, Quaterniond rendered){
            this.logical = new SableBodyFrameView.FramePose(new Pose3d(new Vector3d(17, 23, 31), logical,
                    new Vector3d(2, 3, 4), new Vector3d(1)), frame);
            this.rendered = new SableBodyFrameView.FramePose(new Pose3d(new Vector3d(17, 23, 31), rendered,
                    new Vector3d(2, 3, 4), new Vector3d(1)), frame);
        }
        public SableBodyFrameView.FramePose logicalPose(){ return logical; }
        public SableBodyFrameView.FramePose renderPose(){ return rendered; }
    }

    private static void require(boolean value, String message){ if(!value) throw new AssertionError(message); }
    public static class LegacyController{
        public BlockPos seat;
        public void setLinkedMouseSeat(BlockPos position){ seat = position; }
    }
    public static class CurrentController{
        public BlockPos seat;
        public boolean accept = true;
        public boolean setLinkedMouseSeat(BlockPos position){ if(!accept) return false; seat = position; return true; }
    }
    public static final class CreativeTerminal extends CurrentController{}
    public static final class FailingController{
        public boolean setLinkedMouseSeat(BlockPos position){ throw new IllegalStateException("Rejected by native controller"); }
    }
}
