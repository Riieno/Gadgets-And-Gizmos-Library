package com.rieno.gadgetsandgizmos.lib.graph.render;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

// Check retained geometry decisions and exact spatial picking without requiring an OpenGL context
public final class GraphWireRegressionChecks{
    private static final GraphWireGeometry.Bounds CANVAS = new GraphWireGeometry.Bounds(0, 0, 800, 600);

    private GraphWireRegressionChecks(){}

    public static void main(String[] args){
        retainedFrames();
        pickingOrder();
        indexedPicking();
        crossingWire();
        renderError();
        routeRevisions();
        System.out.println("All six graph wire regression checks passed.");
    }

    private static GraphWireRouteCache.Connection connection(double x1, double y1, double x2, double y2){
        return new GraphWireRouteCache.Connection(
                new GraphWireGeometry.Endpoint(new GraphWireGeometry.Point(x1, y1), new GraphWireGeometry.Point(1, 0)),
                new GraphWireGeometry.Endpoint(new GraphWireGeometry.Point(x2, y2), new GraphWireGeometry.Point(-1, 0)));
    }

    private static void update(GraphWireRouteCache cache, Map<String, GraphWireRouteCache.Connection> wires){
        cache.update(Map.of(), wires, GraphWireGeometry.Mode.STRAIGHT, 8, false);
    }

    private static void retainedFrames(){
        GraphWireRouteCache cache = new GraphWireRouteCache();
        update(cache, Map.of("wire", connection(0, 100, 1000, 100)));
        GraphWireRenderPlan plan = new GraphWireRenderPlan();
        GraphViewport viewport = new GraphViewport(0, 0, 0, 0, 1);
        require(plan.prepare(cache, viewport, CANVAS, 2, 0), "Initial geometry was not requested");
        AtomicInteger tested = new AtomicInteger();
        for(int frame = 0; frame < 1000; frame++) require("wire".equals(plan.pick(cache, 400, 100, 6, 0,
                id -> { tested.incrementAndGet(); return true; })), "Stationary pointer lost its wire");
        require(tested.get() == 1, "Stationary pointer repeated exact segment tests");
        require(plan.pick(cache, 400, 100, 6, 1, id -> false) == null, "Eligibility change retained a stale highlight");
        for(int frame = 0; frame < 1000; frame++) require(!plan.prepare(cache, viewport, CANVAS, 2, 0), "Stationary frame rebuilt geometry");
        require(!plan.prepare(cache, viewport.panBy(20, 10), CANVAS, 2, 0), "Small pan rebuilt retained geometry");
        require(plan.prepare(cache, viewport.panBy(2000, 0), CANVAS, 2, 0), "Large pan retained obsolete visible wires");
        require(plan.prepare(cache, viewport, CANVAS, 2, 0), "Returning to the graph did not rebuild visibility");
        require(plan.prepare(cache, viewport.zoomAt(400, 300, 0.5), CANVAS, 2, 0), "Zoom did not update pixel thickness and detail");
        require(plan.prepare(cache, viewport.zoomAt(400, 300, 0.5), CANVAS, 2, 1), "Diagnostic color change did not invalidate geometry");
        plan.clear();
        require(plan.prepare(cache, viewport, CANVAS, 2, 1), "Closed renderer could not reopen");
        GraphWireRouteCache other = new GraphWireRouteCache();
        update(other, Map.of("other", connection(0, 100, 1000, 100)));
        require(other.revision() == cache.revision(), "Separate graph scenario requires equal revision numbers");
        require(plan.prepare(other, viewport, CANVAS, 2, 1) && plan.wires().equals(List.of("other")), "Switching graph owners retained the old mesh");
        require("other".equals(plan.pick(other, 400, 100, 6, 0, id -> true)), "Switching graph owners retained the old hover result");
        System.out.println("PASS: 1000 stationary frames and small pans reuse geometry; zoom, styles and large pans refresh");
    }

    private static void pickingOrder(){
        GraphWireRouteCache cache = new GraphWireRouteCache();
        Map<String, GraphWireRouteCache.Connection> wires = new LinkedHashMap<>();
        wires.put("first", connection(0, 100, 800, 100));
        wires.put("last", connection(0, 100, 800, 100));
        update(cache, wires);
        require("last".equals(cache.pick(400, 100, 6, id -> true)), "Last painted wire lost hover priority");
        require("first".equals(cache.pick(400, 100, 6, id -> !id.equals("last"))), "Invalid wire hid an eligible wire");
        require(cache.pick(400, 107, 6, id -> true) == null, "Picking exceeded the original hit radius");
        long revision = cache.revision();
        Map<String, GraphWireRouteCache.Connection> reordered = new LinkedHashMap<>();
        reordered.put("last", wires.get("last")); reordered.put("first", wires.get("first"));
        update(cache, reordered);
        require(cache.revision() > revision && "first".equals(cache.pick(400, 100, 6, id -> true)), "Reordering failed to update painting priority");
        System.out.println("PASS: Hover order, invalid-wire filtering and hit radius remain exact");
    }

