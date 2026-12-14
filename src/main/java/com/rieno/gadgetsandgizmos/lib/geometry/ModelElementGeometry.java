package com.rieno.gadgetsandgizmos.lib.geometry;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

// Read named display faces and selection bounds from authored model elements.
public final class ModelElementGeometry{
    private ModelElementGeometry(){}

    // Preserve the face's texture rotation, element pivot and optional rescaling.
    public static @Nullable PlanarSurface surface(JsonObject model, String name, Direction face, double offset){
        if(!model.has("elements")) return null;
        for(var value : model.getAsJsonArray("elements")){
            JsonObject element = value.getAsJsonObject();
            if(!element.has("name") || !name.equals(element.get("name").getAsString())) continue;
            JsonObject faces = element.getAsJsonObject("faces");
            if(faces == null || !faces.has(face.getName())) return null;
            Vec3 from = vector(element.getAsJsonArray("from"));
            Vec3 to = vector(element.getAsJsonArray("to"));
            PlanarSurface surface = switch(face){
                case UP -> new PlanarSurface(new Vec3(from.x, to.y, from.z), new Vec3(from.x, to.y, to.z),
                        new Vec3(to.x, to.y, to.z), new Vec3(to.x, to.y, from.z));
                case DOWN -> new PlanarSurface(new Vec3(from.x, from.y, to.z), new Vec3(from.x, from.y, from.z),
                        new Vec3(to.x, from.y, from.z), new Vec3(to.x, from.y, to.z));
                case NORTH -> new PlanarSurface(new Vec3(to.x, to.y, from.z), new Vec3(to.x, from.y, from.z),
                        new Vec3(from.x, from.y, from.z), new Vec3(from.x, to.y, from.z));
                case SOUTH -> new PlanarSurface(new Vec3(from.x, to.y, to.z), new Vec3(from.x, from.y, to.z),
                        new Vec3(to.x, from.y, to.z), new Vec3(to.x, to.y, to.z));
                case WEST -> new PlanarSurface(new Vec3(from.x, to.y, from.z), new Vec3(from.x, from.y, from.z),
                        new Vec3(from.x, from.y, to.z), new Vec3(from.x, to.y, to.z));
                case EAST -> new PlanarSurface(new Vec3(to.x, to.y, to.z), new Vec3(to.x, from.y, to.z),
                        new Vec3(to.x, from.y, from.z), new Vec3(to.x, to.y, from.z));
            };
            if(surface.normal().lengthSqr() < .5D) return null;
            JsonObject texture = faces.getAsJsonObject(face.getName());
            int turns = texture.has("rotation") ? Math.floorMod(texture.get("rotation").getAsInt() / 90, 4) : 0;
            for(int idx = 0; idx < turns; idx++){
                surface = new PlanarSurface(surface.topRight(), surface.topLeft(), surface.bottomLeft(), surface.bottomRight());
            }
            surface = surface.transform(point -> transform(element, point));
            Vec3 outward = surface.normal().scale(offset);
            return surface.transform(point -> point.add(outward));
        }
        return null;
    }

    // Enclose each transformed solid element, excluding zero-thickness display planes.
    public static VoxelShape shape(JsonObject model){
        return shape(model, 0);
    }

    // Read explicit elements from a mod's packaged model on either logical side.
    public static VoxelShape packagedShape(Class<?> owner, ResourceLocation model, int subdivisions) throws IOException{
        String path = "/assets/" + model.getNamespace() + "/models/" + model.getPath() + ".json";
        try(var stream = owner.getResourceAsStream(path)){
            if(stream == null) throw new FileNotFoundException(path);
            var json = JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
            return shape(json, subdivisions);
        }
    }

    // Bound angled elements with strips no wider than 1/subdivisions of a block. Zero uses enclosing boxes.
    public static VoxelShape shape(JsonObject model, int subdivisions){
        if(subdivisions < 0) throw new IllegalArgumentException("Subdivisions cannot be negative");
        VoxelShape shape = Shapes.empty();
        if(!model.has("elements")) return shape;
        for(var value : model.getAsJsonArray("elements")){
            JsonObject element = value.getAsJsonObject();
            Vec3 from = vector(element.getAsJsonArray("from"));
            Vec3 to = vector(element.getAsJsonArray("to"));
            if(to.x <= from.x || to.y <= from.y || to.z <= from.z) continue;
            JsonObject rotation = element.getAsJsonObject("rotation");
            if(subdivisions > 0 && rotation != null && rotation.get("angle").getAsDouble() != 0D){
                shape = Shapes.or(shape, slicedShape(element, from, to, subdivisions));
                continue;
            }
            double minX = Double.POSITIVE_INFINITY, minY = minX, minZ = minX;
            double maxX = Double.NEGATIVE_INFINITY, maxY = maxX, maxZ = maxX;
            for(int idx = 0; idx < 8; idx++){
                Vec3 corner = transform(element, new Vec3((idx & 1) == 0 ? from.x : to.x,
                        (idx & 2) == 0 ? from.y : to.y, (idx & 4) == 0 ? from.z : to.z));
                minX = Math.min(minX, corner.x); minY = Math.min(minY, corner.y); minZ = Math.min(minZ, corner.z);
                maxX = Math.max(maxX, corner.x); maxY = Math.max(maxY, corner.y); maxZ = Math.max(maxZ, corner.z);
            }
            shape = Shapes.or(shape, Shapes.box(minX, minY, minZ, maxX, maxY, maxZ));
        }
        return shape;
    }

