package com.rieno.gadgetsandgizmos.lib.physics;

import com.rieno.gadgetsandgizmos.lib.geometry.ConvexHull3d;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.joml.Matrix4d;
import org.joml.Vector3d;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;

// Run numerical and bytecode checks without constructing a Minecraft level
public final class SubLevelGravityChecks{
    public static void main(String[] args) throws Exception{
        frames();
        gravityOnly();
        deckHeading();
        supportVelocity();
        transitions();
        transitionBoundaries();
        presentation();
        trackedFeet();
        hulls();
        injections();
        System.out.println("Sublevel gravity: smooth transitions, heading, stationary feet, frame, convex hull and injection target checks passed");
    }

    private static void transitions(){
        var frameA = UUID.randomUUID(); var frameB = UUID.randomUUID();
        var identity = new Quaterniond(); var sideways = new Quaterniond().rotateZ(Math.PI / 2);
        var upsideDown = new Quaterniond().rotateX(Math.PI);
        var transition = new com.rieno.gadgetsandgizmos.lib.geometry.OrientationTransition(8);
        transition.update(null, null, 0);
        require(transition.sample(0) == null, "Ordinary world gravity must have no custom rotation");
        transition.update(frameA, sideways, 1);
        sameRotation(transition.sample(1), identity, "Entry must begin at the previous world pose");
        sameRotation(transition.sample(5), new Quaterniond().rotateZ(Math.PI / 4), "Halfway through entry must rotate halfway");
        double previous = 0;
        for(int index = 0; index <= 240; index++){
            var sample = transition.sample(1 + index / 30D);
            double angle = rotationDistance(identity, sample);
            require(angle >= previous - 1E-8 && angle - previous < .02, "Entry must advance continuously at render frequency");
            require(Math.abs(sample.lengthSquared() - 1) < 1E-9, "Transition rotations must stay normalized");
            Vec3 feet = new Vec3(7, 20, -2);
            Vec3 eyes = SubLevelGravityApi.eyePosition(feet, sample, 1.62);
            require(Math.abs(eyes.distanceTo(feet) - 1.62) < 1E-9, "Transition eye height must pivot about fixed feet");
            Vec3 motion = new Vec3(.2, -.08, .4);
            var v = sample.transform(new Vector3d(motion.x, motion.y, motion.z));
            require(Math.abs(v.length() - motion.length()) < 1E-9, "Easing must not add momentum or speed");
            previous = angle;
        }
        sameRotation(transition.sample(9), sideways, "Entry must finish at the exact new orientation");
        var moved = new Quaterniond().rotateZ(1.7).rotateX(.12);
        transition.update(frameA, moved, 10);
        sameRotation(transition.sample(10), moved, "Steady ship rotation must not acquire transition lag");
        transition.update(null, null, 11);
        sameRotation(transition.sample(11), moved, "Leaving must retain the old rotation at its start");
        require(transition.sample(18.99) != null, "Exit remains active until its last render sample");
        require(transition.sample(19) == null, "Exit must release the custom frame exactly when upright");
        transition.update(frameA, sideways, 20);
        var interrupted = transition.sample(23);
        transition.update(frameB, upsideDown, 23);
        sameRotation(transition.sample(23), interrupted, "Changing ships midway must not snap");
        sameRotation(transition.sample(31), upsideDown, "Opposing gravity must settle at its exact target");
        var beforeExit = transition.sample(32);
        transition.update(null, null, 32);
        sameRotation(transition.sample(32), beforeExit, "Upside-down exit begins at the displayed pose");
        var turningUpright = transition.sample(35);
        transition.update(frameA, sideways, 35);
        sameRotation(transition.sample(35), turningUpright, "Re-entering during exit must continue from its current angle");
        sameRotation(transition.sample(43), sideways, "Re-entry must complete within one transition duration");
        var rendered = new Quaterniond().rotateZ(1.65);
        sameRotation(transition.sample(rendered, 44), rendered, "Rendered ship poses refine the target without starting another transition");
        var sample = transition.sample(44); sample.identity();
        sameRotation(transition.sample(44), sideways, "Returned quaternions must not expose retained state");
        transition.reset(); transition.update(frameA, new Quaterniond(0, 0, 0, -1), 50);
        sameRotation(transition.sample(54), identity, "Quaternion sign changes must not introduce a full spin");
        transition.reset(); transition.update(frameA, sideways, 60);
        var sameTime = transition.sample(63.4);
        for(int i = 0; i < 30; i++) transition.update(frameA, sideways, 63);
        sameRotation(transition.sample(63.4), sameTime, "Extra collision or render queries must not accelerate animation");
        transition.reset(); transition.update(frameA, sideways, 70); transition.update(frameA, sideways, 2);
        sameRotation(transition.sample(2), identity, "A reset simulation clock must discard the previous transition");
        for(double invalid : new double[]{0, -1, Double.NaN, Double.POSITIVE_INFINITY}){
            boolean rejected = false;
            try{ new com.rieno.gadgetsandgizmos.lib.geometry.OrientationTransition(invalid); }catch(IllegalArgumentException expected){ rejected = true; }
            require(rejected, "Invalid transition durations must be rejected");
        }
        for(var invalid : List.of(new Quaterniond(0, 0, 0, 0), new Quaterniond(Double.NaN, 0, 0, 1))){
            boolean rejected = false;
            try{ transition.update(frameA, invalid, 90); }catch(IllegalArgumentException expected){ rejected = true; }
            require(rejected, "Invalid transition targets must be rejected");
        }
    }
    private static double rotationDistance(org.joml.Quaterniondc a, org.joml.Quaterniondc b){
        return 2 * Math.acos(Math.clamp(Math.abs(a.dot(b)), 0, 1));
    }