    private static void indexedPicking(){
        GraphWireRouteCache cache = new GraphWireRouteCache();
        Map<String, GraphWireRouteCache.Connection> wires = new LinkedHashMap<>();
        for(int idx = 0; idx < 5000; idx++) wires.put("wire" + idx, connection(0, idx * 64, 1000, idx * 64));
        update(cache, wires);
        AtomicInteger tested = new AtomicInteger();
        String picked = cache.pick(500, 64000, 6, id -> { tested.incrementAndGet(); return true; });
        require("wire1000".equals(picked), "Spatial index missed the correct wire");
        require(tested.get() < 20, "Picking scanned unrelated wires: " + tested.get());
        List<String> visible = cache.visible(CANVAS);
        require(visible.size() == 10, "Viewport culling returned distant wires: " + visible.size());
        System.out.println("PASS: A 5000-wire graph picks locally and culls unrelated geometry");
    }

    private static void crossingWire(){
        GraphWireRouteCache cache = new GraphWireRouteCache();
        update(cache, Map.of("crossing", connection(-5000, 300, 5000, 300)));
        require(cache.visible(CANVAS).contains("crossing"), "Wire crossing the viewport was culled with its off-screen endpoints");
        require("crossing".equals(cache.pick(400, 300, 6, id -> true)), "Crossing wire could not be picked");
        System.out.println("PASS: Wires with both endpoints off-screen remain visible and pickable");
    }

    private static void renderError(){
        GraphWireGeometry.Path full = GraphWireGeometry.Path.fromBeziers(List.of(new GraphWireGeometry.Bezier(
                new GraphWireGeometry.Point(0, 0), new GraphWireGeometry.Point(800, 0),
                new GraphWireGeometry.Point(200, 600), new GraphWireGeometry.Point(1000, 600))));
        List<GraphWireGeometry.Point> original = full.points();
        for(double zoom : new double[]{0.05, 0.25, 1, 1.75}){
            double tolerance = 0.35 / zoom;
            List<GraphWireGeometry.Point> points = full.renderPoints(tolerance);
            require(points.size() < original.size() / 2, "Curve detail was not reduced at zoom " + zoom);
            require(points.getFirst().equals(original.getFirst()) && points.getLast().equals(original.getLast()), "Simplification moved a socket");
            GraphWireGeometry.Path simplified = new GraphWireGeometry.Path(points);
            for(var point : original) require(simplified.distanceSquared(point.x(), point.y()) <= tolerance * tolerance + 1.0E-8D,
                    "Curve exceeded its 0.35-pixel visual error budget");
        }
        require(full.points() == original, "Simplification replaced the route used for hit testing");
        require(full.renderPoints(0) == original, "Original renderer lost its exact sampling");
        System.out.println("PASS: Zoom-aware curve detail preserves sockets and stays within 0.35 pixels");
    }

    private static void routeRevisions(){
        GraphWireRouteCache cache = new GraphWireRouteCache();
        Map<String, GraphWireRouteCache.Connection> wires = new LinkedHashMap<>();
        wires.put("wire", connection(0, 0, 800, 0));
        update(cache, wires);
        long revision = cache.revision();
        GraphWireGeometry.Path unchanged = cache.paths().get("wire");
        update(cache, wires);
        require(cache.revision() == revision && cache.paths().get("wire") == unchanged, "Unchanged snapshot invalidated the retained mesh");
        wires.put("wire", connection(0, 50, 800, 50)); update(cache, wires);
        require(cache.revision() > revision && cache.pick(400, 0, 6, id -> true) == null, "Moved wire retained an obsolete index");
        revision = cache.revision();
        update(cache, Map.of());
        require(cache.revision() > revision && cache.visible(CANVAS).isEmpty(), "Deleting the final wire retained its mesh");
        cache.clear();
        require(cache.pick(0, 0, 6, id -> true) == null, "Clearing the graph retained a pickable path");
        System.out.println("PASS: Move, removal and clear invalidate geometry; identical snapshots retain it");
    }

    private static void require(boolean condition, String message){
        if(!condition) throw new AssertionError(message);
    }
}
