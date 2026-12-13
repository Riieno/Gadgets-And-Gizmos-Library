package com.rieno.gadgetsandgizmos.lib.client.render;

import net.minecraft.world.phys.Vec3;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.Objects;

// Fuse neighbouring, similarly directed exhaust slices into bounded elliptical volumes.
public final class PlumeVolumeMerger{
    private static final int MAX_SOURCES = 16;
    private static final int MAX_CANDIDATES = 48;
    private PlumeVolumeMerger(){}

    public record Volume<T>(Vec3 from, Vec3 to, float radiusX, float radiusY, float start, float end,
                            float opacity, float weight, int sources, T material, List<Field> fields){
        public Volume(Vec3 from, Vec3 to, float radiusX, float radiusY, float start, float end,
                      float opacity, float weight, int sources, T material){
            this(from,to,radiusX,radiusY,start,end,opacity,weight,sources,material,
                    List.of(new Field(from,to,radiusX,radiusY,start,end,opacity)));
        }
        public Volume{
            if(from == null || to == null || !Double.isFinite(from.x + from.y + from.z + to.x + to.y + to.z)
                    || !Float.isFinite(radiusX + radiusY + start + end + opacity + weight)
                    || radiusX <= 0 || radiusY <= 0 || weight <= 0 || sources < 1 || sources > MAX_SOURCES)
                throw new IllegalArgumentException("A plume volume needs finite geometry and a bounded source count");
            fields = List.copyOf(fields);
            if(fields.isEmpty() || fields.size() > MAX_SOURCES) throw new IllegalArgumentException("A bounded density field is required");
        }
    }

    // Retain original axes, widths and fade ranges inside a shared draw proxy.
    public record Field(Vec3 from, Vec3 to, float radiusX, float radiusY, float start, float end, float opacity){
        public Vec3 axis(){ return to.subtract(from).normalize(); }
        public Vec3 localPosition(Vec3 point){
            Vec3 axis = axis(), side = side(axis), offset = point.subtract(from);
            return new Vec3(offset.dot(side),offset.dot(axis.cross(side)),offset.dot(axis));
        }
    }

    public interface Materials<T>{
        default boolean spatialFields(T material){ return false; }
        default T trailMaterial(T first, T second, float split){ return Objects.equals(first,second) ? first : null; }
        boolean compatible(T first, T second);
        T mix(T first, T second, float firstWeight, float secondWeight);
    }

    // Collapse consecutive straight slices without flattening bends, colour changes or collision gaps.
    public static <T> Volume<T> coalesce(Volume<T> a, Volume<T> b){
        if(!Objects.equals(a.material(),b.material())) return null;
        return coalesce(a,b,a.material());
    }

    public static <T> Volume<T> coalesce(Volume<T> a, Volume<T> b, Materials<T> materials){
        T material=materials.trailMaterial(a.material(),b.material(),a.end());
        return material == null ? null : coalesce(a,b,material);
    }

    private static <T> Volume<T> coalesce(Volume<T> a, Volume<T> b, T material){
        if(a.radiusX() != b.radiusX() || a.radiusY() != b.radiusY()
                || a.sources() != 1 || b.sources() != 1 || a.to().distanceToSqr(b.from()) > 1.0E-10
                || Math.abs(a.opacity() - b.opacity()) >= .004F || Math.abs(a.end() - b.start()) > .001F) return null;
        Vec3 first = a.to().subtract(a.from()), second = b.to().subtract(b.from());
        double lengthA = first.length(), lengthB = second.length();
        double spanA = a.end() - a.start(), spanB = b.end() - b.start();
        if(lengthA <= .0001 || lengthB <= .0001 || spanA <= 0 || spanB <= 0
                || first.dot(second) / (lengthA * lengthB) <= .99999) return null;
        // Fresh head and expiring tail slices can have tiny spans; division amplifies their float rounding.
        double roundoff=(lengthA+lengthB)*(Math.ulp(a.start())+2D*Math.ulp(a.end())+Math.ulp(b.end()));
        if(Math.abs(lengthA*spanB-lengthB*spanA) >= .03*spanA*spanB+roundoff) return null;
        float opacity = (float)((a.opacity() * lengthA + b.opacity() * lengthB) / (lengthA + lengthB));
        return new Volume<>(a.from(), b.to(), a.radiusX(), a.radiusY(), a.start(), b.end(), opacity, a.weight(), 1, material);
    }