    private static void transitionBoundaries(){
        for(Quaterniond tilt : List.of(new Quaterniond(), new Quaterniond().rotateX(.7),
                new Quaterniond().rotateZ(Math.PI / 2), new Quaterniond().rotateX(Math.PI))){
            var transition = new com.rieno.gadgetsandgizmos.lib.geometry.OrientationTransition(8);
            UUID frame = UUID.randomUUID();
            transition.update(frame, tilt, 0);
            transition.update(null, null, 10);
            for(int tick = 10; tick <= 19; tick++){
                boolean active = tick < 18;
                for(int substep = 0; substep <= 8; substep++){
                    double partial = substep / 8D;
                    var sampled = transition.sampleTick(tick, partial);
                    require((sampled != null) == active,
                            "Entry/exit collision substeps must agree on whether the gravity frame owns the feet anchor");
                    var rendered = transition.sampleTick(null, tick, partial);
                    require((rendered != null) == active, "Rendering must share the collision frame lifetime");
                    if(tick == 17 && substep == 8) sameRotation(sampled, new Quaterniond(),
                            "The final exit substep must retain an identity frame before releasing it next tick");
                    if(sampled != null) sameRotation(sampled, rendered, "Exit rendering must keep the exact eased orientation");
                }
            }
            require(transition.sample(18) == null, "Ordinary continuous sampling must still finish at the requested time");
        }
    }
    private static void sameRotation(org.joml.Quaterniondc a, org.joml.Quaterniondc b, String message){
        require(a != null && b != null && rotationDistance(a, b) < 1E-7, message);
    }

