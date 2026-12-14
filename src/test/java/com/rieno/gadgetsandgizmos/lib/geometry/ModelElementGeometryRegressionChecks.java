package com.rieno.gadgetsandgizmos.lib.geometry;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

// Check display geometry and pointer coordinates without a client or OpenGL context.
public final class ModelElementGeometryRegressionChecks{
    private ModelElementGeometryRegressionChecks(){}

    public static void main(String[] args) throws Exception{
        faceWinding();
        textureRotation();
        authoredPivot();
        pointerProjection();
        rescaledBounds();
        angledSelectionBounds();
        unavailableElements();
        centeredFrame();
        insertionDepth();
        exportedAngles();
        mountedCoordinates();
        exposedInsertionHits();
        System.out.println("All twelve model geometry regression checks passed.");
        for(String path : args) resourceModel(Path.of(path));
    }

    private static JsonObject model(){
        return JsonParser.parseString("""
                {"elements":[{"name":"display","from":[1,2,3],"to":[15,10,13],
                  "faces":{"up":{},"down":{},"north":{},"south":{},"west":{},"east":{}}}]}
                """).getAsJsonObject();
    }

    private static JsonObject element(JsonObject model){ return model.getAsJsonArray("elements").get(0).getAsJsonObject(); }

    private static void faceWinding(){
        for(Direction face : Direction.values()){
            PlanarSurface surface = ModelElementGeometry.surface(model(), "display", face, .001D);
            near(surface.normal(), Vec3.atLowerCornerOf(face.getNormal()));
            var built = PlanarSurface.face(new net.minecraft.world.phys.AABB(1D / 16, 2D / 16, 3D / 16, 15D / 16, 10D / 16, 13D / 16), face);
            near(built.normal(), surface.normal());
            near(built.topLeft().add(built.normal().scale(.001D)), surface.topLeft());
            double plane = switch(face){
                case UP -> 10D / 16 + .001D;
                case DOWN -> 2D / 16 - .001D;
                case NORTH -> 3D / 16 - .001D;
                case SOUTH -> 13D / 16 + .001D;
                case WEST -> 1D / 16 - .001D;
                case EAST -> 15D / 16 + .001D;
            };
            double actual = switch(face.getAxis()){
                case X -> surface.topLeft().x;
                case Y -> surface.topLeft().y;
                case Z -> surface.topLeft().z;
            };
            require(Math.abs(actual - plane) < 1E-9D, "Face offset points inside the model");
        }
    }

    private static void textureRotation(){
        JsonObject model = model();
        PlanarSurface original = ModelElementGeometry.surface(model, "display", Direction.UP, 0);
        Vec3[] topLeft = {original.topLeft(), original.topRight(), original.bottomRight(), original.bottomLeft()};
        for(int turn = 0; turn < 4; turn++){
            element(model).getAsJsonObject("faces").getAsJsonObject("up").addProperty("rotation", turn * 90);
            PlanarSurface surface = ModelElementGeometry.surface(model, "display", Direction.UP, 0);
            near(surface.topLeft(), topLeft[turn]);
            near(surface.normal(), original.normal());
        }
    }

    private static void authoredPivot(){
        JsonObject model = model();
        PlanarSurface original = ModelElementGeometry.surface(model, "display", Direction.NORTH, 0);
        element(model).add("rotation", JsonParser.parseString("""
                {"angle":22.5,"axis":"x","origin":[0,3.9,5.5]}
                """));
        PlanarSurface expected = original.rotate(new Quaterniond().rotateX(Math.toRadians(22.5)), new Vec3(0, 3.9D / 16, 5.5D / 16));
        PlanarSurface actual = ModelElementGeometry.surface(model, "display", Direction.NORTH, 0);
        near(actual.topLeft(), expected.topLeft());
        near(actual.bottomRight(), expected.bottomRight());
        require(actual.bounds(.001).contains(actual.topLeft()), "Outline excludes a display corner");
    }

    private static void pointerProjection(){
        PlanarSurface base = ModelElementGeometry.surface(model(), "display", Direction.UP, .001D);
        for(int idx = 0; idx < 24; idx++){
            PlanarSurface surface = base.rotate(new Quaterniond().rotateY(idx * Math.PI / 12).rotateX(idx * Math.PI / 16), new Vec3(.5, .5, .5));
            Vec3 point = surface.topLeft().lerp(surface.topRight(), .2D).lerp(surface.bottomLeft().lerp(surface.bottomRight(), .2D), .7D);
            Vec3 normal = surface.normal();
            PlanarSurface.Point projected = surface.intersect(point.add(normal), point.subtract(normal));
            require(projected != null && Math.abs(projected.x() - .2D) < 1E-9D && Math.abs(projected.y() - .7D) < 1E-9D,
                    "Mounted display pointer coordinates differ from its texture coordinates");
            require(surface.intersect(point.subtract(normal), point.add(normal)) == null, "Back-face input was accepted");
        }
    }

