package com.rieno.gadgetsandgizmos.lib.compat.letitwalk;

import com.rieno.gadgetsandgizmos.lib.physics.SableLevelApi;
import com.rieno.gadgetsandgizmos.lib.physics.SablePhysicsBodyApi;
import com.rieno.gadgetsandgizmos.lib.physics.SableTransformApi;
import com.rieno.gadgetsandgizmos.lib.scm.ScmPilotControl;
import com.rieno.gadgetsandgizmos.lib.scm.ScmPilotHeightControl;
import com.rieno.gadgetsandgizmos.lib.scm.ScmPilotSpeedControl;
import com.rieno.gadgetsandgizmos.lib.scm.ScmSpeedLimit;
import com.rieno.gadgetsandgizmos.lib.scm.ScmTarget;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;

// Drive every native walker power source through the ordinary SCM probe lifecycle
public final class LetItWalkPilotControl implements ScmPilotControl{
    private final BlockEntity station;
    private final ScmTarget target;
    private LetItWalkApi.Walker controlled;
    private long lastTick = Long.MIN_VALUE;
    private int lastKeys;
    private final ScmPilotSpeedControl speedControl = new ScmPilotSpeedControl();
    private final ScmPilotSpeedControl strafeControl = new ScmPilotSpeedControl();
    private final Object flightOwner = new Object();

    public LetItWalkPilotControl(BlockEntity station, ScmTarget target){ this.station = station; this.target = target; }

    @Override public String adapterId(){ return "let_it_walk_pilot"; }
    @Override public String displayName(){ return "Let It Walk Native Controls"; }
    @Override public boolean suppressesFallbackProbes(){ return true; }
    @Override public String controlGroupId(){
        var walker = core();
        return walker == null ? "let_it_walk:" + target.blockStableId() : walker.controlId();
    }
    @Override public double minControl(){ return 0; }
    @Override public double maxControl(){ return 1; }
    @Override public void apply(double control){ drive(localEffectDirection().scale(control), Vec3.ZERO); }
    @Override public Vec3 localEffectPosition(){ return station.getBlockPos().getCenter(); }
    @Override public Vec3 localEffectDirection(){
        var walker = core();
        Vec3 forward = Vec3.atLowerCornerOf((walker == null ? Direction.NORTH : walker.forward()).getNormal());
        var owner = SableLevelApi.containing(station);
        var body = walker == null ? null : SableLevelApi.containing(walker.host());
        return body == null || owner == null ? forward
                : SableTransformApi.toLocalVector(owner, SableTransformApi.toWorldVector(body, forward));
    }
    @Override public boolean isAvailable(){ return core() != null; }
    @Override public Profile profile(){
        var walker = core();
        return walker == null ? Profile.GROUND : walker.profile();
    }
    @Override public Reading read(){
        var walker = core();
        return walker == null ? new Reading(0, 0, false)
                : new Reading(walker.rpm(), Math.abs(walker.number("throttle", 0)), walker.powered());
    }
    @Override public void drive(Vec3 force, Vec3 torque){ drive(new Command(force, torque, false, false, false, null)); }
    @Override public void drive(Vec3 force, Vec3 torque, boolean jump, boolean crouch){ drive(new Command(force, torque, jump, crouch, false, null)); }