    private static final class Cell{
        private int x, y, z;
        Cell(int x, int y, int z){ set(x, y, z); }
        Cell set(int x, int y, int z){ this.x = x; this.y = y; this.z = z; return this; }
        int x(){ return x; }
        int y(){ return y; }
        int z(){ return z; }
        @Override public int hashCode(){ return (x * 31 + y) * 31 + z; }
        @Override public boolean equals(Object val){ return val instanceof Cell other && x == other.x && y == other.y && z == other.z; }
    }
    private static final class Group<T>{
        Volume<T> volume;
        int seen;
        final Set<Cell> cells = new LinkedHashSet<>();
        Group(Volume<T> volume){ this.volume = volume; }
    }

    // Spatial buckets and candidate/source limits bound work in crowded scenes.
    public static <T> List<Volume<T>> merge(List<Volume<T>> input, Materials<T> materials){
        List<Volume<T>> current = input;
        for(int pass = 0; pass < 3; pass++){
            var next = mergePass(current, materials);
            if(next.size() >= current.size()) return next;
            current = next;
        }
        return current;
    }

    // Merge complete square nozzle banks; a three-by-three bank may omit only its centre
    public static <T> List<Volume<T>> mergeNozzleGrids(List<Volume<T>> input, Materials<T> materials){
        if(input.size() < 4) return List.copyOf(input);
        double size = 1;
        for(var volume : input) size = Math.max(size, Math.max(volume.radiusX(), volume.radiusY()) * 2);
        Map<Cell, List<Integer>> buckets = new HashMap<>();
        for(int idx = 0; idx < input.size(); idx++){
            Vec3 point = input.get(idx).from();
            buckets.computeIfAbsent(new Cell(cell(point.x, size), cell(point.y, size), cell(point.z, size)), ignored -> new ArrayList<>()).add(idx);
        }
        boolean[] used = new boolean[input.size()];
        // This lookup is never inserted into a bucket or a retained group.
        Cell lookup = new Cell(0, 0, 0);
        Map<Integer, Volume<T>> merged = new HashMap<>();
        for(int width : new int[]{3, 2}) for(int idx = 0; idx < input.size(); idx++){
            if(used[idx] || input.get(idx).sources() != 1) continue;
            var first = input.get(idx);
            Vec3 axis = first.to().subtract(first.from()).normalize();
            int checked = 0;
            boolean joined = false;
            Cell anchor = new Cell(cell(first.from().x, size), cell(first.from().y, size), cell(first.from().z, size));
            search:
            for(int x = -1; x <= 1; x++) for(int y = -1; y <= 1; y++) for(int z = -1; z <= 1; z++){
                List<Integer> neighbours = buckets.get(lookup.set(anchor.x() + x, anchor.y() + y, anchor.z() + z));
                if(neighbours == null) continue;
                for(int neighbourIndex = 0; neighbourIndex < neighbours.size(); neighbourIndex++){
                    int neighbour = neighbours.get(neighbourIndex);
                    if(neighbour == idx || used[neighbour]) continue;
                    if(++checked > MAX_CANDIDATES) break search;
                    var other = input.get(neighbour);
                    if(!gridCompatible(first, other, materials)) continue;
                    Vec3 step = other.from().subtract(first.from());
                    if(Math.abs(step.dot(axis)) > .05D) continue;
                    step = step.subtract(axis.scale(step.dot(axis)));
                    double spacing = step.length();
                    if(spacing < .1D || spacing > (Math.max(first.radiusX(), first.radiusY())
                            + Math.max(other.radiusX(), other.radiusY())) * 1.1D) continue;
                    for(int sign : new int[]{1, -1}){
                        Vec3 vertical = axis.cross(step).scale(sign);
                        List<Integer> bank = new ArrayList<>();
                        boolean complete = true;
                        for(int column = 0; column < width && complete; column++) for(int row = 0; row < width; row++){
                            Vec3 point = first.from().add(step.scale(column)).add(vertical.scale(row));
                            int found = gridPoint(input, buckets, used, point, size, spacing * .08D, first, materials, lookup);
                            if(found < 0){
                                if(width == 3 && column == 1 && row == 1) continue;
                                complete = false;
                                break;
                            }
                            if(bank.contains(found)){ complete = false; break; }
                            bank.add(found);
                        }
                        if(!complete) continue;
                        Volume<T> volume = input.get(bank.getFirst());
                        for(int member = 1; member < bank.size() && volume != null; member++) volume = combine(volume, input.get(bank.get(member)), materials);
                        if(volume == null) continue;
                        for(int member : bank) used[member] = true;
                        merged.put(bank.getFirst(), volume);
                        joined = true;
                        break;
                    }
                    if(joined) break search;
                }
            }
        }
        List<Volume<T>> result = new ArrayList<>();
        for(int idx = 0; idx < input.size(); idx++){
            if(merged.containsKey(idx)) result.add(merged.get(idx));
            else if(!used[idx]) result.add(input.get(idx));
        }
        return List.copyOf(result);
    }