    private static void rescaledBounds(){
        JsonObject model = model();
        element(model).add("rotation", JsonParser.parseString("""
                {"angle":45,"axis":"z","origin":[8,6,8],"rescale":true}
                """));
        var bounds = ModelElementGeometry.shape(model).bounds();
        for(Direction face : Direction.values()){
            var surface = ModelElementGeometry.surface(model, "display", face, 0);
            for(Vec3 corner : new Vec3[]{surface.topLeft(), surface.topRight(), surface.bottomLeft(), surface.bottomRight()}){
                require(bounds.inflate(1E-8D).contains(corner), "Selection bounds miss a transformed model corner");
            }
        }
    }

    private static void unavailableElements(){
        JsonObject model = model();
        require(ModelElementGeometry.surface(model, "missing", Direction.UP, 0) == null, "Missing screen did not return null");
        element(model).getAsJsonObject("faces").remove("up");
        require(ModelElementGeometry.surface(model, "display", Direction.UP, 0) == null, "Missing face did not return null");
        element(model).add("to", JsonParser.parseString("[15,2,13]"));
        require(ModelElementGeometry.shape(model).isEmpty(), "Zero-thickness screen changed solid selection bounds");
        require(ModelElementGeometry.surface(model, "display", Direction.EAST, 0) == null, "Degenerate face was accepted");
    }

    private static void angledSelectionBounds(){
        JsonObject model = JsonParser.parseString("""
                {"elements":[{"from":[4,4,4],"to":[12,12,12],
                  "rotation":{"angle":45,"axis":"x","origin":[8,8,8],"rescale":true}}]}
                """).getAsJsonObject();
        var rotation = element(model).getAsJsonObject("rotation");
        for(String axis : List.of("x", "y", "z")){
            rotation.addProperty("axis", axis);
            var box = ModelElementGeometry.shape(model).bounds();
            var shape = ModelElementGeometry.shape(model, 16);
            var bounds = shape.bounds();
            near(new Vec3(bounds.minX, bounds.minY, bounds.minZ), new Vec3(box.minX, box.minY, box.minZ));
            near(new Vec3(bounds.maxX, bounds.maxY, bounds.maxZ), new Vec3(box.maxX, box.maxY, box.maxZ));
            var corner = new Vec3(box.minX + .02D, box.minY + .02D, box.minZ + .02D);
            require(shape.toAabbs().stream().noneMatch(part -> part.contains(corner)), "Hitbox includes an empty model corner");
            require(shape.toAabbs().stream().anyMatch(part -> part.contains(.501D, .501D, .501D)), "Hitbox misses the model center");
        }
    }

    private static void centeredFrame(){
        PlanarSurface surface = ModelElementGeometry.surface(model(), "display", Direction.UP, 0)
                .rotate(new Quaterniond().rotateX(Math.toRadians(32.5)), new Vec3(.2, .3, .4));
        var matrix = surface.centeredPose();
        var center = matrix.transformPosition(new org.joml.Vector3f());
        Vec3 expected = surface.topLeft().add(surface.bottomRight()).scale(.5D);
        require(expected.distanceTo(new Vec3(center.x, center.y, center.z)) < 1E-7D, "GUI frame missed the screen center");
        var right = matrix.transformDirection(new org.joml.Vector3f(1, 0, 0));
        var down = matrix.transformDirection(new org.joml.Vector3f(0, 1, 0));
        require(new Vec3(right.x, right.y, right.z).dot(surface.topRight().subtract(surface.topLeft()).normalize()) > .999999D,
                "GUI frame reversed horizontal text");
        require(new Vec3(down.x, down.y, down.z).dot(surface.bottomLeft().subtract(surface.topLeft()).normalize()) > .999999D,
                "GUI frame reversed vertical text");
    }