    @Override public void drive(Command command){
        var walker = core();
        if(walker == null){ restore(); return; }
        if(!walker.same(controlled)){
            restore();
            controlled = walker;
        }
        if(!(SableLevelApi.containing(walker.host()) instanceof ServerSubLevel sub)) return;
        var capabilities = walker.profile();
        var owner = SableLevelApi.containing(station);
        if(owner == null) return;
        var requested = command.navigation();
        var navigation = requested == null ? null : new Navigation(
                SableTransformApi.toLocalVector(sub, SableTransformApi.toWorldVector(owner, requested.offset())),
                SableTransformApi.toLocalVector(sub, SableTransformApi.toWorldVector(owner, requested.velocity())),
                requested.speed(), requested.tolerance(), requested.docking(), requested.altitudeOnly());
        Vec3 force = SableTransformApi.toLocalVector(sub, SableTransformApi.toWorldVector(owner, command.force()));
        Vec3 torque = SableTransformApi.toLocalVector(sub, SableTransformApi.toWorldVector(owner, command.torque()));
        Vec3 nativeForward = Vec3.atLowerCornerOf(walker.forward().getNormal());
        if(navigation != null && !navigation.altitudeOnly() && (capabilities.canFly() || walker.flying())) force = navigation.offset().normalize();
        Input input = ScmPilotControl.input(force, torque, nativeForward, new Vec3(0, 1, 0));
        boolean flightRequested = command.hover() || navigation != null && capabilities.canFly() && !navigation.docking()
                || capabilities.canFly() && Math.abs(input.lift()) > 0.05D;
        if(capabilities.canFly() && flightRequested) walker.flight(true);
        if(walker.flying() && !capabilities.canFly() && !walker.flag("jetsStopping")) walker.flight(false);

        int maxGear = walker.maxGear();
        double[] speeds = new double[maxGear + 1];
        double baseSpeed = walker.baseSpeed();
        for(int idx = 0; idx < speeds.length; idx++) speeds[idx] = baseSpeed * walker.gearSpeed(idx);
        double effort = Math.max(Math.abs(input.forward()), Math.abs(input.strafe()));
        double requestedSpeed = navigation == null || navigation.altitudeOnly() ? speeds[maxGear] * effort : navigation.speed();
        requestedSpeed = new ScmSpeedLimit(command.maximumSpeed()).cap(requestedSpeed);
        if(navigation != null && !navigation.altitudeOnly() && walker.flying()){
            Vec3 offset = SableTransformApi.toWorldVector(sub, navigation.offset());
            requestedSpeed *= offset.length() > 1.0E-9D ? Math.hypot(offset.x, offset.z) / offset.length() : 0;
        }
        int gear = ScmPilotSpeedControl.gear(requestedSpeed, speeds);
        if(navigation != null){
            walker.set("gear", gear);
            if(requestedSpeed <= 1.0E-5D){ walker.set("throttle", 0D); walker.set("strafe", 0D); }
        }
        var handle = RigidBodyHandle.of(sub);
        var measured = handle.isValid() ? handle.getLinearVelocity(new Vector3d()) : new Vector3d();
        Vec3 velocity = navigation != null ? navigation.velocity() : command.maximumSpeed() > 0 && handle.isValid()
                ? SableTransformApi.toLocalVector(sub, new Vec3(measured.x, measured.y, measured.z)) : Vec3.ZERO;
        Vec3 forward = nativeForward;
        Vec3 right = forward.cross(new Vec3(0, 1, 0));
        double plane = Math.hypot(input.forward(), input.strafe());
        double forwardSpeed = plane > 1.0E-9D ? requestedSpeed * Math.abs(input.forward()) / plane : 0;
        double strafeSpeed = plane > 1.0E-9D ? requestedSpeed * Math.abs(input.strafe()) / plane : 0;
        long tick = walker.host().getLevel().getGameTime();
        boolean held = speedControl.drive(tick, forwardSpeed, velocity.dot(forward) * Math.signum(input.forward()), speeds[gear]);
        boolean strafeHeld = strafeControl.drive(tick, strafeSpeed, velocity.dot(right) * Math.signum(input.strafe()), speeds[gear] * 0.7D);
        int keys = held ? (input.forward() > 0.05D ? 1 : input.forward() < -0.05D ? 2 : 0) : 0;
        if(strafeHeld && Math.abs(input.strafe()) > 0.05D){
            keys |= 262144 | (input.strafe() > 0.0D ? 8 : 4);
            walker.turn(-input.yaw() * 0.04D);
        }else if(navigation == null){
            keys |= input.yaw() > 0.05D ? 8 : input.yaw() < -0.05D ? 4 : 0;
        }else walker.turn(-input.yaw() * 0.04D);
        if(command.jump()) keys |= 64;
        else if(!walker.flying()){
            int height = navigation != null && navigation.docking()
                    ? ScmPilotHeightControl.direction(navigation.offset().y, Math.min(0.1D, navigation.tolerance()))
                    : ScmPilotHeightControl.direction(input.lift(), 0.05D);
            keys |= height > 0 ? 16 : height < 0 ? 32 : 0;
        }
        if(command.crouch()) keys = (keys & ~16) | 32;
        keys |= gear << 8;
        double lean = WalkerAccess.number(WalkerAccess.type("walker.WalkerBrain"), "MAX_LEAN", Math.toRadians(25));
        walker.lean(input.roll() * lean, input.pitch() * lean);
        lastTick = tick;
        lastKeys = keys;
        walker.input(keys);
        if(walker.flying() && !walker.flag("jetsStopping"))
            LetItWalkFlightControl.request(flightOwner, walker, sub, navigation, navigation == null ? input.lift() : 0, command.maximumSpeed());
        else LetItWalkFlightControl.release(flightOwner, walker);
        showKeys(keys & 15);
    }

    @Override public void restore(){
        var walker = controlled;
        if(walker != null) LetItWalkFlightControl.release(flightOwner, walker);
        if(walker != null && walker.loaded() && walker.number("lastInputTime", -1) == lastTick && walker.number("input", -1) == lastKeys){
            walker.set("throttle", 0D);
            walker.set("strafe", 0D);
            walker.input(0);
            walker.lean(0, 0);
            walker.limb(0, 0, 0);
            showKeys(0);
        }
        controlled = null;
        lastTick = Long.MIN_VALUE;
    }

    private LetItWalkApi.Walker core(){
        if(!SablePhysicsBodyApi.isBlockEntityLoaded(station)) return null;
        var owner = SableLevelApi.containing(station);
        if(owner == null || !owner.getUniqueId().equals(target.subLevelId())) return null;
        var walker = LetItWalkApi.find(station);
        return walker != null && walker.loaded() ? walker : null;
    }

    private void showKeys(int keys){
        if(!WalkerAccess.is(station, "content.PilotControlsBlockEntity") || station.isRemoved()
                || station.getLevel() == null || WalkerAccess.number(station, "keys", 0) == keys) return;
        WalkerAccess.set(station, "keys", keys);
        station.setChanged();
        station.getLevel().sendBlockUpdated(station.getBlockPos(), station.getBlockState(), station.getBlockState(), 3);
    }
}