    private static void gravityOnly(){
        Quaterniond tilt = new Quaterniond().rotateZ(0.47).rotateX(-0.31);
        Vec3 authoredUp = new Vec3(0, 1, 0);
        Quaterniond reference = SubLevelGravityApi.frameOrientation(tilt, authoredUp);
        for(int idx = 0; idx < 32; idx++){
            Quaterniond turned = new Quaterniond(tilt).rotateY(idx * 0.19);
            Quaterniond frame = SubLevelGravityApi.frameOrientation(turned, authoredUp);
            Vector3d heading = new Vector3d(0.3, 0.2, -0.7);
            require(frame.transform(new Vector3d(heading)).distance(reference.transform(new Vector3d(heading))) < 1.0E-9,
                    "Ship yaw must not change the gravity frame or movement heading");
            Quaterniond level = SubLevelGravityApi.frameOrientation(new Quaterniond().rotateY(idx * 0.19), authoredUp);
            require(level.transform(new Vector3d(heading)).distance(heading) < 1.0E-9,
                    "Entering a level ship at any yaw must not rotate the player");
        }
        for(Vec3 up : List.of(new Vec3(0, 1, 0), new Vec3(0, -1, 0), new Vec3(1, 0, 0), new Vec3(0, 0, 1),
                new Vec3(0.3, 0.9, -0.2).normalize())){
            for(int yaw = 0; yaw < 360; yaw += 15){
                Vec3 movement = SubLevelGravityApi.movementInput(new Vec3(0, 0, 1), 1, yaw, up);
                require(Math.abs(movement.dot(up)) < 1.0E-9, "Player input must stay tangent to local gravity");
                require(Math.abs(movement.length() - 1) < 1.0E-9, "Projected input must retain its speed");
                double angle = Math.toRadians(yaw);
                Quaterniond tiltFrame = SubLevelGravityApi.frameOrientation(new Quaterniond(), up);
                Vector3d facing = tiltFrame.transform(new Vector3d(-Math.sin(angle), 0, Math.cos(angle)));
                require(new Vector3d(movement.x, movement.y, movement.z).distance(facing) < 1.0E-9,
                        "Forward movement must follow the gravity-aligned camera heading");
                Vector3d right = tiltFrame.transform(new Vector3d(Math.cos(angle), 0, Math.sin(angle)));
                Vec3 strafe = SubLevelGravityApi.movementInput(new Vec3(1, 0, 0), 1, yaw, up);
                require(new Vector3d(strafe.x, strafe.y, strafe.z).distance(right) < 1.0E-9,
                        "Strafing must follow the rolled camera's right axis");
            }
            require(SubLevelGravityApi.movementInput(Vec3.ZERO, 1, 47, up).equals(Vec3.ZERO),
                    "No input must produce no tangential motion");
        }
    }

    private static void supportVelocity(){
        Quaterniond prev = new Quaterniond();
        Vec3 velocity = new Vec3(0, -.0784, 0);
        for(int step = 1; step <= 720; step++){
            Quaterniond next = new Quaterniond().rotateZ(step * Math.PI / 180);
            velocity = SubLevelGravityApi.supportVelocity(velocity, prev, next);
            Vector3d up = next.transform(new Vector3d(0, 1, 0));
            require(new Vector3d(velocity.x, velocity.y, velocity.z).add(up.mul(.0784)).length() < 1E-9,
                    "Grounded gravity must not become sideways velocity as a deck turns");
            prev = next;
        }
        Quaterniond next = new Quaterniond().rotateZ(.4);
        Vec3 walking = new Vec3(.2, 0, -.3), jumping = new Vec3(.2, .42, -.3);
        require(SubLevelGravityApi.supportVelocity(walking, new Quaterniond(), next).distanceTo(walking) < 1E-9,
                "Turning support must retain world-space walking momentum");
        require(SubLevelGravityApi.supportVelocity(jumping, new Quaterniond(), next).distanceTo(jumping) < 1E-9,
                "Turning support must retain upward jump momentum");
        Vec3 falling = walking.add(0, -.0784, 0);
        Vector3d normal = next.transform(new Vector3d(0, -.0784, 0));
        Vec3 expected = walking.add(normal.x, normal.y, normal.z);
        require(SubLevelGravityApi.supportVelocity(falling, new Quaterniond(), next).distanceTo(expected) < 1E-9,
                "Only the grounded downward component follows the new normal");
    }

