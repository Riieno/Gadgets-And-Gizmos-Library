package com.rieno.gadgetsandgizmos.lib.graph;

import java.util.Map;
import java.util.function.BooleanSupplier;

public final class ScmChunkLoadingNode{
    public static final String TYPE = "ship_chunk_loading";
    public static final Map<String, String> INPUTS = GraphPortOrder.ports(
            "exec", "exec", "toggle", "exec", "enabled", "boolean");

    private ScmChunkLoadingNode(){}

    public interface Control{
        boolean isScmChunkLoading();
        boolean setScmChunkLoading(boolean enabled);
    }

    public static boolean execute(Control control, String input, BooleanSupplier enabled){
        return switch(input){
            case "toggle" -> control.setScmChunkLoading(!control.isScmChunkLoading());
            case "exec" -> control.setScmChunkLoading(enabled.getAsBoolean());
            default -> false;
        };
    }
}
