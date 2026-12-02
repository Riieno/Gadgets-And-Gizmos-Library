package com.rieno.gadgetsandgizmos.lib.geometry;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

// Bound a solid's occupied vertices without filling the corners of its bounding box
public final class ConvexHull3d{
    private static final double EPSILON = 1.0E-7D;
    private final List<Face> faces;

    public record Point(double x, double y, double z){
        Point subtract(Point val){ return new Point(x - val.x, y - val.y, z - val.z); }
        Point cross(Point val){ return new Point(y * val.z - z * val.y, z * val.x - x * val.z, x * val.y - y * val.x); }
        double dot(Point val){ return x * val.x + y * val.y + z * val.z; }
    }

    private ConvexHull3d(List<Face> faces){ this.faces = List.copyOf(faces); }

    // Construct an outward-facing convex surface; degenerate inputs contain no volume
    public static ConvexHull3d of(List<Point> points){
        if(points.size() < 4) return new ConvexHull3d(List.of());
        Point a = points.getFirst();
        Point b = a;
        double best = 0;
        for(Point point : points){
            Point offset = point.subtract(a);
            double distance = offset.dot(offset);
            if(distance > best){ best = distance; b = point; }
        }
        Point ab = b.subtract(a), c = a;
        best = 0;
        for(Point point : points){
            Point normal = ab.cross(point.subtract(a));
            double distance = normal.dot(normal);
            if(distance > best){ best = distance; c = point; }
        }
        Point normal = ab.cross(c.subtract(a)), d = a;
        best = 0;
        for(Point point : points){
            double distance = Math.abs(normal.dot(point.subtract(a)));
            if(distance > best){ best = distance; d = point; }
        }
        if(best <= EPSILON) return new ConvexHull3d(List.of());
        Point inside = new Point((a.x + b.x + c.x + d.x) / 4, (a.y + b.y + c.y + d.y) / 4,
                (a.z + b.z + c.z + d.z) / 4);
        List<Face> faces = new ArrayList<>(List.of(face(a, b, c, inside), face(a, d, b, inside),
                face(a, c, d, inside), face(b, d, c, inside)));
        for(Point point : points){
            List<Face> visible = new ArrayList<>();
            Map<Edge, Edge> boundary = new LinkedHashMap<>();
            for(Face face : faces){
                if(face.distance(point) <= EPSILON) continue;
                visible.add(face);
                edge(boundary, face.a, face.b);
                edge(boundary, face.b, face.c);
                edge(boundary, face.c, face.a);
            }
            if(visible.isEmpty()) continue;
            faces.removeAll(visible);
            for(Edge edge : boundary.values()){
                Face next = face(edge.a, edge.b, point, inside);
                if(next.normal.dot(next.normal) > EPSILON * EPSILON) faces.add(next);
            }
        }
        return new ConvexHull3d(faces);
    }

    // Include the physical surface as well as enclosed air
    public boolean contains(double x, double y, double z){
        if(faces.isEmpty() || !Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) return false;
        Point point = new Point(x, y, z);
        for(Face face : faces) if(face.distance(point) > EPSILON) return false;
        return true;
    }

    private static Face face(Point a, Point b, Point c, Point inside){
        Point normal = b.subtract(a).cross(c.subtract(a));
        if(normal.dot(inside.subtract(a)) > 0) return new Face(a, c, b, new Point(-normal.x, -normal.y, -normal.z));
        return new Face(a, b, c, normal);
    }

    private static void edge(Map<Edge, Edge> edges, Point a, Point b){
        if(edges.remove(new Edge(b, a)) == null){
            Edge edge = new Edge(a, b);
            edges.put(edge, edge);
        }
    }

    private record Edge(Point a, Point b){}
    private record Face(Point a, Point b, Point c, Point normal){
        double distance(Point point){ return normal.dot(point.subtract(a)); }
    }
}