    private static void deckHeading(){
        for(Vec3 up : List.of(new Vec3(0, 1, 0), new Vec3(0, -1, 0), new Vec3(1, 0, 0),
                new Vec3(0, 0, 1), new Vec3(.3, .9, -.2).normalize())){
            for(int idx = 0; idx < 32; idx++){
                Quaterniond prev = new Quaterniond().rotateXYZ(idx * .13, idx * -.21, idx * .27);
                require(Math.abs(SubLevelGravityApi.headingChange(prev, prev, up)) < 1E-8,
                        "An unchanged deck must not turn the player on entry");
                double angle = .17;
                Quaterniond next = new Quaterniond(prev).rotateAxis(angle, up.x, up.y, up.z);
                double yaw = SubLevelGravityApi.headingChange(prev, next, up);
                require(Math.abs(yaw + Math.toDegrees(angle)) < 1E-7,
                        "Deck yaw must carry the player around configured gravity up at every attitude");
                require(Math.abs(yaw - SubLevelGravityApi.headingChange(prev, new Quaterniond(next).mul(-1), up)) < 1E-7,
                        "Quaternion sign changes must not add a spin");
                Vec3 oldMotion = SubLevelGravityApi.movementInput(new Vec3(0, 0, 1), 1, 37,
                        vector(SubLevelGravityApi.frameOrientation(prev, up).transform(new Vector3d(0, 1, 0))));
                Vec3 newMotion = SubLevelGravityApi.movementInput(new Vec3(0, 0, 1), 1, (float) (37 + yaw),
                        vector(SubLevelGravityApi.frameOrientation(next, up).transform(new Vector3d(0, 1, 0))));
                Vector3d carried = new Quaterniond(next).mul(new Quaterniond(prev).conjugate())
                        .transform(new Vector3d(oldMotion.x, oldMotion.y, oldMotion.z));
                require(carried.distance(new Vector3d(newMotion.x, newMotion.y, newMotion.z)) < 1E-6,
                        "Forward input must follow the carried camera heading");
            }
            Quaterniond prev = new Quaterniond();
            for(int step = 1; step <= 720; step++){
                Quaterniond next = new Quaterniond().rotateZ(step * Math.PI / 180).rotateY(step * .013).rotateX(.1);
                double delta = SubLevelGravityApi.headingChange(prev, next, up);
                Quaterniond expected = new Quaterniond(next).mul(new Quaterniond(prev).conjugate())
                        .mul(SubLevelGravityApi.frameOrientation(prev, up));
                Quaterniond actual = SubLevelGravityApi.frameOrientation(next, up).rotateY(-Math.toRadians(delta));
                sameRotation(expected, actual, "Heading and tilt must together follow the deck through sideways and inverted poses");
                prev = next;
            }
        }
        double wrap = SubLevelGravityApi.headingChange(new Quaterniond().rotateY(Math.toRadians(179)),
                new Quaterniond().rotateY(Math.toRadians(-179)), new Vec3(0, 1, 0));
        require(Math.abs(wrap + 2) < 1E-8, "Crossing the yaw wrap must carry only the two-degree change");
    }

    private static Vec3 vector(Vector3d vector){ return new Vec3(vector.x, vector.y, vector.z); }

    private static void presentation(){
        Vec3 feet = new Vec3(12.3, -4.2, 7.9);
        for(int idx = 0; idx < 32; idx++){
            Quaterniond pose = new Quaterniond().rotateXYZ(idx * 0.13, idx * -0.21, idx * 0.27);
            Quaterniond tilt = SubLevelGravityApi.frameOrientation(pose, new Vec3(0, 1, 0));
            Vector3d expectedUp = pose.transform(new Vector3d(0, 1, 0));
            require(tilt.transform(new Vector3d(0, 1, 0)).distance(expectedUp) < 1.0E-9,
                    "Rendered player up must match physical gravity up");
            Vec3 eyes = SubLevelGravityApi.eyePosition(feet, tilt, 1.62);
            Vec3 axis = eyes.subtract(feet).scale(1 / 1.62);
            require(new Vector3d(axis.x, axis.y, axis.z).distance(expectedUp) < 1.0E-9,
                    "Eyes must sit above the physical feet along gravity up");
            Vec3 pivot = eyes.subtract(feet);
            Vec3 eyeDifference = new Vec3(0.1, -0.03, 0.05);
            Vec3 correction = SubLevelGravityApi.renderPivotCorrection(tilt, pivot, eyeDifference);
            Matrix4d model = new Matrix4d().translate(-eyeDifference.x, -eyeDifference.y, -eyeDifference.z)
                    .translate(pivot.x, pivot.y, pivot.z).rotate(tilt).translate(-pivot.x, -pivot.y, -pivot.z)
                    .translate(correction.x, correction.y, correction.z);
            require(model.transformPosition(new Vector3d()).length() < 1.0E-9,
                    "The rendered feet must remain anchored despite eye-pivot rotation and pose interpolation");
            Vector3d head = model.transformPosition(new Vector3d(0, 1.62, 0));
            require(head.distance(new Vector3d(pivot.x, pivot.y, pivot.z)) < 1.0E-9,
                    "Rendered head and camera eyes must use the same tilt and feet pivot");
        }
    }

