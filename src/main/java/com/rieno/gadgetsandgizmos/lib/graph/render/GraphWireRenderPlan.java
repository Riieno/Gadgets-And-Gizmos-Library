package com.rieno.gadgetsandgizmos.lib.graph.render;

import java.util.List;
import java.util.function.Predicate;
import org.jetbrains.annotations.Nullable;

// Retain a padded set of visible wires so small pans change only the drawing transform
public final class GraphWireRenderPlan{
    private long routes = Long.MIN_VALUE, colors = Long.MIN_VALUE;
    private GraphWireRouteCache source, pickSource;
    private double zoom, width;
    private GraphWireGeometry.Bounds coverage;
    private List<String> wires = List.of();
    private long pickRoutes = Long.MIN_VALUE, pickEligibility = Long.MIN_VALUE;
    private double pickX = Double.NaN, pickY, pickRadius;
    private String picked;

    public List<String> wires(){ return wires; }

    // Keep a stationary pointer from repeating the same indexed segment tests
    public @Nullable String pick(GraphWireRouteCache cache, double x, double y, double radius,
                                 long eligibility, Predicate<String> eligible){
        if(pickSource == cache && pickRoutes == cache.revision() && pickEligibility == eligibility
                && pickX == x && pickY == y && pickRadius == radius) return picked;
        picked = cache.pick(x, y, radius, eligible);
        pickSource = cache;
        pickRoutes = cache.revision(); pickEligibility = eligibility;
        pickX = x; pickY = y; pickRadius = radius;
        return picked;
    }

    // Return true only when the owning renderer must rebuild its retained geometry
    public boolean prepare(GraphWireRouteCache cache, GraphViewport viewport, GraphWireGeometry.Bounds canvas,
                           double width, long colors){
        GraphWireGeometry.Bounds visible = new GraphWireGeometry.Bounds(
                viewport.graphX(canvas.left()), viewport.graphY(canvas.top()),
                viewport.graphX(canvas.right()), viewport.graphY(canvas.bottom())).inflated((width + 2) / viewport.zoom());
        if(source == cache && routes == cache.revision() && this.colors == colors && zoom == viewport.zoom() && this.width == width
                && coverage != null && visible.left() >= coverage.left() && visible.top() >= coverage.top()
                && visible.right() <= coverage.right() && visible.bottom() <= coverage.bottom()) return false;
        double padding = Math.max(64 / viewport.zoom(),
                Math.max(visible.right() - visible.left(), visible.bottom() - visible.top()) * 0.25);
        coverage = visible.inflated(padding);
        wires = cache.visible(coverage);
        source = cache;
        routes = cache.revision(); this.colors = colors; zoom = viewport.zoom(); this.width = width;
        return true;
    }

    public void clear(){
        routes = Long.MIN_VALUE; colors = Long.MIN_VALUE; coverage = null; wires = List.of();
        pickRoutes = Long.MIN_VALUE; pickX = Double.NaN; picked = null;
        source = null; pickSource = null;
    }
}