    private static VoxelShape slicedShape(JsonObject element, Vec3 from, Vec3 to, int subdivisions){
        Direction.Axis fixed = Direction.Axis.byName(element.getAsJsonObject("rotation").get("axis").getAsString());
        if(fixed == null) throw new IllegalArgumentException("Unknown model rotation axis");
        Direction.Axis sweep = fixed == Direction.Axis.X ? Direction.Axis.Y : Direction.Axis.X;
        Direction.Axis depth = fixed == Direction.Axis.Z ? Direction.Axis.Y : Direction.Axis.Z;
        Vec3[] perimeter = {
                transform(element, from),
                transform(element, from.with(sweep, to.get(sweep))),
                transform(element, from.with(sweep, to.get(sweep)).with(depth, to.get(depth))),
                transform(element, from.with(depth, to.get(depth)))
        };
        double min = Double.POSITIVE_INFINITY, max = Double.NEGATIVE_INFINITY;
        for(Vec3 point : perimeter){
            min = Math.min(min, point.get(sweep));
            max = Math.max(max, point.get(sweep));
        }
        int slices = Math.max(1, (int)Math.ceil((max - min) * subdivisions));
        VoxelShape shape = Shapes.empty();
        for(int idx = 0; idx < slices; idx++){
            double start = min + (max - min) * idx / slices;
            double end = idx == slices - 1 ? max : min + (max - min) * (idx + 1) / slices;
            double low = Double.POSITIVE_INFINITY, high = Double.NEGATIVE_INFINITY;
            for(int edge = 0; edge < perimeter.length; edge++){
                Vec3 a = perimeter[edge];
                Vec3 b = perimeter[(edge + 1) % perimeter.length];
                if(a.get(sweep) > b.get(sweep)){
                    Vec3 swap = a;
                    a = b;
                    b = swap;
                }
                if(a.get(sweep) > end || b.get(sweep) < start) continue;
                double width = b.get(sweep) - a.get(sweep);
                if(width == 0D){
                    low = Math.min(low, Math.min(a.get(depth), b.get(depth)));
                    high = Math.max(high, Math.max(a.get(depth), b.get(depth)));
                    continue;
                }
                double slope = (b.get(depth) - a.get(depth)) / width;
                double first = a.get(depth) + slope * (Math.max(start, a.get(sweep)) - a.get(sweep));
                double last = a.get(depth) + slope * (Math.min(end, b.get(sweep)) - a.get(sweep));
                low = Math.min(low, Math.min(first, last));
                high = Math.max(high, Math.max(first, last));
            }
            Vec3 lower = from.with(sweep, start).with(depth, low);
            Vec3 upper = to.with(sweep, end).with(depth, high);
            shape = Shapes.or(shape, Shapes.box(lower.x, lower.y, lower.z, upper.x, upper.y, upper.z));
        }
        return shape;
    }

    private static Vec3 vector(JsonArray values){
        return new Vec3(values.get(0).getAsDouble() / 16D, values.get(1).getAsDouble() / 16D, values.get(2).getAsDouble() / 16D);
    }

    private static Vec3 transform(JsonObject element, Vec3 point){
        if(!element.has("rotation")) return point;
        JsonObject rotation = element.getAsJsonObject("rotation");
        Vec3 origin = vector(rotation.getAsJsonArray("origin"));
        String axis = rotation.get("axis").getAsString();
        double angle = Math.toRadians(rotation.get("angle").getAsDouble());
        Quaterniond turn = switch(axis){
            case "x" -> new Quaterniond().rotateX(angle);
            case "y" -> new Quaterniond().rotateY(angle);
            case "z" -> new Quaterniond().rotateZ(angle);
            default -> throw new IllegalArgumentException("Unknown model rotation axis: " + axis);
        };
        Vector3d local = new Vector3d(point.x - origin.x, point.y - origin.y, point.z - origin.z);
        turn.transform(local);
        if(rotation.has("rescale") && rotation.get("rescale").getAsBoolean()){
            double scale = 1D / Math.cos(angle);
            local.mul(axis.equals("x") ? 1D : scale, axis.equals("y") ? 1D : scale, axis.equals("z") ? 1D : scale);
        }
        return new Vec3(local.x + origin.x, local.y + origin.y, local.z + origin.z);
    }
}