    private static void trackedFeet(){
        Vec3 feet = new Vec3(12.3, -4.2, 7.9);
        double height = 1.8;
        for(int idx = 0; idx < 32; idx++){
            Quaterniond pose = new Quaterniond().rotateXYZ(idx * 0.13, idx * -0.21, idx * 0.27);
            Vector3d axis = SubLevelGravityApi.frameOrientation(pose, new Vec3(0, 1, 0)).transform(new Vector3d(0, 1, 0));
            Vec3 up = new Vec3(axis.x, axis.y, axis.z);
            Vec3 center = SubLevelGravityApi.collisionCenter(feet, up, height);
            Vec3 restored = SubLevelGravityApi.feetFromCollisionCenter(center, up, height);
            require(restored.distanceTo(feet) < 1.0E-9, "A static tilted deck must not move the player's anchor");
            for(int step = 0; step < 8; step++){
                Vector3d nextAxis = SubLevelGravityApi.frameOrientation(new Quaterniond().rotateZ(step * 0.17), new Vec3(0, 1, 0))
                        .transform(new Vector3d(0, 1, 0));
                Vec3 nextUp = new Vec3(nextAxis.x, nextAxis.y, nextAxis.z);
                center = center.subtract(up.scale(height / 2)).add(nextUp.scale(height / 2));
                up = nextUp;
                require(center.subtract(up.scale(height / 2)).distanceTo(feet) < 1.0E-9,
                        "Collision substeps must pivot around stationary feet");
            }
        }
    }

    private static void frames(){
        List<Vec3> directions = List.of(new Vec3(1, 0, 0), new Vec3(-1, 0, 0), new Vec3(0, 1, 0),
                new Vec3(0, -1, 0), new Vec3(0, 0, 1), new Vec3(0, 0, -1), new Vec3(2, 3, -4));
        for(int idx = 0; idx < 16; idx++){
            Quaterniond pose = new Quaterniond().rotateXYZ(idx * 0.213, idx * -0.311, idx * 0.179);
            for(Vec3 up : directions){
                var frame = SubLevelGravityApi.frameOrientation(pose, up);
                Vector3d expected = pose.transform(new Vector3d(up.x, up.y, up.z).normalize());
                Vector3d actual = frame.transform(new Vector3d(0, 1, 0));
                require(expected.distance(actual) < 1.0E-9, "Configured up must rotate with the body");
                Vector3d velocity = new Vector3d(0.4, -0.08, 0.3);
                Vector3d roundTrip = frame.transformInverse(frame.transform(new Vector3d(velocity)));
                require(velocity.distance(roundTrip) < 1.0E-9, "Movement must round-trip without changing speed");
                Vector3d down = frame.transform(new Vector3d(0, -0.08, 0));
                require(down.dot(actual) < -0.079999, "Gravity must act against configured up");
                require(frame.transform(new Vector3d(1, 0, 0)).dot(actual) < 1.0E-9,
                        "Walking must stay tangent to the deck");
            }
        }
        for(Vec3 invalid : List.of(Vec3.ZERO, new Vec3(Double.NaN, 1, 0), new Vec3(0, Double.POSITIVE_INFINITY, 0),
                new Vec3(Double.MAX_VALUE, 1, 0))){
            try{
                new SubLevelGravityApi.Frame(UUID.randomUUID(), invalid);
                throw new AssertionError("Invalid gravity frame was accepted");
            }catch(IllegalArgumentException expected){}
        }
    }