    private static <T> boolean gridCompatible(Volume<T> first, Volume<T> other, Materials<T> materials){
        return other.sources() == 1 && materials.compatible(first.material(), other.material())
                && Math.abs(first.start() - other.start()) <= .08F && Math.abs(first.end() - other.end()) <= .08F
                && Math.abs(first.radiusX() - other.radiusX()) <= .05F && Math.abs(first.radiusY() - other.radiusY()) <= .05F
                && first.to().subtract(first.from()).normalize().dot(other.to().subtract(other.from()).normalize()) >= .985D;
    }

    private static <T> int gridPoint(List<Volume<T>> input, Map<Cell, List<Integer>> buckets, boolean[] used,
            Vec3 point, double size, double tolerance, Volume<T> first, Materials<T> materials, Cell lookup){
        int anchorX = cell(point.x, size), anchorY = cell(point.y, size), anchorZ = cell(point.z, size);
        for(int x = -1; x <= 1; x++) for(int y = -1; y <= 1; y++) for(int z = -1; z <= 1; z++){
            List<Integer> neighbours = buckets.get(lookup.set(anchorX + x, anchorY + y, anchorZ + z));
            if(neighbours == null) continue;
            for(int neighbour = 0; neighbour < neighbours.size(); neighbour++){
                int idx = neighbours.get(neighbour);
                if(!used[idx] && input.get(idx).from().distanceToSqr(point) <= tolerance * tolerance
                        && gridCompatible(first, input.get(idx), materials)) return idx;
            }
        }
        return -1;
    }