    private static void insertionDepth(){
        var bounds = new net.minecraft.world.phys.AABB(.25, 0, .3125, .8125, .125, .65625);
        for(Direction face : Direction.values()){
            PlanarSurface slot = ModelElementGeometry.surface(model(), "display", face, 0);
            for(Direction leading : Direction.Plane.HORIZONTAL){
                var pose = ModelInsertionPose.fit(slot, bounds, .75D, leading);
                Vec3 center = bounds.getCenter();
                var first = new org.joml.Vector3f((float)center.x, (float)center.y, (float)center.z);
                var last = new org.joml.Vector3f(first);
                boolean positive = leading.getAxisDirection() == Direction.AxisDirection.POSITIVE;
                if(leading.getAxis() == Direction.Axis.X){ first.x = (float)(positive ? bounds.maxX : bounds.minX); last.x = (float)(positive ? bounds.minX : bounds.maxX); }
                else{ first.z = (float)(positive ? bounds.maxZ : bounds.minZ); last.z = (float)(positive ? bounds.minZ : bounds.maxZ); }
                var front = pose.transformPosition(first);
                var back = pose.transformPosition(last);
                double inside = -new Vec3(front.x, front.y, front.z).subtract(slot.topLeft()).dot(slot.normal());
                double outside = new Vec3(back.x, back.y, back.z).subtract(slot.topLeft()).dot(slot.normal());
                require(inside > 0 && outside > 0 && Math.abs(inside / (inside + outside) - .75D) < 1E-6D,
                        "Inserted model does not sit 75% inside the slot");
            }
        }
    }

    private static void exportedAngles(){
        JsonObject geometry = model();
        element(geometry).add("rotation", JsonParser.parseString("""
                {"angle":32.5,"axis":"x","origin":[5,3.8,3]}
                """));
        for(var value : element(geometry).getAsJsonObject("faces").entrySet()) value.getValue().getAsJsonObject().addProperty("texture", "#0");
        JsonObject textures = new JsonObject(); textures.addProperty("0", "minecraft:block/stone"); geometry.add("textures", textures);
        JsonObject request = new JsonObject(); request.add("geometry", geometry);
        var captured = new net.minecraft.client.renderer.block.model.BlockModel[1];
        com.google.gson.JsonDeserializationContext context = new com.google.gson.JsonDeserializationContext(){
            @Override public <T> T deserialize(com.google.gson.JsonElement value, java.lang.reflect.Type type){
                T result = net.neoforged.neoforge.client.model.ExtendedBlockModelDeserializer.INSTANCE.fromJson(value, type);
                if(type == net.minecraft.client.renderer.block.model.BlockModel.class) captured[0] = (net.minecraft.client.renderer.block.model.BlockModel)result;
                return result;
            }
        };
        com.rieno.gadgetsandgizmos.lib.client.model.ExtendedElementsModel.Loader.INSTANCE.read(request, context);
        require(captured[0].getElements().get(0).rotation.angle() == 32.5F, "Exported nonstandard angle was rejected or flattened");
        require(element(geometry).getAsJsonObject("rotation").get("angle").getAsFloat() == 32.5F, "Loading modified the authored source");
    }

    private static void mountedCoordinates(){
        var bounds = new net.minecraft.world.phys.AABB(.125, .25, .375, .5, .625, .875);
        var shape = net.minecraft.world.phys.shapes.Shapes.create(bounds);
        for(Direction normal : Direction.values()){
            for(Direction forward : Direction.values()){
                if(normal.getAxis() == forward.getAxis()) continue;
                for(double offset : new double[]{0, .25, .46875}){
                    var pose = new ModelMountPose(normal, forward, offset);
                    for(Vec3 point : new Vec3[]{bounds.getCenter(), new Vec3(bounds.minX, bounds.maxY, bounds.minZ), new Vec3(-1, 2, 3)})
                        near(pose.toModel(pose.toBlock(point)), point);
                    if(!normal.getAxis().isVertical() && forward != Direction.UP) continue;
                    var mounted = VoxelShapeTransforms.orient(shape, normal, forward, offset).bounds();
                    near(pose.toBlock(bounds.getCenter()), mounted.getCenter());
                    Vec3 corner = pose.toBlock(new Vec3(bounds.minX, bounds.maxY, bounds.minZ));
                    require(mounted.inflate(1E-9).contains(corner), "Interaction mount differs from rendered block orientation");
                }
            }
        }
        near(new ModelMountPose(Direction.UP, Direction.SOUTH, 0).toBlock(new Vec3(.1, .2, .3)), new Vec3(.1, .2, .3));
        near(new ModelMountPose(Direction.DOWN, Direction.NORTH, .25).toBlock(new Vec3(.1, .2, .3)), new Vec3(.1, .55, .7));
    }

