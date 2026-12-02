package com.rieno.gadgetsandgizmos.lib.display;

import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3d;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import java.util.List;
import java.util.function.UnaryOperator;

// Keep a rectangular canvas independent of a display block and authored pixel resolution
public record HologramPlane(Vec3 center, Vec3 right, Vec3 up, double width, double height){
    public static final String TAG = "HologramPlanes";
    public static final int PIXELS_PER_BLOCK = 96;
    public static final int DEFAULT_PIXELS = PIXELS_PER_BLOCK;
    public static final java.util.Set<String> LEGACY_INPUTS = java.util.Set.of("target", "offset_x", "offset_y", "offset_z", "size_x", "size_y", "projection_rotation");

    // Migrate only once so these names remain available for new authored widget bindings.
    public static boolean migrateInputs(CompoundTag data){
        if(data.getBoolean("FreeHologramPlane")) return false;
        for(String key : java.util.List.of("Defaults", "DynamicInputs", "InputLabels", "InputOptions", "HudFieldLabels")){
            var fields = data.getCompound(key); LEGACY_INPUTS.forEach(fields::remove);
        }
        data.remove("TargetData"); data.putBoolean("FreeHologramPlane", true);
        return true;
    }
    public static final double MIN_SIZE = .125, MAX_SIZE = 64, MAX_OFFSET = 32;
    public static final int MAX_PIXELS = (int)(MAX_SIZE * PIXELS_PER_BLOCK);
    public static final double CORNER_RADIUS = .055, MOVE_RADIUS = .14;
    public enum Handle{
        MOVE, BOTTOM_LEFT, BOTTOM_RIGHT, TOP_RIGHT, TOP_LEFT, LEFT_EDGE, RIGHT_EDGE, TOP_EDGE, BOTTOM_EDGE;
        public boolean isEdge(){ return this == LEFT_EDGE || this == RIGHT_EDGE || this == TOP_EDGE || this == BOTTOM_EDGE; }
        public boolean isCorner(){ return this != MOVE && !isEdge(); }
    }

    public HologramPlane{
        if(!finite(center) || !finite(right) || !finite(up) || right.lengthSqr() < 1E-12
                || !Double.isFinite(width) || !Double.isFinite(height)
                || width < MIN_SIZE || height < MIN_SIZE || width > MAX_SIZE || height > MAX_SIZE)
            throw new IllegalArgumentException("Invalid hologram plane");
        right = right.normalize();
        up = up.subtract(right.scale(up.dot(right)));
        if(up.lengthSqr() < 1E-12) throw new IllegalArgumentException("Hologram plane axes must be independent");
        up = up.normalize();
    }