    private static <T> List<Volume<T>> mergePass(List<Volume<T>> input, Materials<T> materials){
        if(input.size() < 2) return List.copyOf(input);
        var sorted = new ArrayList<>(input);
        sorted.sort(Comparator.<Volume<T>>comparingDouble(v -> v.from().x)
                .thenComparingDouble(v -> v.from().y).thenComparingDouble(v -> v.from().z)
                .thenComparingDouble(Volume::start).thenComparingDouble(Volume::end));
        double cellSize = 1;
        for(var volume : input) cellSize = Math.max(cellSize, Math.max(volume.radiusX(), volume.radiusY()) * 2);
        for(var volume : input) if(materials.spatialFields(volume.material())) cellSize = Math.max(cellSize,volume.from().distanceTo(volume.to())*.25);
        Map<Cell, Set<Group<T>>> cells = new HashMap<>();
        List<Group<T>> groups = new ArrayList<>();
        int generation = 0;
        for(var volume : sorted){
            generation++;
            Group<T> joined = null;
            int checked = 0;
            var query = cells(volume,cellSize,materials.spatialFields(volume.material()));
            search:
            for(int cx=query[0];cx<=query[1];cx++) for(int cy=query[2];cy<=query[3];cy++) for(int cz=query[4];cz<=query[5];cz++){
                var nearby = cells.get(new Cell(cx,cy,cz));
                if(nearby == null) continue;
                for(var group : nearby){
                    if(group.seen == generation) continue;
                    group.seen = generation;
                    if(++checked > MAX_CANDIDATES) break search;
                    var merged = combine(group.volume, volume, materials);
                    if(merged == null) continue;
                    group.volume = merged;
                    joined = group;
                    break search;
                }
            }
            if(joined == null){ joined = new Group<>(volume); groups.add(joined); }
            // Index the whole nozzle ellipse so a larger cluster can accept its next adjacent jet.
            var merged = joined.volume;
            if(merged.sources() == MAX_SOURCES){
                for(var key : joined.cells) cells.get(key).remove(joined);
                joined.cells.clear();
                continue;
            }
            var bounds = cells(merged,cellSize,materials.spatialFields(merged.material()));
            for(int cx=bounds[0];cx<=bounds[1];cx++) for(int cy=bounds[2];cy<=bounds[3];cy++) for(int cz=bounds[4];cz<=bounds[5];cz++){
                var key = new Cell(cx, cy, cz);
                cells.computeIfAbsent(key, ignored -> new LinkedHashSet<>()).add(joined);
                joined.cells.add(key);
            }
        }
        List<Volume<T>> result = new ArrayList<>(groups.size());
        for(var group : groups) result.add(group.volume);
        return result;
    }

    private static int cell(double value, double size){ return (int)Math.floor(value / size); }

    private static <T> Volume<T> combine(Volume<T> a, Volume<T> b, Materials<T> materials){
        if(a.sources() + b.sources() > MAX_SOURCES || !materials.compatible(a.material(), b.material())) return null;
        if(!materials.spatialFields(a.material())) return combineParallel(a,b,materials);
        // Parallel neighbours need one continuous cloud and core, not independent narrow fields in one proxy.
        if(parallelFields(a) && parallelFields(b)){
            var joined = combineParallel(a,b,materials);
            if(joined != null){
                double density = a.fields().stream().mapToDouble(PlumeVolumeMerger::integratedDensity).sum()
                        + b.fields().stream().mapToDouble(PlumeVolumeMerger::integratedDensity).sum();
                double volume = joined.radiusX()*joined.radiusY()*joined.from().distanceTo(joined.to());
                var field = new Field(joined.from(),joined.to(),joined.radiusX(),joined.radiusY(),joined.start(),joined.end(),(float)(density/volume));
                return new Volume<>(joined.from(),joined.to(),joined.radiusX(),joined.radiusY(),joined.start(),joined.end(),
                        joined.opacity(),joined.weight(),joined.sources(),joined.material(),List.of(field));
            }
        }
        return combineFields(a,b,materials);
    }

    private static double integratedDensity(Field field){
        return field.opacity()*field.radiusX()*field.radiusY()*field.from().distanceTo(field.to());
    }

    private static boolean parallelFields(Volume<?> volume){
        Vec3 axis=volume.to().subtract(volume.from()).normalize();
        double length=volume.from().distanceTo(volume.to()), tolerance=length*.12+.025;
        for(var field : volume.fields()){
            if(field.axis().dot(axis) < .985 || Math.abs(field.start()-volume.start()) > .08F
                    || Math.abs(field.end()-volume.end()) > .08F
                    || Math.abs(field.from().subtract(volume.from()).dot(axis)) > tolerance
                    || Math.abs(field.to().subtract(volume.from()).dot(axis)-length) > tolerance) return false;
        }
        return true;
    }

