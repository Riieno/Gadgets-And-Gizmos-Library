package com.rieno.gadgetsandgizmos.lib.graph;

import com.rieno.gadgetsandgizmos.lib.control.ComputeClusterStats;
import java.util.Map;

// Keep programmatic cluster maps independent of a controller implementation or display renderer
public final class ComputeClusterGraphNodes{
    private ComputeClusterGraphNodes(){}
    public static Map<String, GraphValue> execute(GraphExecutionContext context, Map<String, GraphValue> inputs){
        var statistics = context.service(ComputeClusterStats.SERVICE).map(ComputeClusterStats.Source::computeClusterStatistics).orElse(Map.of());
        return Map.of("clusters", GraphValue.map(ComputeClusterStats.map(statistics.get("clusters"))),
                "total", GraphValue.map(ComputeClusterStats.map(statistics.get("total"))));
    }
}