    public static HologramPlane above(Direction facing){
        return new HologramPlane(new Vec3(.5, 1.5, .5), Vec3.atLowerCornerOf(facing.getCounterClockWise().getNormal()), new Vec3(0, 1, 0), 1, 1);
    }
    // Growing a plane adds authored pixels while every widget retains its physical size.
    public int canvasWidth(){ return (int)Math.ceil(width * PIXELS_PER_BLOCK - 1E-7); }
    public int canvasHeight(){ return (int)Math.ceil(height * PIXELS_PER_BLOCK - 1E-7); }
    public WidgetCanvasProjection.Layout canvasLayout(){
        return new WidgetCanvasProjection.Layout(-width * PIXELS_PER_BLOCK / 2, -height * PIXELS_PER_BLOCK / 2,
                0, canvasWidth(), canvasHeight(), canvasWidth(), canvasHeight(), 0);
    }
    public DisplayWidgetProjection.Point canvasPoint(Hit hit){
        return new DisplayWidgetProjection.Point(hit.x() * width * PIXELS_PER_BLOCK, hit.y() * height * PIXELS_PER_BLOCK);
    }
    // Update the editor's available space without scaling or moving its existing elements.
    public boolean updateCanvas(CompoundTag data){
        int w = canvasWidth(), h = canvasHeight();
        if(data.getInt("WidgetWidth") == w && data.getInt("WidgetHeight") == h) return false;
        data.putInt("WidgetWidth", w); data.putInt("WidgetHeight", h);
        return true;
    }
    public Vec3 normal(){ return right.cross(up); }
    public double cornerRadius(){ return Math.min(CORNER_RADIUS, Math.min(width, height) * .12); }
    public double moveRadius(){ return Math.min(MOVE_RADIUS, Math.min(width, height) * .23); }
    public Vec3 point(double x, double y){ return center.add(right.scale((x - .5) * width)).add(up.scale((.5 - y) * height)); }
    public Vec3 corner(Handle handle){
        return switch(handle){
            case MOVE -> center;
            case BOTTOM_LEFT -> point(0, 1);
            case BOTTOM_RIGHT -> point(1, 1);
            case TOP_RIGHT -> point(1, 0);
            case TOP_LEFT -> point(0, 0);
            case LEFT_EDGE -> point(0, .5);
            case RIGHT_EDGE -> point(1, .5);
            case TOP_EDGE -> point(.5, 0);
            case BOTTOM_EDGE -> point(.5, 1);
        };
    }
    // Half extents use the plane's right/up/normal axes for both painting and ray picking.
    public Vec3 handleHalfExtents(Handle handle){
        if(handle == Handle.MOVE) return new Vec3(moveRadius(), moveRadius(), moveRadius());
        if(handle.isCorner()) return new Vec3(cornerRadius(), cornerRadius(), cornerRadius());
        double radius = Math.min(.025, Math.min(width, height) * .06);
        boolean vertical = handle == Handle.LEFT_EDGE || handle == Handle.RIGHT_EDGE;
        double length = Math.min(.22, (vertical ? height : width) * .22);
        return vertical ? new Vec3(radius, length, radius) : new Vec3(length, radius, radius);
    }
    public HologramPlane at(Vec3 position){ return new HologramPlane(position, right, up, width, height); }
    public HologramPlane clampCenter(Vec3 origin, double radius){
        Vec3 offset = center.subtract(origin);
        return offset.lengthSqr() <= radius * radius ? this : at(origin.add(offset.normalize().scale(radius)));
    }
    // Migrate saved placements without changing their sizes, angles or node identities.
    public static void clampSavedCenters(CompoundTag placements, Vec3 origin, double radius){
        for(String key : placements.getAllKeys()){
            var plane = read(placements.getCompound(key));
            if(plane != null) placements.put(key, plane.clampCenter(origin, radius).toTag());
        }
    }
    public Quaterniondc orientation(){
        var normal = normal();
        var basis = new Matrix3d().setColumn(0, vector(right)).setColumn(1, vector(up)).setColumn(2, vector(normal));
        return new Quaterniond().setFromNormalized(basis);
    }
    public HologramPlane transform(UnaryOperator<Vec3> positions, UnaryOperator<Vec3> directions){
        return new HologramPlane(positions.apply(center), directions.apply(right), directions.apply(up), width, height);
    }
    public HologramPlane rotate(Quaterniondc rotation, Vec3 position){
        return new HologramPlane(position, rotateVector(rotation, right), rotateVector(rotation, up), width, height);
    }
    public HologramPlane roll(double degrees){
        return rotate(new Quaterniond().rotationAxis(Math.toRadians(degrees), normal().x, normal().y, normal().z), center);
    }

    // Corner drags anchor the opposite corner; edge drags hinge about the opposite edge.
    public HologramPlane resize(Handle handle, Vec3 position){ return resize(handle, position, false); }
    public HologramPlane resize(Handle handle, Vec3 position, boolean snap){
        if(handle == Handle.MOVE) throw new IllegalArgumentException("A move handle cannot resize a plane");
        if(snap) return HologramSnapGrid.snapHandle(resize(handle, HologramSnapGrid.snap(position), false), handle, position);
        if(handle.isEdge()) return resizeEdge(handle, position);
        int x = handle == Handle.BOTTOM_LEFT || handle == Handle.TOP_LEFT ? -1 : 1;
        int y = handle == Handle.BOTTOM_LEFT || handle == Handle.BOTTOM_RIGHT ? -1 : 1;
        Vec3 opposite = center.subtract(right.scale(x * width / 2)).subtract(up.scale(y * height / 2));
        Vec3 diagonal = position.subtract(opposite);
        Vec3 projected = diagonal.subtract(normal().scale(diagonal.dot(normal())));
        if(projected.lengthSqr() < 1E-10 || diagonal.lengthSqr() < 1E-10) return this;
        var tilt = new Quaterniond().rotationTo(vector(projected.normalize()), vector(diagonal.normalize()));
        Vec3 nextRight = rotateVector(tilt, right), nextUp = rotateVector(tilt, up);
        double w = Math.clamp(x * diagonal.dot(nextRight), MIN_SIZE, MAX_SIZE);
        double h = Math.clamp(y * diagonal.dot(nextUp), MIN_SIZE, MAX_SIZE);
        Vec3 nextCenter = opposite.add(nextRight.scale(x * w / 2)).add(nextUp.scale(y * h / 2));
        return new HologramPlane(nextCenter, nextRight, nextUp, w, h);
    }
    private HologramPlane resizeEdge(Handle handle, Vec3 position){
        boolean horizontal = handle == Handle.LEFT_EDGE || handle == Handle.RIGHT_EDGE;
        int sign = handle == Handle.LEFT_EDGE || handle == Handle.BOTTOM_EDGE ? -1 : 1;
        Vec3 axis = horizontal ? right : up, tangent = horizontal ? up : right;
        double size = horizontal ? width : height;
        Vec3 opposite = center.subtract(axis.scale(sign * size / 2));
        Vec3 delta = position.subtract(opposite);
        delta = delta.subtract(tangent.scale(delta.dot(tangent)));
        if(delta.lengthSqr() < 1E-10) return this;
        double angle = Math.atan2(delta.dot(normal()), delta.dot(axis.scale(sign)));
        Vec3 direction = axis.scale(sign * Math.cos(angle)).add(normal().scale(Math.sin(angle)));
        double nextSize = Math.clamp(delta.dot(direction), MIN_SIZE, MAX_SIZE);
        Vec3 nextAxis = direction.scale(sign);
        Vec3 nextCenter = opposite.add(direction.scale(nextSize / 2));
        return horizontal ? new HologramPlane(nextCenter, nextAxis, up, nextSize, height)
                : new HologramPlane(nextCenter, right, nextAxis, width, nextSize);
    }