    private static void exposedInsertionHits(){
        var bounds = new net.minecraft.world.phys.AABB(.25, 0, .3125, .8125, .125, .658);
        for(Direction face : Direction.values()){
            PlanarSurface slot = ModelElementGeometry.surface(model(), "display", face, 0);
            Vec3 center = slot.topLeft().add(slot.bottomRight()).scale(.5D);
            Vec3 normal = slot.normal();
            Vec3 start = center.add(normal.scale(2));
            Vec3 end = center;
            for(Direction leading : Direction.Plane.HORIZONTAL){
                require(ModelInsertionPose.hitsExposed(slot, bounds, .75, leading, start, end), "Visible end of inserted item could not be selected");
                require(!ModelInsertionPose.hitsExposed(slot, bounds, .75, leading, end.subtract(normal), start), "Back of slot removed an inserted item");
                require(!ModelInsertionPose.hitsExposed(slot, bounds, .75, leading, start, center.add(normal)), "Hit test exceeded the actual ray endpoint");
                Vec3 shift = slot.topRight().subtract(slot.topLeft()).scale(2);
                require(!ModelInsertionPose.hitsExposed(slot, bounds, .75, leading, start.add(shift), end.add(shift)), "Click outside the cassette removed it");
                require(!ModelInsertionPose.hitsExposed(slot, bounds, .75, leading, center.subtract(normal), center.subtract(normal.scale(2))), "Hidden inserted section was selectable");
                require(!ModelInsertionPose.hitsExposed(slot, bounds, 1, leading, start, end), "Fully inserted item has a selectable exposed end");
                for(Direction mountNormal : Direction.values()){
                    for(Direction forward : Direction.values()){
                        if(mountNormal.getAxis() == forward.getAxis()) continue;
                        var mount = new ModelMountPose(mountNormal, forward, .375);
                        require(ModelInsertionPose.hitsExposed(slot, bounds, .75, leading,
                                mount.toModel(mount.toBlock(start)), mount.toModel(mount.toBlock(end))), "Mounted cassette hit missed its render pose");
                    }
                }
            }
        }
    }

    // Optional resource files check the same projection invariants against real exported screen elements.
    private static void resourceModel(Path path) throws Exception{
        JsonObject model = JsonParser.parseString(Files.readString(path)).getAsJsonObject();
        if(model.has("geometry")) model = model.getAsJsonObject("geometry");
        JsonObject screen = null;
        for(var value : model.getAsJsonArray("elements")){
            JsonObject candidate = value.getAsJsonObject();
            if(candidate.has("name") && candidate.get("name").getAsString().equalsIgnoreCase("screen")) screen = candidate;
        }
        require(screen != null, "Resource has no named screen: " + path);
        Direction face = screen.getAsJsonArray("from").get(1).equals(screen.getAsJsonArray("to").get(1)) ? Direction.UP : Direction.NORTH;
        PlanarSurface surface = ModelElementGeometry.surface(model, screen.get("name").getAsString(), face, .001D);
        require(surface != null && surface.topLeft().distanceTo(surface.topRight()) > 0, "Resource has no usable screen");
        for(int yaw = 0; yaw < 4; yaw++){
            for(int tilt = 0; tilt < 4; tilt++){
                PlanarSurface mounted = surface.rotate(new Quaterniond().rotateY(yaw * Math.PI / 2).rotateX(tilt * Math.PI / 2), new Vec3(.5, .5, .5));
                for(double u : new double[]{.001, .5, .999}){
                    for(double v : new double[]{.001, .5, .999}){
                        Vec3 point = mounted.topLeft().lerp(mounted.topRight(), u).lerp(mounted.bottomLeft().lerp(mounted.bottomRight(), u), v);
                        var hit = mounted.intersect(point.add(mounted.normal()), point.subtract(mounted.normal()));
                        require(hit != null && Math.abs(hit.x() - u) < 1E-8D && Math.abs(hit.y() - v) < 1E-8D,
                                "Resource pointer/texture mismatch: " + path);
                    }
                }
            }
        }
        System.out.println("PASS: Resource screen corners, center and input agree for all cardinal mounts: " + path.getFileName());
    }

    private static void near(Vec3 actual, Vec3 expected){ require(actual.distanceToSqr(expected) < 1E-16D, "Unexpected geometry: " + actual + " != " + expected); }
    private static void require(boolean condition, String message){ if(!condition) throw new AssertionError(message); }
}