    private static <T> Volume<T> combineParallel(Volume<T> a, Volume<T> b, Materials<T> materials){
        if(Math.abs(a.start() - b.start()) > .08F || Math.abs(a.end() - b.end()) > .08F) return null;
        Vec3 first = a.to().subtract(a.from()), second = b.to().subtract(b.from());
        double length = first.length(), otherLength = second.length();
        if(length < 1.0E-5 || otherLength < 1.0E-5) return null;
        Vec3 axis = first.scale(1 / length), otherAxis = second.scale(1 / otherLength);
        if(axis.dot(otherAxis) < .985) return null;
        Vec3 side = side(axis), up = axis.cross(side);
        Vec3 offset = b.from().subtract(a.from()), tip = b.to().subtract(a.from());
        double near = offset.dot(axis), far = tip.dot(axis);
        double tolerance = Math.min(length, otherLength) * .12 + .025;
        if(Math.abs(near) > tolerance || Math.abs(far - length) > tolerance) return null;
        double dx = offset.dot(side), dy = offset.dot(up);
        double sumX = a.radiusX() + b.radiusX(), sumY = a.radiusY() + b.radiusY();
        if(dx * dx / (sumX * sumX) + dy * dy / (sumY * sumY) > 1.06 * 1.06) return null;
        double tipX = tip.dot(side), tipY = tip.dot(up);
        double lowX = Math.min(-a.radiusX(), Math.min(dx, tipX) - b.radiusX());
        double highX = Math.max(a.radiusX(), Math.max(dx, tipX) + b.radiusX());
        double lowY = Math.min(-a.radiusY(), Math.min(dy, tipY) - b.radiusY());
        double highY = Math.max(a.radiusY(), Math.max(dy, tipY) + b.radiusY());
        float radiusX = (float)((highX - lowX) * .5), radiusY = (float)((highY - lowY) * .5);
        // Avoid replacing narrow crossing trails with an expensive cloud of mostly empty space.
        if(radiusX * radiusY > (a.weight() + b.weight()) * 1.25F || Math.max(radiusX, radiusY) > Math.min(radiusX, radiusY) * 8) return null;
        double start = Math.min(0, near), end = Math.max(length, far);
        Vec3 origin = a.from().add(side.scale((lowX + highX) * .5)).add(up.scale((lowY + highY) * .5)).add(axis.scale(start));
        float weight = a.weight() + b.weight(), fraction = b.weight() / weight;
        return new Volume<>(origin, origin.add(axis.scale(end - start)), radiusX, radiusY,
                lerp(a.start(), b.start(), fraction), lerp(a.end(), b.end(), fraction),
                lerp(a.opacity(), b.opacity(), fraction), weight, a.sources() + b.sources(),
                materials.mix(a.material(), b.material(), a.weight() * a.opacity(), b.weight() * b.opacity()));
    }

    private static int[] cells(Volume<?> volume, double size, boolean full){
        double radius = Math.max(volume.radiusX(),volume.radiusY());
        Vec3 end = full ? volume.to() : volume.from();
        return new int[]{cell(Math.min(volume.from().x,end.x)-radius,size),cell(Math.max(volume.from().x,end.x)+radius,size),
                cell(Math.min(volume.from().y,end.y)-radius,size),cell(Math.max(volume.from().y,end.y)+radius,size),
                cell(Math.min(volume.from().z,end.z)-radius,size),cell(Math.max(volume.from().z,end.z)+radius,size)};
    }