    public @Nullable Hit intersect(Vec3 eye, Vec3 direction, double reach){
        double denominator = direction.dot(normal());
        if(Math.abs(denominator) < 1E-9) return null;
        double distance = center.subtract(eye).dot(normal()) / denominator;
        if(!Double.isFinite(distance) || distance < 0 || distance > reach) return null;
        Vec3 relative = eye.add(direction.scale(distance)).subtract(center);
        return new Hit(distance, .5 + relative.dot(right) / width, .5 - relative.dot(up) / height);
    }
    public @Nullable Pick pickHandle(Vec3 eye, Vec3 direction, double reach){
        Pick best = null;
        for(Handle handle : List.of(Handle.BOTTOM_LEFT, Handle.BOTTOM_RIGHT, Handle.TOP_RIGHT, Handle.TOP_LEFT,
                Handle.LEFT_EDGE, Handle.RIGHT_EDGE, Handle.TOP_EDGE, Handle.BOTTOM_EDGE, Handle.MOVE)){
            if(handle == Handle.MOVE && best != null) break;
            Vec3 relative = eye.subtract(corner(handle));
            Vec3 origin = new Vec3(relative.dot(right), relative.dot(up), relative.dot(normal()));
            Vec3 ray = new Vec3(direction.dot(right), direction.dot(up), direction.dot(normal()));
            var bounds = handleHalfExtents(handle).scale(handle == Handle.MOVE ? 1 : 1.6);
            var intersection = new AABB(-bounds.x, -bounds.y, -bounds.z, bounds.x, bounds.y, bounds.z).clip(origin, origin.add(ray.scale(reach)));
            if(intersection.isEmpty()) continue;
            double distance = intersection.get().distanceTo(origin);
            if(best == null || distance < best.distance()) best = new Pick(handle, distance);
        }
        return best;
    }
    // Resize handles take priority; any remaining point on the canvas carries the whole plane.
    public @Nullable Pick pickEditTarget(Vec3 eye, Vec3 direction, double reach){
        var handle = pickHandle(eye, direction, reach);
        if(handle != null) return handle;
        var hit = intersect(eye, direction, reach);
        return hit != null && hit.inside() ? new Pick(Handle.MOVE, hit.distance()) : null;
    }
    public CompoundTag toTag(){
        var tag = new CompoundTag();
        put(tag, "Center", center); put(tag, "Right", right); put(tag, "Up", up);
        tag.putDouble("Width", width); tag.putDouble("Height", height);
        return tag;
    }
    public static @Nullable HologramPlane read(CompoundTag tag){
        try{ return new HologramPlane(get(tag, "Center"), get(tag, "Right"), get(tag, "Up"), tag.getDouble("Width"), tag.getDouble("Height")); }
        catch(IllegalArgumentException ex){ return null; }
    }
    public static Vec3 rotateVector(Quaterniondc rotation, Vec3 vector){
        var result = rotation.transform(vector(vector)); return new Vec3(result.x, result.y, result.z);
    }
    private static Vector3d vector(Vec3 value){ return new Vector3d(value.x, value.y, value.z); }
    private static boolean finite(Vec3 value){ return value != null && Double.isFinite(value.x) && Double.isFinite(value.y) && Double.isFinite(value.z); }
    private static void put(CompoundTag tag, String name, Vec3 value){
        var data = new CompoundTag(); data.putDouble("X", value.x); data.putDouble("Y", value.y); data.putDouble("Z", value.z); tag.put(name, data);
    }
    private static Vec3 get(CompoundTag tag, String name){ var data = tag.getCompound(name); return new Vec3(data.getDouble("X"), data.getDouble("Y"), data.getDouble("Z")); }
    public record Hit(double distance, double x, double y){ public boolean inside(){ return x >= 0 && x <= 1 && y >= 0 && y <= 1; } }
    public record Pick(Handle handle, double distance){}
}