    private static void hulls(){
        var wedge = ConvexHull3d.of(List.of(point(0, 0, 0), point(4, 0, 0), point(0, 4, 0), point(0, 0, 4)));
        require(wedge.contains(0.5, 0.5, 0.5), "Enclosed hull air must be included");
        require(wedge.contains(4, 0, 0), "Hull boundary must be included");
        require(!wedge.contains(3, 3, 3), "Empty bounding-box corners must not count as hull interior");
        require(!wedge.contains(-0.01, 0, 0), "Exterior points must be excluded");
        Random random = new Random(7357);
        List<ConvexHull3d.Point> cube = new ArrayList<>();
        for(int x = 0; x <= 1; x++) for(int y = 0; y <= 1; y++) for(int z = 0; z <= 1; z++) cube.add(point(x, y, z));
        for(int idx = 0; idx < 30; idx++) cube.add(point(random.nextDouble(), random.nextDouble(), random.nextDouble()));
        for(int idx = 0; idx < 20; idx++){
            java.util.Collections.shuffle(cube, random);
            var hull = ConvexHull3d.of(cube);
            for(var vertex : cube) require(hull.contains(vertex.x(), vertex.y(), vertex.z()), "Hull must retain every source vertex");
            require(hull.contains(0.5, 0.5, 0.5) && !hull.contains(0.5, 1.01, 0.5), "Cube interior/exterior classification");
        }
        require(!ConvexHull3d.of(List.of(point(0, 0, 0), point(1, 0, 0), point(0, 1, 0), point(1, 1, 0)))
                .contains(0.5, 0.5, 0), "Degenerate geometry must not invent a volume");
    }

    // Catch injector owner/descriptor changes against the exact pinned Minecraft and Sable jars
    private static void injections() throws IOException{
        for(String name : List.of("Player", "Entity", "Boat", "Orientation", "Travel", "PlayerTravel", "Movement", "ServerPlayer", "Connection",
                "View", "Collision", "Eye", "EyeInterpolation", "Camera", "Render", "Pose", "Yaw")){
            ClassNode mixin = read("com/rieno/gadgetsandgizmos/lib/mixin/SubLevelGravity" + name + "Mixin");
            AnnotationNode metadata = mixin.invisibleAnnotations.stream().filter(val -> val.desc.endsWith("/Mixin;")).findFirst().orElseThrow();
            @SuppressWarnings("unchecked") List<Type> targets = (List<Type>) value(metadata, "value");
            ClassNode target = read(targets.getFirst().getInternalName());
            for(MethodNode method : mixin.methods){
                if(method.visibleAnnotations == null) continue;
                for(AnnotationNode annotation : method.visibleAnnotations){
                    if(value(annotation, "method") == null) continue;
                    @SuppressWarnings("unchecked") List<String> methods = (List<String>) value(annotation, "method");
                    List<MethodNode> candidates = target.methods.stream().filter(candidate -> methods.contains(candidate.name)
                            || methods.contains(candidate.name + candidate.desc)).toList();
                    require(!candidates.isEmpty(), "Missing injection method " + target.name + methods);
                    Object ats = value(annotation, "at");
                    if(ats == null) continue;
                    List<?> locations = ats instanceof List<?> list ? list : List.of(ats);
                    for(Object location : locations){
                        String invoked = (String) value((AnnotationNode) location, "target");
                        if(invoked == null) continue;
                        boolean found = false;
                        for(MethodNode candidate : candidates) for(var insn : candidate.instructions){
                            if(insn instanceof MethodInsnNode call && invoked.equals("L" + call.owner + ";" + call.name + call.desc)) found = true;
                        }
                        require(found, "Missing invocation " + invoked + " in " + target.name + methods);
                    }
                }
            }
        }
    }

    private static Object value(AnnotationNode annotation, String name){
        if(annotation.values == null) return null;
        for(int idx = 0; idx < annotation.values.size(); idx += 2){
            if(name.equals(annotation.values.get(idx))) return annotation.values.get(idx + 1);
        }
        return null;
    }

    private static ClassNode read(String name) throws IOException{
        try(var stream = SubLevelGravityChecks.class.getClassLoader().getResourceAsStream(name + ".class")){
            if(stream == null) throw new AssertionError("Missing class " + name);
            ClassNode res = new ClassNode();
            new ClassReader(stream).accept(res, ClassReader.SKIP_FRAMES);
            return res;
        }
    }

    private static ConvexHull3d.Point point(double x, double y, double z){ return new ConvexHull3d.Point(x, y, z); }
    private static void require(boolean value, String message){ if(!value) throw new AssertionError(message); }
}