    private static <T> Volume<T> combineFields(Volume<T> a, Volume<T> b, Materials<T> materials){
        boolean touching = false;
        for(var first : a.fields()) for(var second : b.fields()){
            double radius = Math.max(first.radiusX(),first.radiusY()) + Math.max(second.radiusX(),second.radiusY());
            if(segmentDistanceSquared(first.from(),first.to(),second.from(),second.to()) <= radius*radius) touching = true;
        }
        if(!touching) return null;
        Vec3 axis = a.to().subtract(a.from()).normalize();
        if(axis.lengthSqr() < .5) return null;
        Vec3 side = side(axis), up = axis.cross(side);
        var originals = new ArrayList<>(a.fields()); originals.addAll(b.fields());
        var fields = fuseParallelComponents(originals);
        double lowX=Double.POSITIVE_INFINITY, lowY=lowX, lowZ=lowX;
        double highX=Double.NEGATIVE_INFINITY, highY=highX, highZ=highX, occupied=0;
        for(var field : fields){
            Vec3 fieldAxis = field.axis(), fieldSide = side(fieldAxis), fieldUp = fieldAxis.cross(fieldSide);
            double rx = Math.abs(fieldSide.dot(side))*field.radiusX()+Math.abs(fieldUp.dot(side))*field.radiusY();
            double ry = Math.abs(fieldSide.dot(up))*field.radiusX()+Math.abs(fieldUp.dot(up))*field.radiusY();
            double rz = Math.abs(fieldSide.dot(axis))*field.radiusX()+Math.abs(fieldUp.dot(axis))*field.radiusY();
            for(Vec3 point : List.of(field.from(),field.to())){
                Vec3 delta = point.subtract(a.from());
                lowX=Math.min(lowX,delta.dot(side)-rx); highX=Math.max(highX,delta.dot(side)+rx);
                lowY=Math.min(lowY,delta.dot(up)-ry); highY=Math.max(highY,delta.dot(up)+ry);
                lowZ=Math.min(lowZ,delta.dot(axis)-rz); highZ=Math.max(highZ,delta.dot(axis)+rz);
            }
            occupied += field.from().distanceTo(field.to())*field.radiusX()*field.radiusY()*4;
        }
        // Avoid a large empty ray-march box around sparse crossing trails.
        if((highX-lowX)*(highY-lowY)*(highZ-lowZ) > occupied*6) return null;
        Vec3 origin = a.from().add(side.scale((lowX+highX)*.5)).add(up.scale((lowY+highY)*.5)).add(axis.scale(lowZ));
        float weight = a.weight()+b.weight(), fraction = b.weight()/weight;
        return new Volume<>(origin,origin.add(axis.scale(highZ-lowZ)),(float)((highX-lowX)*.5),(float)((highY-lowY)*.5),
                0,1,lerp(a.opacity(),b.opacity(),fraction),weight,a.sources()+b.sources(),
                materials.mix(a.material(),b.material(),a.weight()*a.opacity(),b.weight()*b.opacity()),fields);
    }

    // A short or crossing field must not prevent the remaining parallel bank from forming one cloud.
    private static List<Field> fuseParallelComponents(List<Field> fields){
        var result = new ArrayList<Field>();
        boolean[] visited = new boolean[fields.size()];
        for(int seed=0;seed<fields.size();seed++){
            if(visited[seed]) continue;
            var component = new ArrayList<Field>();
            var pending = new java.util.ArrayDeque<Integer>(); pending.add(seed); visited[seed]=true;
            while(!pending.isEmpty()){
                var field = fields.get(pending.removeFirst()); component.add(field);
                for(int idx=0;idx<fields.size();idx++) if(!visited[idx] && adjacentParallel(field,fields.get(idx))){
                    visited[idx]=true; pending.addLast(idx);
                }
            }
            Field fused = fuseParallelComponent(component);
            if(fused == null) result.addAll(component); else result.add(fused);
        }
        return List.copyOf(result);
    }

