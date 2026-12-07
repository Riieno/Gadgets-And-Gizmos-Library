package com.rieno.gadgetsandgizmos.lib.display;

import com.rieno.gadgetsandgizmos.lib.view.ViewPose;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import java.util.List;

public final class HologramPlaneChecks{
    private static int checks;
    public static void main(String[] args){
        net.neoforged.fml.loading.LoadingModList.of(List.of(), List.of(), List.of(), List.of(), java.util.Map.of());
        net.minecraft.SharedConstants.tryDetectVersion(); net.minecraft.server.Bootstrap.bootStrap();
        for(Direction facing : Direction.Plane.HORIZONTAL){
            var plane = HologramPlane.above(facing);
            check(plane.width() == 1 && plane.height() == 1, "A hologram defaults to one block square");
            near(plane.center(), new Vec3(.5, 1.5, .5), "The default occupies the block above its owner");
            near(plane.normal(), Vec3.atLowerCornerOf(facing.getOpposite().getNormal()), "Default canvas is rotated 180 degrees");
            near(HologramPlane.rotateVector(plane.orientation(), new Vec3(1, 0, 0)), plane.right(), "Rendered horizontal axis matches picking");
            near(HologramPlane.rotateVector(plane.orientation(), new Vec3(0, 1, 0)), plane.up(), "Rendered vertical axis matches picking");
            same(plane, HologramPlane.read(plane.toTag()), "Saved plane round trip");
            for(var handle : HologramPlane.Handle.values()){
                Vec3 target = plane.corner(handle);
                var pick = plane.pickHandle(target.add(plane.normal().scale(3)), plane.normal().scale(-1), 4);
                check(pick != null && pick.handle() == handle, "Every visible handle is ray targetable");
            }
            for(int side : new int[]{-1, 1}){
                var hit = plane.intersect(plane.center().add(plane.normal().scale(side * 3)), plane.normal().scale(-side), 4);
                check(hit != null && hit.inside() && hit.distance() == 3 && hit.x() == .5 && hit.y() == .5, "Canvas can be picked from either face");
            }
            check(plane.intersect(plane.center().add(plane.normal()), plane.right(), 4) == null, "Parallel rays do not hit");
            check(plane.intersect(plane.center().add(plane.normal().scale(3)), plane.normal().scale(-1), 2) == null, "Reach/occlusion clips distant planes");
            var outside = plane.intersect(plane.center().add(plane.right().scale(2)).add(plane.normal()), plane.normal().scale(-1), 4);
            check(outside != null && !outside.inside(), "The invisible canvas has finite bounds");
            resize(plane);
        }
        var plane = HologramPlane.above(Direction.NORTH);
        var orientation = new Quaterniond().rotationYXZ(.8, -.3, .4);
        plane = plane.rotate(orientation, new Vec3(2, 3, -5));
        var camera = new ViewPose(new Vec3(0, 1, 0), new Quaterniond().rotationYXZ(.2, .1, .05), 70);
        var drag = new HologramPlaneDrag(plane, HologramPlane.Handle.MOVE, camera);
        same(drag.update(camera), plane, "Grabbing a plane never snaps its rotation or position");
        var movedCamera = new ViewPose(new Vec3(3, 4, 2), new Quaterniond().rotationYXZ(-1.1, .7, -.2), 70);
        var moved = drag.update(movedCamera);
        var oldInverse = new Quaterniond(camera.orientation()).invert();
        var newInverse = new Quaterniond(movedCamera.orientation()).invert();
        near(HologramPlane.rotateVector(oldInverse, plane.right()), HologramPlane.rotateVector(newInverse, moved.right()), "Carry retains relative camera yaw/pitch/roll");
        near(HologramPlane.rotateVector(oldInverse, plane.center().subtract(camera.position())),
                HologramPlane.rotateVector(newInverse, moved.center().subtract(movedCamera.position())), "Carry retains relative camera position");
        drag.scroll(2, true);
        var rolled = drag.update(movedCamera);
        near(rolled.center(), moved.center(), "Manual roll does not translate the plane");
        check(rolled.right().distanceTo(moved.right()) > .1, "Sneak scroll rolls the plane");
        drag.scroll(4, false);
        check(Math.abs(drag.update(movedCamera).center().distanceTo(movedCamera.position()) - moved.center().distanceTo(movedCamera.position()) - 1) < 1E-8, "Scroll changes carry depth");
        var shift = new Vec3(20, -3, 8);
        var transformed = plane.transform(point -> HologramPlane.rotateVector(orientation, point).add(shift), direction -> HologramPlane.rotateVector(orientation, direction));
        var inverse = new Quaterniond(orientation).invert();
        same(plane, transformed.transform(point -> HologramPlane.rotateVector(inverse, point.subtract(shift)), direction -> HologramPlane.rotateVector(inverse, direction)), "Moving-ship local/world conversion round trip");
        var malformed = plane.toTag(); malformed.putDouble("Width", Double.NaN);
        check(HologramPlane.read(malformed) == null, "NaN packets are rejected");
        malformed = plane.toTag(); malformed.getCompound("Center").putDouble("X", Double.POSITIVE_INFINITY);
        check(HologramPlane.read(malformed) == null, "Infinite positions are rejected");
        check(HologramPlane.read(new CompoundTag()) == null, "Missing pose falls back to the default");
        var small = new HologramPlane(plane.center(), plane.right(), plane.up(), HologramPlane.MIN_SIZE, HologramPlane.MIN_SIZE);
        for(var handle : HologramPlane.Handle.values()){
            var pick = small.pickHandle(small.corner(handle).add(small.normal().scale(3)), small.normal().scale(-1), 4);
            check(pick != null && pick.handle() == handle, "Resized canvases retain separate corner and center handles");
        }
        var data = new CompoundTag();
        var defaults = new CompoundTag(); defaults.putInt("size_x", 4); defaults.putInt("offset_y", 8); data.put("Defaults", defaults);
        data.put("TargetData", new CompoundTag()); data.putInt("WidgetWidth", 200);
        var elements = new net.minecraft.nbt.ListTag();
        var bottom = new CompoundTag(); bottom.putString("Type", "button"); bottom.putInt("X", 20); bottom.putInt("Y", 30); bottom.putInt("W", 60); bottom.putInt("H", 40);
        elements.add(bottom); data.put("WidgetElements", elements);
        check(HologramPlane.migrateInputs(data), "Legacy display placement migrates once");
        check(!data.getCompound("Defaults").contains("size_x") && !data.contains("TargetData") && data.getInt("WidgetWidth") == 200 && data.getList("WidgetElements", 10).size() == 1,
                "Migration preserves authored artwork and retires physical inputs");
        data.getCompound("Defaults").putInt("size_x", 7);
        check(!HologramPlane.migrateInputs(data) && data.getCompound("Defaults").getInt("size_x") == 7, "A new custom binding can reuse a retired input name");
        var top = bottom.copy(); top.putString("Type", "slider"); top.putDouble("Rotation", 35); top.putDouble("Scale", 1.7); elements.add(top);
        var layout = WidgetElementLayout.resolve(top, 200, 200, false);
        var point = layout.project(45, 10);
        var hit = WidgetCanvasPicking.pick(elements, 200, 200, point.x(), point.y(), false, tag -> tag, tag -> true);
        check(hit != null && hit.element().getString("Type").equals("slider") && Math.abs(hit.x() - .75) < 1E-8 && Math.abs(hit.y() - .25) < 1E-8,
                "Rotated and scaled control picking matches canvas painting");
        top.putBoolean("Visible", false); elements.set(1, top);
        hit = WidgetCanvasPicking.pick(elements, 200, 200, 50, 50, false, tag -> tag, tag -> true);
        check(hit != null && hit.element().getString("Type").equals("button"), "Invisible controls do not cover visible nested canvas contents");
        top.putDouble("Min", -10); top.putDouble("Max", 10); top.putDouble("Step", 2);
        check(WidgetControlValues.slider(top, .76) == 6 && WidgetControlValues.slider(top, 2) == 10 && WidgetControlValues.slider(top, -1) == -10,
                "Server slider values clamp and step from pointer fractions");
        var parentRotation = new Quaterniond().rotationYXZ(.9, .4, .2);
        var parentOffset = new Vec3(12, 9, -30);
        var localCamera = HologramPlaneDrag.cameraInSpace(camera, position -> HologramPlane.rotateVector(parentRotation, position).add(parentOffset), direction -> HologramPlane.rotateVector(parentRotation, direction));
        near(localCamera.position(), HologramPlane.rotateVector(parentRotation, camera.position()).add(parentOffset), "Camera position follows moving owner coordinates");
        near(localCamera.forward(), HologramPlane.rotateVector(parentRotation, camera.forward()), "Camera rotation follows moving owner coordinates");
        canvasChecks();
        editTargetChecks();
        largePlaneCarryChecks();
        edgeAndGridChecks();
        attitudeAndDepthChecks();
        freeToGridRecoveryChecks();
        emissiveChecks();
        System.out.println("Hologram plane checks passed: " + checks);
    }
    private static void editTargetChecks(){
        var original = HologramPlane.above(Direction.NORTH);
        var rotated = original.rotate(new Quaterniond().rotationYXZ(.8, -.4, .3), new Vec3(3, 5, -2));
        var wide = new HologramPlane(rotated.center(), rotated.right(), rotated.up(), 3, 2);
        var small = new HologramPlane(original.center(), original.right(), original.up(), HologramPlane.MIN_SIZE, HologramPlane.MIN_SIZE);
        for(var plane : List.of(original, rotated, wide, small)){
            for(int side : new int[]{-1, 1}){
                for(double x : new double[]{.2, .5, .8}) for(double y : new double[]{.2, .5, .8}){
                    Vec3 point = plane.point(x, y), eye = point.add(plane.normal().scale(side * 3));
                    var pick = plane.pickEditTarget(eye, plane.normal().scale(-side), 4);
                    check(pick != null && pick.handle() == HologramPlane.Handle.MOVE, "The whole pane can be carried from either face, including off-center points");
                }
                for(var handle : HologramPlane.Handle.values()){
                    if(handle == HologramPlane.Handle.MOVE) continue;
                    var eye = plane.corner(handle).add(plane.normal().scale(side * 3));
                    var pick = plane.pickEditTarget(eye, plane.normal().scale(-side), 4);
                    check(pick != null && pick.handle() == handle, "Corner resize handles retain priority over whole-pane movement");
                }
                var viewer = plane.center().add(plane.normal().scale(side * 3));
                var icon = com.rieno.gadgetsandgizmos.lib.client.render.HologramPlaneHandles.moveOrigin(plane, viewer);
                check(icon.subtract(plane.center()).dot(plane.normal()) * side > .01, "Move arrows render on the viewer's side ahead of widget and camera layers");
                check(icon.distanceTo(plane.center()) < plane.moveRadius(), "Visible move arrows remain within the center grab region");
            }
            var outside = plane.point(1.4, .5).add(plane.normal().scale(3));
            check(plane.pickEditTarget(outside, plane.normal().scale(-1), 4) == null, "Whole-pane dragging does not extend outside the canvas");
            var offCenter = plane.point(.2, .5);
            var eye = offCenter.add(plane.normal().scale(3));
            check(plane.pickEditTarget(eye, plane.normal().scale(-1), 2) == null, "Reach and world occlusion still bound whole-pane picking");
            var camera = new ViewPose(eye, plane.orientation(), 70);
            var drag = new HologramPlaneDrag(plane, HologramPlane.Handle.MOVE, camera, offCenter);
            same(drag.update(camera), plane, "Grabbing away from the center does not snap the plane");
            var nextCamera = new ViewPose(eye.add(new Vec3(.3, .1, -.2)), new Quaterniond(camera.orientation()).rotateYXZ(.3, -.2, .1), 70);
            var carried = drag.update(nextCamera);
            var initial = HologramPlane.rotateVector(new Quaterniond(camera.orientation()).invert(), offCenter.subtract(eye));
            var current = HologramPlane.rotateVector(new Quaterniond(nextCamera.orientation()).invert(), carried.point(.2, .5).subtract(nextCamera.position()));
            near(initial, current, "The grabbed off-center point stays fixed relative to the camera while carrying and turning");
        }
    }
    private static void emissiveChecks(){
        int ambient = net.minecraft.client.renderer.LightTexture.pack(3, 7);
        check(com.rieno.gadgetsandgizmos.lib.client.ui.HologramPlaneCanvasRenderer.light(true, ambient)
                == net.minecraft.client.renderer.LightTexture.FULL_BRIGHT, "Emissive canvases ignore ambient darkness");
        check(com.rieno.gadgetsandgizmos.lib.client.ui.HologramPlaneCanvasRenderer.light(false, ambient) == ambient,
                "Non-emissive canvases retain the sampled world light");
        var poses = new com.mojang.blaze3d.vertex.PoseStack();
        var vertices = new LightingVertices();
        var types = new java.util.ArrayList<net.minecraft.client.renderer.RenderType>();
        net.minecraft.client.renderer.MultiBufferSource buffers = type -> { types.add(type); return vertices; };
        var canvas = com.rieno.gadgetsandgizmos.lib.client.ui.HologramPlaneCanvasRenderer.surface(poses, buffers, null, false, ambient);
        canvas.quad(0, 0, 4, 0, 4, 4, 0, 4, -1, 0);
        check(vertices.count == 4 && vertices.lights.equals(java.util.List.of(ambient, ambient, ambient, ambient)),
                "Every non-emissive widget vertex receives its actual world light");
        check(types.getLast().format().contains(com.mojang.blaze3d.vertex.VertexFormatElement.UV2),
                "Widget geometry uses a lightmapped vertex format rather than the old unlit shader");
        vertices.clear();
        var texture = net.minecraft.resources.ResourceLocation.withDefaultNamespace("textures/block/white_concrete.png");
        canvas.draw(new com.rieno.gadgetsandgizmos.lib.client.render.GuiTextureRegion(texture, 16, 16, 0, 0, 16, 16), 0, 0, 16, 16);
        check(vertices.count == 4 && vertices.lights.equals(java.util.List.of(ambient, ambient, ambient, ambient)),
                "Image pixels receive the same ambient light as widget shapes");
        check(types.getLast().format().contains(com.mojang.blaze3d.vertex.VertexFormatElement.UV2)
                && types.getLast().format().contains(com.mojang.blaze3d.vertex.VertexFormatElement.UV0), "Textured surfaces retain both image and lightmap coordinates");
        vertices.clear();
        var emissive = com.rieno.gadgetsandgizmos.lib.client.ui.HologramPlaneCanvasRenderer.surface(poses, buffers, null, true, ambient);
        emissive.quad(0, 0, 4, 0, 4, 4, 0, 4, -1, 0);
        check(vertices.count == 4 && vertices.lights.isEmpty(), "Emissive geometry retains the original unlit rendering path");
        var controls = new com.rieno.gadgetsandgizmos.lib.client.view.ProjectedViewControlCanvas(poses, buffers, texture, 0, ambient);
        check(((com.rieno.gadgetsandgizmos.lib.client.view.ProjectedViewControlCanvas)controls.layer(2)).light() == ambient,
                "Camera overlay layers preserve the selected hologram lighting");
        var legacy = new com.rieno.gadgetsandgizmos.lib.client.view.ProjectedViewControlCanvas(poses, buffers, texture, 0);
        check(legacy.light() == net.minecraft.client.renderer.LightTexture.FULL_BRIGHT, "Existing projected control API callers stay full-bright");
    }
    private static final class LightingVertices implements com.mojang.blaze3d.vertex.VertexConsumer{
        private int count;
        private final java.util.List<Integer> lights = new java.util.ArrayList<>();
        private void clear(){ count = 0; lights.clear(); }
        @Override public com.mojang.blaze3d.vertex.VertexConsumer addVertex(float x, float y, float z){ count++; return this; }
        @Override public com.mojang.blaze3d.vertex.VertexConsumer setColor(int r, int g, int b, int a){ return this; }
        @Override public com.mojang.blaze3d.vertex.VertexConsumer setUv(float u, float v){ return this; }
        @Override public com.mojang.blaze3d.vertex.VertexConsumer setUv1(int u, int v){ return this; }
        @Override public com.mojang.blaze3d.vertex.VertexConsumer setUv2(int u, int v){ lights.add(u | v << 16); return this; }
        @Override public com.mojang.blaze3d.vertex.VertexConsumer setNormal(float x, float y, float z){ return this; }
    }
    private static void attitudeAndDepthChecks(){
        var plane = HologramPlane.above(Direction.NORTH).rotate(new Quaterniond().rotationYXZ(.3, -.2, .1), new Vec3(.5, 1.5, .5));
        var camera = new ViewPose(new Vec3(.5, 1.5, 4), new Quaterniond(), 70);
        Vec3 anchor = plane.point(.2, .5);
        var drag = new HologramPlaneDrag(plane, HologramPlane.Handle.MOVE, camera, anchor);
        same(drag.update(camera, false, false), plane, "Starting a normal carry retains position and attitude");
        var nextCamera = new ViewPose(new Vec3(1, 2, 4), new Quaterniond().rotationYXZ(.45, -.2, .12), 70);
        var moved = drag.update(nextCamera, false, false);
        near(moved.right(), plane.right(), "Normal carry keeps the pane's yaw and roll when the camera turns");
        near(moved.up(), plane.up(), "Normal carry keeps the pane's pitch when the camera turns");
        check(moved.center().distanceTo(plane.center()) > .2, "The pane still follows camera movement with fixed attitude");
        same(drag.update(nextCamera, false, true), moved, "Pressing Shift does not jump to the original camera-relative attitude");
        var turnCamera = new ViewPose(nextCamera.position(), new Quaterniond().rotationYXZ(.8, .1, -.2), 70);
        var turned = drag.update(turnCamera, false, true);
        var rotation = new Quaterniond(turnCamera.orientation()).mul(new Quaterniond(nextCamera.orientation()).invert());
        near(turned.right(), HologramPlane.rotateVector(rotation, moved.right()), "Holding Shift turns the plane relative to the current camera");
        near(turned.up(), HologramPlane.rotateVector(rotation, moved.up()), "Holding Shift permits camera-relative tilt");
        same(drag.update(turnCamera, false, false), turned, "Releasing Shift retains the new attitude without a position jump");
        var finalCamera = new ViewPose(turnCamera.position().add(.2, -.1, .3), new Quaterniond().rotationYXZ(-.3, .4, .2), 70);
        var retained = drag.update(finalCamera, false, false);
        near(retained.right(), turned.right(), "After releasing Shift the newly chosen angle remains fixed");
        near(retained.up(), turned.up(), "Fixed-attitude movement retains the newly chosen tilt");
        drag.scrollDepth(4);
        var depthMoved = drag.update(finalCamera, false, false);
        check(depthMoved.center().distanceTo(retained.center()) > .99, "Dedicated depth scroll moves the pane one block for four notches");
        near(depthMoved.right(), retained.right(), "Depth scroll does not rotate the pane");
        near(depthMoved.up(), retained.up(), "Depth scroll does not tilt the pane");
        drag.scrollDepth(-4);
        same(drag.update(finalCamera, false, false), retained, "Backward depth scroll returns to the same pose");
        for(var handle : HologramPlane.Handle.values()){
            var flat = HologramPlane.above(Direction.NORTH);
            Vec3 point = flat.corner(handle);
            var view = new ViewPose(point.add(flat.normal().scale(3)), flat.orientation(), 70);
            var selected = new HologramPlaneDrag(flat, handle, view, point);
            var before = selected.update(view, false, false);
            Vec3 target = selected.target(view);
            selected.scrollDepth(2);
            near(selected.target(view), target.add(view.forward().scale(.5)), "Depth wheel moves every selected corner, edge and pane along its grabbed ray");
            var after = selected.update(view, false, false);
            check(after.center().distanceTo(before.center()) > .01 || after.normal().distanceTo(before.normal()) > .01,
                    "Depth input changes each selected handle's actual plane pose");
            selected.scrollDepth(-2);
            same(selected.update(view, false, false), before, "Each handle supports reversing its depth adjustment");
            selected.scrollDepth(Double.NaN);
            same(selected.update(view, false, false), before, "Invalid wheel values do not change the selected geometry");
        }
        var rolling = new HologramPlaneDrag(plane, HologramPlane.Handle.MOVE, camera);
        rolling.update(camera, false, false);
        rolling.scroll(1, true);
        var firstRoll = rolling.update(camera, false, true);
        near(firstRoll.right(), plane.roll(10).right(), "The first Shift-wheel notch is retained when the attitude modifier engages");
        same(rolling.update(camera, false, false), firstRoll, "Releasing Shift after rolling retains the new attitude");
        var snapped = drag.update(finalCamera, true, false);
        check(onGrid(snapped.corner(HologramPlane.Handle.TOP_LEFT)), "Fixed-attitude carrying returns the canvas origin to the default grid");
    }
    private static void edgeAndGridChecks(){
        var original = HologramPlane.above(Direction.NORTH);
        var rotated = original.rotate(new Quaterniond().rotationYXZ(.8, -.4, .3), new Vec3(3, 5, -2));
        for(var plane : List.of(original, rotated)) for(var handle : HologramPlane.Handle.values()){
            if(!handle.isEdge()) continue;
            boolean horizontal = handle == HologramPlane.Handle.LEFT_EDGE || handle == HologramPlane.Handle.RIGHT_EDGE;
            var opposite = switch(handle){
                case LEFT_EDGE -> HologramPlane.Handle.RIGHT_EDGE;
                case RIGHT_EDGE -> HologramPlane.Handle.LEFT_EDGE;
                case TOP_EDGE -> HologramPlane.Handle.BOTTOM_EDGE;
                case BOTTOM_EDGE -> HologramPlane.Handle.TOP_EDGE;
                default -> throw new AssertionError();
            };
            Vec3 anchorPoint = plane.corner(opposite), tangent = horizontal ? plane.up() : plane.right();
            Vec3 span = plane.corner(handle).subtract(anchorPoint);
            var resized = plane.resize(handle, anchorPoint.add(span.scale(2)).add(tangent.scale(.7)));
            near(resized.corner(opposite), anchorPoint, "Edge drag anchors the opposite edge midpoint");
            near(resized.corner(opposite).add(tangent.scale(.5)), anchorPoint.add(tangent.scale(.5)), "Both opposite edge ends stay fixed");
            near(resized.corner(handle), anchorPoint.add(span.scale(2)), "Dragging along an edge never slides its endpoints");
            check(Math.abs((horizontal ? resized.width() : resized.height()) - 2) < 1E-8
                    && Math.abs((horizontal ? resized.height() : resized.width()) - 1) < 1E-8, "An edge changes only its own canvas dimension");
            var tilted = plane.resize(handle, anchorPoint.add(span.scale(1.5)).add(plane.normal().scale(.4)));
            near(tilted.corner(opposite), anchorPoint, "Edge tilt hinges about the opposite edge");
            near(horizontal ? tilted.up() : tilted.right(), tangent, "Edge tilt leaves the hinge direction unchanged");
            check(tilted.normal().distanceTo(plane.normal()) > .1, "Edge drag supports rotation through depth");
            var target = anchorPoint.add(span.normalize().scale(Math.cos(Math.toRadians(20)) * 1.3))
                    .add(plane.normal().scale(Math.sin(Math.toRadians(20)) * 1.3));
            var snapped = plane.resize(handle, target, true);
            check(absoluteAnglesOnGrid(snapped), "Edge tilt snaps to absolute angle steps after arbitrary rotation");
            check(onGrid(horizontal ? snapped.width() : snapped.height()), "Edge dimensions use quarter-block increments");
            near(snapped.corner(handle), HologramSnapGrid.snap(target), "The selected edge is exactly on the owner's lattice");
        }
        near(HologramSnapGrid.snap(new Vec3(.37, -.39, 1.12)), new Vec3(.25, -.5, 1), "Four lattice intervals fit each block on all three axes");
        var pose = original.rotate(new Quaterniond().rotationYXZ(Math.toRadians(23), Math.toRadians(14), Math.toRadians(-22)), new Vec3(.37, 1.41, -.39));
        var snapped = HologramSnapGrid.snapPose(pose);
        near(snapped.center(), new Vec3(.25, 1.5, -.5), "Whole-pane movement snaps its center to the owner grid");
        var rotation = new Quaterniond().rotationYXZ(Math.toRadians(30), Math.toRadians(15), Math.toRadians(-15));
        near(snapped.right(), HologramPlane.rotateVector(rotation, new Vec3(1, 0, 0)), "Whole-pane yaw, pitch and roll snap in 15 degree increments");
        var origin = new Vec3(.5, .5, .5);
        check(HologramPlane.MAX_OFFSET == 32, "The ACC center limit is 32 blocks");
        for(int x = -3; x <= 3; x++) for(int y = -3; y <= 3; y++) for(int z = -3; z <= 3; z++){
            if(x == 0 && y == 0 && z == 0) continue;
            var distant = original.at(origin.add(x * 40, y * 40, z * 40));
            var bounded = distant.clampCenter(origin, HologramPlane.MAX_OFFSET);
            check(Math.abs(bounded.center().distanceTo(origin) - 32) < 1E-7, "Every movement direction stops at the 32-block sphere");
            var gridBounded = HologramSnapGrid.constrain(distant, origin, 32, true);
            check(gridBounded.center().distanceTo(origin) <= 32 + 1E-7 && onGrid(gridBounded.center().x)
                    && onGrid(gridBounded.center().y) && onGrid(gridBounded.center().z), "Snapping at the placement boundary stays inside the sphere and on the lattice");
        }
        var saved = new CompoundTag(); saved.put("old-plane", original.at(new Vec3(120, 40, -80)).toTag());
        HologramPlane.clampSavedCenters(saved, origin, 32);
        var loaded = HologramPlane.read(saved.getCompound("old-plane"));
        check(loaded != null && loaded.center().distanceTo(origin) <= 32 + 1E-7 && loaded.width() == 1 && loaded.height() == 1,
                "Old out-of-range saves migrate without changing the canvas size");
        near(loaded.right(), original.right(), "Saved placement migration retains rotation");
        var camera = new ViewPose(new Vec3(.6, 1.6, 4), new Quaterniond().rotationYXZ(.13, .04, .12), 70);
        var drag = new HologramPlaneDrag(original, HologramPlane.Handle.MOVE, camera);
        var snappedMove = drag.update(camera, true);
        check(onGrid(snappedMove.center().x) && onGrid(snappedMove.center().y) && onGrid(snappedMove.center().z), "Snapping is used by the actual carry gesture");
        same(original, drag.update(camera, false), "Releasing Ctrl restores smooth unsnapped movement");
    }
    private static boolean onGrid(Vec3 point){ return onGrid(point.x) && onGrid(point.y) && onGrid(point.z); }
    private static boolean absoluteAnglesOnGrid(HologramPlane plane){
        var angles = plane.orientation().getEulerAnglesYXZ(new org.joml.Vector3d());
        return Math.abs(angles.x / HologramSnapGrid.ANGLE_STEP - Math.rint(angles.x / HologramSnapGrid.ANGLE_STEP)) < 1E-7
                && Math.abs(angles.y / HologramSnapGrid.ANGLE_STEP - Math.rint(angles.y / HologramSnapGrid.ANGLE_STEP)) < 1E-7
                && Math.abs(angles.z / HologramSnapGrid.ANGLE_STEP - Math.rint(angles.z / HologramSnapGrid.ANGLE_STEP)) < 1E-7;
    }
    private static void freeToGridRecoveryChecks(){
        var orientation = new Quaterniond().rotationYXZ(.413, -.217, .327);
        var plane = new HologramPlane(new Vec3(.371, 1.413, -.391),
                HologramPlane.rotateVector(orientation, new Vec3(1, 0, 0)), HologramPlane.rotateVector(orientation, new Vec3(0, 1, 0)), 1.137, .793);
        var camera = new ViewPose(new Vec3(.4, 1.4, 4), new Quaterniond(), 70);
        for(var handle : HologramPlane.Handle.values()){
            Vec3 point = plane.corner(handle);
            var view = new ViewPose(point.add(plane.normal().scale(3)), plane.orientation(), 70);
            var drag = new HologramPlaneDrag(plane, handle, view, point);
            var freelyMoved = drag.update(view, false, false);
            same(freelyMoved, plane, "Free manipulation preserves its chosen position, angle and dimensions");
            var recovered = drag.update(view, true, false);
            if(handle == HologramPlane.Handle.MOVE){
                check(onGrid(recovered.corner(HologramPlane.Handle.TOP_LEFT)), "Returning to default mode snaps the canvas origin exactly");
            }else{
                near(recovered.corner(handle), HologramSnapGrid.snap(drag.target(view)), "Every corner and edge recovers exactly onto its target lattice point");
            }
            check(onGrid(recovered.width()) && onGrid(recovered.height()), "Free-edited dimensions recover to whole grid cells");
            check(absoluteAnglesOnGrid(recovered), "Free-edited attitudes recover to absolute 15 degree angles");
            same(drag.update(view, true, false), recovered, "Repeated snapped updates never drift from the recovered pose");
            same(drag.update(view, false, false), freelyMoved, "Holding free mode again restores continuous manipulation");
        }
        for(double pitch : new double[]{-1.57079632679, -1.2, -.04, .9, 1.57079632679}){
            for(double yaw : new double[]{-2.9, -.7, 0, 1.3, 2.9}) for(double roll : new double[]{-.8, .05, 1.7}){
                var rotation = new Quaterniond().rotationYXZ(yaw, pitch, roll);
                var free = plane.rotate(rotation, plane.center());
                var recovered = HologramSnapGrid.snapCanvas(free);
                check(onGrid(recovered.corner(HologramPlane.Handle.TOP_LEFT)) && onGrid(recovered.width()) && onGrid(recovered.height()),
                        "Grid recovery aligns arbitrary free yaw, pitch, roll and size");
                check(absoluteAnglesOnGrid(recovered), "Absolute angle steps remain valid at near-vertical orientations");
                same(HologramSnapGrid.snapCanvas(recovered), recovered, "Repeated recovery stays stable at near-vertical orientations");
            }
        }
        var aligned = HologramPlane.above(Direction.NORTH);
        for(var handle : HologramPlane.Handle.values()){
            if(handle == HologramPlane.Handle.MOVE) continue;
            var target = aligned.corner(handle);
            var updated = aligned.resize(handle, target, true);
            same(updated, aligned, "Already aligned corners and edge bars remain stationary when snapped");
        }
        var oddSize = new HologramPlane(new Vec3(.43, .57, .63), new Vec3(1, 0, 0), new Vec3(0, 1, 0), 1.13, .79);
        var canvas = HologramSnapGrid.snapCanvas(oddSize);
        for(var handle : HologramPlane.Handle.values()) if(handle.isCorner()) check(onGrid(canvas.corner(handle)),
                "Every corner of an axis-aligned canvas lands on the lattice, including odd cell dimensions");
        same(HologramSnapGrid.snapCanvas(canvas), canvas, "Canvas recovery is idempotent");
        var origin = new Vec3(.5, .5, .5);
        for(int x = -2; x <= 2; x++) for(int y = -2; y <= 2; y++) for(int z = -2; z <= 2; z++){
            if(x == 0 && y == 0 && z == 0) continue;
            var distant = canvas.at(origin.add(x * 40, y * 40, z * 40));
            var limited = HologramSnapGrid.constrain(distant, origin, 32, true, HologramPlane.Handle.TOP_LEFT);
            check(limited.center().distanceTo(origin) <= 32 + 1E-7 && onGrid(limited.corner(HologramPlane.Handle.TOP_LEFT)),
                    "The 32-block boundary preserves exact canvas alignment instead of re-snapping its center");
        }
        var drag = new HologramPlaneDrag(aligned, HologramPlane.Handle.MOVE, camera);
        drag.update(camera, true, false);
        drag.update(camera, true, true);
        var turnedCamera = new ViewPose(camera.position(), new Quaterniond().rotationYXZ(.57, -.28, .31), 70);
        var rotated = drag.update(turnedCamera, true, true);
        check(rotated.right().distanceTo(aligned.right()) > .2 && absoluteAnglesOnGrid(rotated), "Holding attitude unlock works while default snapping is active");
        var locked = drag.update(turnedCamera, true, false);
        var newCamera = new ViewPose(camera.position().add(.3, .1, 0), new Quaterniond().rotationYXZ(-.4, .2, .1), 70);
        var translated = drag.update(newCamera, true, false);
        near(translated.right(), locked.right(), "Releasing attitude unlock retains the snapped angle while moving");
        near(translated.up(), locked.up(), "Releasing attitude unlock retains the snapped tilt while moving");
    }
    private static boolean onGrid(double value){ return Math.abs(value / HologramSnapGrid.STEP - Math.rint(value / HologramSnapGrid.STEP)) < 1E-7; }
    private static void largePlaneCarryChecks(){
        var plane = new HologramPlane(Vec3.ZERO, new Vec3(1, 0, 0), new Vec3(0, 1, 0), 64, 64);
        Vec3 point = plane.point(.05, .05);
        var camera = new ViewPose(point.add(plane.normal().scale(3)), plane.orientation(), 70);
        var drag = new HologramPlaneDrag(plane, HologramPlane.Handle.MOVE, camera, point);
        check(plane.center().distanceTo(camera.position()) > 32, "Fixture reaches beyond the old center carry distance limit");
        same(plane, drag.update(camera), "Grabbing a large pane near its edge never jumps toward the camera");
        drag.scroll(4, false);
        var moved = drag.update(camera);
        near(moved.point(.05, .05), camera.position().add(camera.forward().scale(4)), "Depth scroll follows the picked point rather than the distant center");
        check(moved.width() == plane.width() && moved.height() == plane.height(), "Whole-pane carrying keeps the canvas dimensions");
    }
    private static void canvasChecks(){
        var original = HologramPlane.above(Direction.NORTH);
        Vec3 topLeft = original.corner(HologramPlane.Handle.TOP_LEFT);
        var expanded = original.resize(HologramPlane.Handle.BOTTOM_RIGHT,
                topLeft.add(original.right().scale(3)).subtract(original.up().scale(2)));
        check(expanded.canvasWidth() == 288 && expanded.canvasHeight() == 192, "Three by two blocks gives the editor 288 by 192 pixels");
        var artwork = new CompoundTag();
        artwork.putInt("WidgetWidth", 96); artwork.putInt("WidgetHeight", 96);
        var elements = new net.minecraft.nbt.ListTag();
        var button = new CompoundTag(); button.putString("Type", "button"); button.putString("InteractionId", "unchanged-control");
        button.putInt("X", 12); button.putInt("Y", 24); button.putInt("W", 48); button.putInt("H", 24);
        button.putDouble("Rotation", 23); button.putDouble("Scale", 1.2); button.putInt("FontSize", 9);
        var bindings = new CompoundTag(); bindings.putString("Text", "my-label"); button.put("Bindings", bindings);
        elements.add(button); artwork.put("WidgetElements", elements);
        var before = artwork.copy();
        check(expanded.updateCanvas(artwork) && artwork.getInt("WidgetWidth") == 288 && artwork.getInt("WidgetHeight") == 192,
                "Saved plane dimensions expand the editor canvas");
        check(artwork.getList("WidgetElements", 10).equals(before.getList("WidgetElements", 10)),
                "Plane resizing preserves every element position, dimension, font, rotation, scale, binding and control identity");
        check(!expanded.updateCanvas(artwork), "Refreshing the same editor bounds changes nothing");
        var rotation = new Quaterniond().rotationYXZ(.8, -.3, .4);
        var tilted = expanded.rotate(rotation, new Vec3(3, -2, 6));
        var fractional = new HologramPlane(original.center(), original.right(), original.up(), 2.137, .791);
        for(var plane : List.of(original, expanded, tilted, fractional)){
            var layout = plane.canvasLayout();
            check(layout.scaleX() == 1 && layout.scaleY() == 1, "Canvas never stretches authored coordinates, including fractional widths");
            Vec3 start = canvasWorld(plane, 12, 24);
            near(canvasWorld(plane, 60, 24).subtract(start), plane.right().scale(.5), "48 pixel widgets stay half a block wide after plane resize or rotation");
            near(canvasWorld(plane, 12, 48).subtract(start), plane.up().scale(-.25), "24 pixel widgets stay a quarter block high after plane resize or rotation");
            var hit = plane.intersect(start.add(plane.normal().scale(3)), plane.normal().scale(-1), 4);
            var point = plane.canvasPoint(hit);
            check(Math.abs(point.x() - 12) < 1E-7 && Math.abs(point.y() - 24) < 1E-7, "Rendering and ray targeting use the same fixed pixel density");
        }
        var flat = button.copy(); flat.putDouble("Rotation", 0); flat.putDouble("Scale", 1);
        var flatElements = new net.minecraft.nbt.ListTag(); flatElements.add(flat);
        for(var plane : List.of(original, expanded, tilted, fractional)){
            var poses = new com.mojang.blaze3d.vertex.PoseStack();
            com.rieno.gadgetsandgizmos.lib.client.ui.HologramPlaneCanvasRenderer.render(poses, plane, flatElements, tag -> tag, (element, w, h) -> {
                var matrix = poses.last().pose();
                check(renderPoint(matrix, 0, 0, 0).distanceTo(canvasWorld(plane, 12, 24)) < 1E-5, "Real renderer uses the same canvas origin as ray targeting");
                check(renderPoint(matrix, w, 0, 0).subtract(renderPoint(matrix, 0, 0, 0)).distanceTo(plane.right().scale(.5)) < 1E-5,
                        "Real renderer preserves the control's world width");
                var text = renderPoint(matrix, 0, 0, com.rieno.gadgetsandgizmos.lib.client.ui.HologramPlaneCanvasRenderer.TEXT_DEPTH);
                var background = renderPoint(matrix, 0, 0, -.01F);
                check(text.subtract(background).dot(plane.normal()) > 0, "Control text is in front of its background");
            });
            check(poses.last().pose().equals(new org.joml.Matrix4f()), "Plane renderer restores its caller's pose");
        }
        for(var style : HudStyleCatalog.ControlStyle.values()){
            int[] layer = {0};
            com.rieno.gadgetsandgizmos.lib.client.ui.HudControlRenderer.button((x1, y1, x2, y2, x3, y3, x4, y4, color, depth) -> layer[0] = Math.max(layer[0], depth),
                    new com.rieno.gadgetsandgizmos.lib.client.ui.HudControlRenderer.Rect(0, 0, 48, 24),
                    com.rieno.gadgetsandgizmos.lib.client.ui.HudControlRenderer.Palette.DEFAULT, style, false, true);
            check(com.rieno.gadgetsandgizmos.lib.client.ui.HologramPlaneCanvasRenderer.TEXT_DEPTH
                    < com.rieno.gadgetsandgizmos.lib.client.ui.HologramPlaneCanvasRenderer.CONTENT_DEPTH
                    + layer[0] * com.rieno.gadgetsandgizmos.lib.client.ui.HologramPlaneCanvasRenderer.LAYER_STEP,
                    "Every button style keeps its text in front of all background layers");
        }
        var newControl = button.copy(); newControl.putInt("X", 200); newControl.putInt("Y", 160);
        newControl.putDouble("Rotation", 0); newControl.putDouble("Scale", 1);
        elements.add(newControl);
        Vec3 position = canvasWorld(expanded, 224, 172);
        var planeHit = expanded.intersect(position.add(expanded.normal().scale(3)), expanded.normal().scale(-1), 4);
        var point = expanded.canvasPoint(planeHit);
        var picked = WidgetCanvasPicking.pick(elements, expanded.canvasWidth(), expanded.canvasHeight(), point.x(), point.y(), false,
                tag -> tag, tag -> true);
        check(planeHit.inside() && picked != null && picked.element().getInt("X") == 200 && Math.abs(picked.x() - .5) < 1E-7,
                "New controls in the additional editor space render and remain targetable");
        check(original.updateCanvas(artwork) && artwork.getInt("WidgetWidth") == 96 && artwork.getList("WidgetElements", 10).size() == 2,
                "Shrinking the plane retains artwork outside the reduced canvas");
        var largest = new HologramPlane(original.center(), original.right(), original.up(), HologramPlane.MAX_SIZE, HologramPlane.MAX_SIZE);
        check(largest.canvasWidth() == HologramPlane.MAX_PIXELS && largest.canvasHeight() == 6144, "Editor capacity covers the largest allowed plane");
    }
    private static Vec3 renderPoint(org.joml.Matrix4f matrix, float x, float y, float z){
        var point = matrix.transformPosition(x, y, z, new org.joml.Vector3f());
        return new Vec3(point.x, point.y, point.z);
    }
    private static Vec3 canvasWorld(HologramPlane plane, double x, double y){
        var point = plane.canvasLayout().project(x, y);
        return plane.center().add(plane.right().scale(point.x() / HologramPlane.PIXELS_PER_BLOCK))
                .subtract(plane.up().scale(point.y() / HologramPlane.PIXELS_PER_BLOCK));
    }
    private static void resize(HologramPlane plane){
        for(var handle : HologramPlane.Handle.values()){
            if(!handle.isCorner()) continue;
            var opposite = opposite(handle);
            Vec3 anchor = plane.corner(opposite), corner = plane.corner(handle);
            Vec3 diagonal = corner.subtract(anchor);
            Vec3 target = anchor.add(plane.right().scale(diagonal.dot(plane.right()) * 2)).add(plane.up().scale(diagonal.dot(plane.up()) * 3));
            var resized = plane.resize(handle, target);
            near(resized.corner(opposite), anchor, "Resize keeps opposite edges anchored");
            near(resized.corner(handle), target, "Resize moves both selected corner edges");
            check(Math.abs(resized.width() - 2) < 1E-8 && Math.abs(resized.height() - 3) < 1E-8, "Corner edges resize independently");
            target = target.add(plane.normal().scale(1.5));
            var tilted = plane.resize(handle, target);
            near(tilted.corner(opposite), anchor, "Tilting retains the fixed opposite corner");
            near(tilted.corner(handle), target, "A corner can move in three dimensions");
            check(Math.abs(tilted.right().dot(tilted.up())) < 1E-8, "Tilted canvas remains rectangular");
            check(tilted.normal().distanceTo(plane.normal()) > .1, "Depth dragging changes plane angle");
        }
    }
    private static HologramPlane.Handle opposite(HologramPlane.Handle handle){return switch(handle){
        case BOTTOM_LEFT -> HologramPlane.Handle.TOP_RIGHT; case BOTTOM_RIGHT -> HologramPlane.Handle.TOP_LEFT;
        case TOP_LEFT -> HologramPlane.Handle.BOTTOM_RIGHT; case TOP_RIGHT -> HologramPlane.Handle.BOTTOM_LEFT;
        default -> throw new IllegalArgumentException();};}
    private static void same(HologramPlane a, HologramPlane b, String message){
        check(b != null, message);near(a.center(), b.center(), message);near(a.right(), b.right(), message);near(a.up(), b.up(), message);
        check(Math.abs(a.width() - b.width()) < 1E-8 && Math.abs(a.height() - b.height()) < 1E-8, message);
    }
    private static void near(Vec3 a, Vec3 b, String message){check(a.distanceTo(b) < 1E-8, message);}
    private static void check(boolean value, String message){checks++;if(!value)throw new AssertionError(message);}
}
