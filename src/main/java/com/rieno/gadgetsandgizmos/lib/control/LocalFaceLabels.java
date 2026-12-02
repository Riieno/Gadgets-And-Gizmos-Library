package com.rieno.gadgetsandgizmos.lib.control;

import java.util.Locale;

// Display local face aliases without changing serialized direction identifiers
public final class LocalFaceLabels{
    private LocalFaceLabels(){}

    public static String label(String direction){
        if(direction == null) return "";
        return switch(direction.toLowerCase(Locale.ROOT)){
            case "north" -> "BACK";
            case "south" -> "FRONT";
            case "east" -> "RIGHT";
            case "west" -> "LEFT";
            case "up" -> "UP";
            case "down" -> "DOWN";
            case "all" -> "ALL";
            default -> direction;
        };
    }
}