    private static boolean adjacentParallel(Field a, Field b){
        Vec3 axis=a.axis(), offset=b.from().subtract(a.from()), tip=b.to().subtract(a.from());
        double length=a.from().distanceTo(a.to()), tolerance=Math.min(length,b.from().distanceTo(b.to()))*.12+.025;
        if(axis.dot(b.axis()) < .985 || Math.abs(a.start()-b.start()) > .08F || Math.abs(a.end()-b.end()) > .08F
                || Math.abs(offset.dot(axis)) > tolerance || Math.abs(tip.dot(axis)-length) > tolerance) return false;
        Vec3 side=side(axis), up=axis.cross(side);
        double x=offset.dot(side)/(a.radiusX()+b.radiusX()), y=offset.dot(up)/(a.radiusY()+b.radiusY());
        return x*x+y*y <= 1.06*1.06;
    }

    private static Field fuseParallelComponent(List<Field> fields){
        if(fields.size() == 1) return fields.getFirst();
        var first=fields.getFirst();
        Vec3 axis=first.axis(), side=side(axis), up=axis.cross(side);
        double lowX=Double.POSITIVE_INFINITY, lowY=lowX, lowZ=lowX;
        double highX=Double.NEGATIVE_INFINITY, highY=highX, highZ=highX, area=0, density=0;
        for(var field : fields){
            Vec3 otherAxis=field.axis(), otherSide=side(otherAxis), otherUp=otherAxis.cross(otherSide);
            double rx=Math.abs(otherSide.dot(side))*field.radiusX()+Math.abs(otherUp.dot(side))*field.radiusY();
            double ry=Math.abs(otherSide.dot(up))*field.radiusX()+Math.abs(otherUp.dot(up))*field.radiusY();
            for(var point : List.of(field.from(),field.to())){
                Vec3 offset=point.subtract(first.from());
                lowX=Math.min(lowX,offset.dot(side)-rx); highX=Math.max(highX,offset.dot(side)+rx);
                lowY=Math.min(lowY,offset.dot(up)-ry); highY=Math.max(highY,offset.dot(up)+ry);
                lowZ=Math.min(lowZ,offset.dot(axis)); highZ=Math.max(highZ,offset.dot(axis));
            }
            area+=field.radiusX()*field.radiusY(); density+=integratedDensity(field);
        }
        float rx=(float)((highX-lowX)*.5), ry=(float)((highY-lowY)*.5);
        if(rx*ry > area*1.25 || Math.max(rx,ry) > Math.min(rx,ry)*8 || highZ-lowZ < 1E-5) return null;
        Vec3 origin=first.from().add(side.scale((lowX+highX)*.5)).add(up.scale((lowY+highY)*.5)).add(axis.scale(lowZ));
        return new Field(origin,origin.add(axis.scale(highZ-lowZ)),rx,ry,first.start(),first.end(),(float)(density/(rx*ry*(highZ-lowZ))));
    }

    // Closest finite segment points, including parallel and opposing axes.
    private static double segmentDistanceSquared(Vec3 a, Vec3 b, Vec3 c, Vec3 d){
        Vec3 u=b.subtract(a), v=d.subtract(c), w=a.subtract(c);
        double uu=u.dot(u), vv=v.dot(v), uv=u.dot(v), uw=u.dot(w), vw=v.dot(w);
        if(uu < 1E-10 || vv < 1E-10) return a.distanceToSqr(c);
        double denominator=uu*vv-uv*uv;
        double s=denominator > 1E-10 ? Math.clamp((uv*vw-vv*uw)/denominator,0,1) : 0;
        double t=(uv*s+vw)/vv;
        if(t < 0){ t=0; s=Math.clamp(-uw/uu,0,1); }
        else if(t > 1){ t=1; s=Math.clamp((uv-uw)/uu,0,1); }
        return w.add(u.scale(s)).subtract(v.scale(t)).lengthSqr();
    }

    static Vec3 side(Vec3 axis){
        return (Math.abs(axis.y) < .9 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0)).cross(axis).normalize();
    }

    private static float lerp(float a, float b, float fraction){ return a + (b - a) * fraction; }
}
